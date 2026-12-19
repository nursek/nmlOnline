import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  effect,
  signal,
} from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBarModule, MatSnackBar } from '@angular/material/snack-bar';
import { MatCardModule } from '@angular/material/card';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatDividerModule } from '@angular/material/divider';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatMenuModule } from '@angular/material/menu';
import { RouterLink } from '@angular/router';
import { ConfirmDialogComponent } from '../../shared/confirm-dialog/confirm-dialog.component';
import { TurnManagementService } from '../../services/turn-management.service';
import { ConflictPreviewService } from '../../services/conflict-preview.service';
import { DevScenarioService } from '../../services/dev-scenario.service';
import { PlayerStatusService } from '../../services/player-status.service';
import { ApiService } from '../../services/api.service';
import { AuthService } from '../../services/auth.service';
import { PendingCapture, ResolvedBattle } from '../../models';
import { CombatLogDialogComponent } from './combat-log-dialog.component';
import { downloadJson, downloadText } from '../../core/download-file';
import { httpErrorMessage } from '../../core/http-error.interceptor';
import {
  buildBattleExport,
  buildTurnExport,
  eliminationCauseLabel,
  formatBattleLog,
  formatTurnLog,
} from './turn-export.helpers';
import type { ExportFormat } from './turn-export.helpers';

