// Mirror des DTO backend de la résolution pas-à-pas par hop
// (TurnResolutionStateDto, PendingConflictDto, ResolvedBattleDto, TurnFinalizeResultDto).

import type { BattleHighlight, BattlePlayerForce } from './battle-report.model';
import type { SectorCapture, TransitCombatResult } from './movement-resolution.model';

export interface PendingConflictParticipant {
  playerId: number;
  playerName: string | null;
  submittedAt: string | null;
}

export interface PendingConflict {
  conflictId: number;
  sectorNumber: number;
  standoff: boolean;
  participants: PendingConflictParticipant[];
  attackerPlayerId: number | null;
  attackerName: string | null;
  defenderPlayerId: number | null;
  defenderName: string | null;
}

export interface StandoffParticipantResult {
  playerId: number;
  playerName: string | null;
  casualties: number;
  injured: number;
  characterLost: boolean;
  eliminated: boolean;
}

export interface BattleLogEntry {
  phase: string;
  outcome: string;
  message: string;
}

export interface EliminatedPlayer {
  playerId: number;
  playerName: string | null;
  cause: string;
}

export interface PendingEliminationParticipant {
  playerId: number;
  playerName: string | null;
}

export interface PendingElimination {
  victimPlayerId: number;
  victimPlayerName: string | null;
  cause: string;
  participants: PendingEliminationParticipant[];
}

export interface ResolvedBattle {
  sectorNumber: number;
  standoff: boolean;
  participants: StandoffParticipantResult[] | null;
  attackerPlayerId: number | null;
  attackerName: string | null;
  defenderPlayerId: number | null;
  defenderName: string | null;
  success: boolean;
  message: string | null;
  winnerId: number | null;
  winnerName: string | null;
  attackerCasualties: number;
  defenderCasualties: number;
  attackerInjured: number;
  defenderInjured: number;
  capturedBuildings: number;
  attackerCharacterLost: boolean;
  defenderCharacterLost: boolean;
  defenderHeadquartersCaptured: boolean;
  eliminatedPlayers: EliminatedPlayer[] | null;
  battleLog: BattleLogEntry[] | null;
  forces?: BattlePlayerForce[] | null;
  highlights?: BattleHighlight[] | null;
}

export interface TurnResolutionState {
  active: boolean;
  turnEnding: number;
  currentStep: number;
  maxSteps: number;
  pendingConflicts: PendingConflict[];
  resolvedConflicts: ResolvedBattle[];
  pendingEliminations: PendingElimination[];
  transitCombatsCount: number;
  canAdvance: boolean;
  canFinalize: boolean;
  allDone: boolean;
}

export interface TurnFinalizeResult {
  newTurn: number;
  turnEnding: number;
  resolvedOrders: number;
  blockedOrders: number;
  conflictsResolved: number;
  transitCombatsCount: number;
  transitCombats: TransitCombatResult[];
  capturedSectors: SectorCapture[];
  eliminatedPlayers: string[] | null;
  gameFinished?: boolean;
  winnerPlayerId?: number | null;
  winnerName?: string | null;
  winnerPosthumous?: boolean;
  winnerAdjusted?: boolean;
  gazetteDraftTurn?: number | null;
  message: string | null;
}

export interface TurnStatus {
  currentTurn: number;
  autoResolve: boolean;
  turnEnded: boolean;
  humansAlive: number;
  humansEnded: number;
  resolving: boolean;
  gameFinished: boolean;
}
