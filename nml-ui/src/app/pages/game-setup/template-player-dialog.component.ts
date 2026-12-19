import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { Board, TemplatePlayerRequest } from '../../models';

export interface TemplatePlayerData {
  board: Board;
  spots: number[][];
}

@Component({
  selector: 'app-template-player-dialog',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatSelectModule],
  template: `
    <h2 mat-dialog-title>Créer un joueur prêt</h2>
    <mat-dialog-content>
      <p class="hint">
        100 unités sans classe, un personnage et les 3 bâtiments à placer, 20 000 ₡ de départ. Le
        joueur choisira lui-même ses secteurs et ses classes au tour 0.
      </p>

      <mat-form-field appearance="outline" class="full">
        <mat-label>Nom du joueur</mat-label>
        <input matInput [value]="name()" (input)="name.set($any($event.target).value)" />
      </mat-form-field>
      @if (nameError(); as error) {
        <p class="error" role="alert">{{ error }}</p>
      }

      <mat-form-field appearance="outline" class="full">
        <mat-label>Race</mat-label>
        <mat-select [value]="race()" (selectionChange)="race.set($event.value)">
          <mat-option value="ORKS">Orks</mat-option>
          <mat-option value="NECRONS">Nécrons</mat-option>
        </mat-select>
      </mat-form-field>

      <mat-form-field appearance="outline" class="full">
        <mat-label>Type de joueur</mat-label>
        <mat-select [value]="kind()" (selectionChange)="kind.set($event.value)">
          <mat-option value="HUMAN">Humain</mat-option>
          <mat-option value="COMPUTER">Ordinateur</mat-option>
        </mat-select>
      </mat-form-field>

      @if (showSpotSelect()) {
        <mat-form-field appearance="outline" class="full">
          <mat-label>Spot de départ</mat-label>
          <mat-select [value]="spotIndex()" (selectionChange)="spotIndex.set($event.value)">
            @for (spot of data.spots; track $index) {
              <mat-option [value]="$index" [disabled]="spotBlocked(spot)">
                Spot {{ $index + 1 }} — {{ spot.join(', ') }}
                @if (spotBlocked(spot)) {
                  (occupé)
                }
              </mat-option>
            }
          </mat-select>
        </mat-form-field>
      } @else {
        @if (data.spots.length > 0) {
          <p class="hint">Tous les spots sont occupés : saisissez 1 à 3 secteurs libres.</p>
        }
        <mat-form-field appearance="outline" class="full">
          <mat-label>Secteurs de départ (1 à 3, séparés par des virgules)</mat-label>
          <input
            matInput
            [value]="manualSectors()"
            (input)="manualSectors.set($any($event.target).value)"
          />
        </mat-form-field>
      }

      <mat-form-field appearance="outline" class="full">
        <mat-label>Nom du personnage (optionnel)</mat-label>
        <input
          matInput
          [value]="characterName()"
          (input)="characterName.set($any($event.target).value)"
        />
      </mat-form-field>

      @if (sectorError(); as error) {
        <p class="error" role="alert">{{ error }}</p>
      }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button (click)="cancel()">Annuler</button>
      <button mat-flat-button color="primary" (click)="create()" [disabled]="!canCreate()">
        Créer
      </button>
    </mat-dialog-actions>
  `,
  styles: [
    `
      .hint {
        color: var(--muted);
        font-size: 0.85rem;
        margin-bottom: 14px;
        line-height: 1.5;
      }
      .full {
        width: 100%;
        margin-bottom: 10px;
      }
      .error {
        color: var(--danger);
        font-size: 0.8rem;
      }
    `,
  ],
})
export class TemplatePlayerDialogComponent {
  readonly data = inject<TemplatePlayerData>(MAT_DIALOG_DATA);
  private readonly dialogRef = inject(MatDialogRef<TemplatePlayerDialogComponent>);

  readonly name = signal('');
  readonly race = signal('ORKS');
  readonly kind = signal<'HUMAN' | 'COMPUTER'>('HUMAN');
  readonly spotIndex = signal<number | null>(this.firstAvailableSpot());
  readonly manualSectors = signal('');
  readonly characterName = signal('');

  readonly hasFreeSpot = computed(() => this.data.spots.some((spot) => !this.spotBlocked(spot)));
  readonly showSpotSelect = computed(() => this.data.spots.length > 0 && this.hasFreeSpot());

  private readonly manualParsing = computed(() => {
    const numbers: number[] = [];
    const invalid: string[] = [];
    const duplicates: number[] = [];
    for (const raw of this.manualSectors().split(',')) {
      const token = raw.trim();
      if (!token) continue;
      const value = Number(token);
      if (!Number.isInteger(value) || value < 1) {
        invalid.push(token);
      } else if (numbers.includes(value)) {
        if (!duplicates.includes(value)) duplicates.push(value);
      } else {
        numbers.push(value);
      }
    }
    return { numbers, invalid, duplicates };
  });

  readonly sectorNumbers = computed(() => {
    if (this.showSpotSelect()) {
      const index = this.spotIndex();
      return index !== null ? (this.data.spots[index] ?? []) : [];
    }
    return this.manualParsing().numbers;
  });

  readonly nameError = computed(() =>
    this.name().trim().length === 0 ? 'Le nom du joueur est requis.' : null,
  );

  readonly sectorError = computed<string | null>(() => {
    if (!this.showSpotSelect()) {
      const { invalid, duplicates } = this.manualParsing();
      if (invalid.length > 0) {
        return `Secteurs invalides : ${invalid.join(', ')} (numéros entiers positifs requis).`;
      }
      if (duplicates.length > 0) {
        return `Secteur(s) en double : ${duplicates.join(', ')}.`;
      }
    }
    const count = this.sectorNumbers().length;
    if (count === 0) return 'Choisissez 1 à 3 secteurs de départ.';
    if (count > 3) return 'Maximum 3 secteurs de départ.';
    return null;
  });

  readonly canCreate = computed(() => this.nameError() === null && this.sectorError() === null);

  private firstAvailableSpot(): number | null {
    const index = this.data.spots.findIndex((spot) => !this.spotBlocked(spot));
    return index >= 0 ? index : null;
  }

  spotBlocked(spot: number[]): boolean {
    return spot.some((number) => {
      const sector = this.data.board.sectors[number];
      return !!sector && sector.ownerId !== null;
    });
  }

  create(): void {
    if (!this.canCreate()) return;
    const request: TemplatePlayerRequest = {
      name: this.name().trim(),
      race: this.race(),
      sectorNumbers: this.sectorNumbers(),
      characterName: this.characterName().trim() || undefined,
      kind: this.kind(),
    };
    this.dialogRef.close(request);
  }

  cancel(): void {
    this.dialogRef.close();
  }
}