@Component({
  selector: 'app-turn-management',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    MatButtonModule,
    MatIconModule,
    MatProgressSpinnerModule,
    MatProgressBarModule,
    MatSnackBarModule,
    MatCardModule,
    MatTooltipModule,
    MatDividerModule,
    MatFormFieldModule,
    MatInputModule,
    MatDialogModule,
    MatMenuModule,
    RouterLink,
  ],
  templateUrl: './turn-management.component.html',
  styleUrls: ['./turn-management.component.scss'],
})
export class TurnManagementComponent {
  private readonly turnManagement = inject(TurnManagementService);
  private readonly preview = inject(ConflictPreviewService);
  private readonly devScenarios = inject(DevScenarioService);
  private readonly playerStatus = inject(PlayerStatusService);
  private readonly api = inject(ApiService);
  private readonly auth = inject(AuthService);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);

  readonly pendingCaptures = signal<PendingCapture[]>([]);
  readonly targetTurn = signal<number | null>(null);
  readonly targetTurnError = signal<string | null>(null);
  readonly archiveTurn = signal<number | null>(null);
  readonly archiveTurnError = signal<string | null>(null);
  readonly archiveLoading = signal(false);
  private archiveTurnTouched = false;

  readonly isAdmin = this.auth.isAdmin;
  readonly state = this.turnManagement.state;
  readonly busy = this.turnManagement.busy;
  readonly loading = this.turnManagement.loading;
  readonly error = this.turnManagement.error;
  readonly lastReport = this.turnManagement.lastReport;
  readonly finalizeResult = this.turnManagement.finalizeResult;
  readonly active = this.turnManagement.active;
  readonly currentTurn = this.turnManagement.currentTurn;
  readonly navigating = this.turnManagement.navigating;
  readonly devScenarioAvailable = this.devScenarios.available;
  readonly gameFinished = this.playerStatus.gameFinished;
  readonly causeLabel = eliminationCauseLabel;

  readonly previewReport = this.preview.report;
  readonly previewing = this.preview.previewing;
  readonly previewError = this.preview.error;
  readonly hasReportContent = computed(() => {
    const r = this.previewReport();
    return (
      !!r &&
      (r.resolved.length > 0 ||
        r.blocked.length > 0 ||
        r.hasConflicts ||
        r.hasTransitCombats ||
        r.capturedSectors.length > 0)
    );
  });

  readonly currentTurnLabel = computed(() => {
    const t = this.currentTurn();
    return t === null || t === undefined ? '—' : `Tour ${t}`;
  });

  readonly canNavigate = computed(() => {
    const t = this.targetTurn();
    return t !== null && t >= 1 && !this.active() && !this.busy() && !this.navigating();
  });

  readonly navigateHint = computed(() => {
    if (this.active()) return 'Terminez ou abandonnez la session avant de naviguer';
    if (this.targetTurn() === null || (this.targetTurn() ?? 0) < 1) {
      return 'Saisissez un numéro de tour entier supérieur ou égal à 1';
    }
    if (this.busy() || this.navigating()) return 'Navigation en cours';
    return 'Fixe le compteur du tour sans résoudre les mouvements (dev)';
  });

  readonly advanceHint = computed(() => {
    if (this.busy()) return 'Action en cours';
    if (!this.state()?.canAdvance) {
      if (this.state()?.pendingConflicts?.length) {
        return 'Résolvez les conflits en attente avant de passer au hop suivant';
      }
      return 'Tous les hops sont déjà terminés';
    }
    return 'Avance les unités d’un secteur et détecte les nouveaux conflits';
  });

  readonly finalizeHint = computed(() => {
    if (this.busy()) return 'Action en cours';
    if (!this.state()?.canFinalize) {
      if (this.state()?.pendingConflicts?.length) {
        return 'Résolvez les conflits en attente avant de finaliser';
      }
      if (this.state()?.pendingEliminations?.length) {
        return 'Attribuez les éliminations en attente avant de finaliser';
      }
      return 'Terminez tous les hops avant de finaliser';
    }
    return 'Marque les ordres résolus et incrémente le tour';
  });

  constructor() {
    void this.turnManagement.loadState();
    void this.turnManagement.loadCurrentTurn();
    void this.loadPendingCaptures();
    void this.preview.loadPreview();

    effect(() => {
      const report = this.lastReport();
      if (report) {
        let msg: string;
        if (!report.success) {
          msg = `Secteur ${report.sectorNumber}: ${report.message ?? 'échec'}`;
        } else if (report.standoff) {
          const pertes = report.participants?.reduce((sum, p) => sum + p.casualties, 0) ?? 0;
          msg = `Impasse secteur ${report.sectorNumber}: ${pertes} pertes — vainqueur ${report.winnerName ?? 'aucun'}`;
        } else {
          msg = `Secteur ${report.sectorNumber}: ${report.defenderCasualties} pertes déf., ${report.attackerInjured} blessé(s) attaquant`;
        }
        this.snackBar.open(msg, 'OK', { duration: 4000, panelClass: 'toast-info' });
        this.turnManagement.clearLastReport();
      }
    });
    effect(() => {
      const fin = this.finalizeResult();
      if (fin) {
        this.snackBar.open(fin.message ?? `Tour ${fin.newTurn} démarré`, 'OK', {
          duration: 5000,
          panelClass: 'toast-success',
        });
        if (!fin.gameFinished && !fin.gazetteDraftTurn) {
          this.turnManagement.clearFinalizeResult();
        }
      }
    });
    effect(() => {
      const turn = this.currentTurn();
      if (turn === null || this.archiveTurnTouched) {
        return;
      }
      this.archiveTurn.set(Math.max(1, turn - 1));
    });
  }

  onStart(): void {
    this.afterMutation(this.turnManagement.startSession());
  }

  clearFinalizeResult(): void {
    this.turnManagement.clearFinalizeResult();
  }

  onReloadPreview(): void {
    void this.preview.loadPreview();
  }

  onAdvanceHop(): void {
    this.afterMutation(this.turnManagement.advanceHop());
  }

  onResolveBattle(conflictId: number): void {
    this.afterMutation(this.turnManagement.resolveBattle(conflictId));
  }

  private afterMutation(action: Promise<unknown>): void {
    // L'aperçu des conflits dépend de l'état du tour : il est périmé après chaque mutation.
    void action
      .catch(() => {
        /* le service positionne déjà le signal d'erreur */
      })
      .finally(() => this.preview.loadPreview());
  }

  onResolveElimination(victimPlayerId: number, killerPlayerId: number | null): void {
    void this.turnManagement.resolveElimination(victimPlayerId, killerPlayerId).catch(() => {});
  }

  onShowDetail(report: ResolvedBattle): void {
    this.dialog.open(CombatLogDialogComponent, { data: report, width: '720px' });
  }

  onDownloadBattle(battle: ResolvedBattle, format: ExportFormat): void {
    const turn = this.state()?.turnEnding;
    if (!turn) {
      return;
    }
    const base = `combat-tour-${turn}-secteur-${battle.sectorNumber}`;
    if (format === 'json') {
      downloadJson(`${base}.json`, buildBattleExport(battle, turn));
    } else {
      downloadText(`${base}.log`, formatBattleLog(battle, turn));
    }
  }

  onDownloadTurn(format: ExportFormat): void {
    const session = this.state();
    if (!session?.active) {
      return;
    }
    const data = buildTurnExport({
      turn: session.turnEnding,
      battles: session.resolvedConflicts,
      finalizeResult: null,
      transitCombatsCount: session.transitCombatsCount,
    });
    const base = `tour-${session.turnEnding}-batailles`;
    if (format === 'json') {
      downloadJson(`${base}.json`, data);
    } else {
      downloadText(`${base}.log`, formatTurnLog(data));
    }
  }

  onArchiveTurnChange(value: string): void {
    this.archiveTurnTouched = true;
    const trimmed = value.trim();
    const parsed = /^\d+$/.test(trimmed) ? Number(trimmed) : NaN;
    if (!Number.isInteger(parsed) || parsed < 1) {
      this.archiveTurn.set(null);
      this.archiveTurnError.set('Entrez un numéro de tour entier supérieur ou égal à 1.');
      return;
    }
    this.archiveTurnError.set(null);
    this.archiveTurn.set(parsed);
  }

  async onDownloadArchive(format: ExportFormat): Promise<void> {
    const turn = this.archiveTurn();
    if (turn === null || turn < 1) {
      return;
    }
    this.archiveLoading.set(true);
    try {
      const journal = await firstValueFrom(this.api.adminGetTurnJournal(turn));
      const base = `tour-${journal.turn}-batailles`;
      if (format === 'json') {
        downloadJson(`${base}.json`, journal);
      } else {
        downloadText(`${base}.log`, formatTurnLog(journal));
      }
    } catch (error) {
      this.snackBar.open(httpErrorMessage(error, "Erreur lors du chargement de l'archive"), 'OK', {
        duration: 4000,
      });
    } finally {
      this.archiveLoading.set(false);
    }
  }

  eliminationsLabel(report: ResolvedBattle): string {
    return (report.eliminatedPlayers ?? [])
      .map(
        (player) =>
          `${player.playerName ?? '#' + player.playerId} (${this.causeLabel(player.cause)})`,
      )
      .join(', ');
  }

  onFinalize(): void {
    this.dialog
      .open(ConfirmDialogComponent, {
        data: {
          title: 'Finaliser le tour',
          message:
            'Marquer les ordres comme résolus et passer au tour suivant ? Cette action est irréversible.',
          confirmLabel: 'Finaliser le tour',
          cancelLabel: 'Annuler',
        },
      })
      .afterClosed()
      .subscribe((confirmed: boolean) => {
        if (confirmed) {
          this.afterMutation(this.turnManagement.finalizeResolution());
        }
      });
  }

  onAbort(): void {
    this.dialog
      .open(ConfirmDialogComponent, {
        data: {
          title: 'Abandonner la session',
          message:
            'Libérer le verrou et fermer la session. Les unités déjà déplacées et les combats déjà résolus restent en place (pas de rollback).',
          confirmLabel: 'Abandonner',
          cancelLabel: 'Continuer la résolution',
        },
      })
      .afterClosed()
      .subscribe((confirmed: boolean) => {
        if (confirmed) {
          void this.turnManagement.abort().catch(() => {});
        }
      });
  }

  onTargetTurnChange(value: string): void {
    const trimmed = value.trim();
    const parsed = /^\d+$/.test(trimmed) ? Number(trimmed) : NaN;
    if (!Number.isInteger(parsed) || parsed < 1) {
      this.targetTurn.set(null);
      this.targetTurnError.set('Entrez un numéro de tour entier supérieur ou égal à 1.');
      return;
    }
    this.targetTurnError.set(null);
    this.targetTurn.set(parsed);
  }

  onNavigateToTurn(): void {
    const turn = this.targetTurn();
    if (turn === null || turn < 1) {
      return;
    }
    this.afterMutation(this.turnManagement.navigateToTurn(turn));
  }

  async loadPendingCaptures(): Promise<void> {
    try {
      this.pendingCaptures.set(await firstValueFrom(this.api.adminGetPendingCaptures()));
    } catch {
      // Section secondaire : pas d'erreur bloquante.
    }
  }

  async onResolvePendingCapture(
    pending: PendingCapture,
    playerId: number,
    playerName: string,
  ): Promise<void> {
    try {
      await firstValueFrom(this.api.adminResolvePendingCapture(pending.id, playerId));
      this.snackBar.open(`Secteur ${pending.sectorNumber} attribué à ${playerName}`, 'OK', {
        duration: 4000,
      });
      await this.loadPendingCaptures();
      void this.preview.loadPreview();
    } catch {
      this.snackBar.open("Échec de l'attribution", 'OK', { duration: 4000 });
    }
  }

  async onDismissPendingCapture(pending: PendingCapture): Promise<void> {
    try {
      await firstValueFrom(this.api.adminDismissPendingCapture(pending.id));
      await this.loadPendingCaptures();
    } catch {
      this.snackBar.open('Échec', 'OK', { duration: 4000 });
    }
  }
}
