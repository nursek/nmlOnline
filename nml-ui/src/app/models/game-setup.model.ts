import type { Board } from './board.model';

export interface RegistrationMode {
  enabled: boolean;
  inviteRequired: boolean;
}

export interface RegisterRequest {
  username: string;
  password: string;
  inviteCode?: string;
}

export interface AdminUser {
  id: number;
  username: string;
  role: string;
}

export interface BoardAdminEntry {
  userId: number;
  username: string | null;
}

export interface BoardPresetSummary {
  key: string;
  name: string;
  sectorCount: number;
  spotCount: number;
  mapImageUrl: string | null;
}

export interface BoardPreset {
  key: string;
  name: string;
  sectorCount: number;
  spots: number[][];
  board: Board;
}

export interface TemplatePlayerRequest {
  name: string;
  race: string;
  sectorNumbers: number[];
  characterName?: string;
  kind?: 'HUMAN' | 'COMPUTER';
}

export interface AdminPreparationStatus {
  playerId: number;
  name: string;
  accountLinked: boolean;
  sectorCount: number;
  characterPlaced: boolean;
  buildingsPlaced: number;
  buildingsTotal: number;
  unitsTotal: number;
  unitsUnclassified: number;
  ready: boolean;
  kind?: 'HUMAN' | 'COMPUTER';
}
