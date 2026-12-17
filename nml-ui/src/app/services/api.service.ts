import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import {
  AuthResponse,
  LoginRequest,
  Player,
  MovementOrder,
  SniperOrder,
  MovementResolutionResult,
  TurnResolutionState,
  TurnFinalizeResult,
  TurnExport,
  ResolvedBattle,
  ScenarioSummary,
  Unit,
  AutoEquipResult,
  BuyEquipmentItem,
  Vehicle,
  BuyVehicleBatchItem,
  BuyUnitBatchItem,
  SellResourceBatchItem,
  ResourceBatchSaleResponse,
  Board,
  PlayerAction,
  HarvestChoice,
  BattleReport,
  CreateExchangeOfferPayload,
  ExchangeOffer,
  ExchangeScenarioSummary,
  NotificationFeed,
  PageResult,
  AllianceMe,
  AllianceProposal,
  ProposalKind,
  Announcement,
  PendingCapture,
  AdminAuditEntry,
  GazetteAdminIssue,
  GazetteContent,
  AdminUser,
  BoardAdminEntry,
  BoardPreset,
  BoardPresetSummary,
  RegistrationMode,
  RegisterRequest,
  TemplatePlayerRequest,
  User,
  AdminPreparationStatus,
  TurnStatus,
} from '../models';
import { environment } from '../../environments/environment';

export interface AdminCharacterPayload {
  name: string;
  baseAttack: number;
  baseDefense: number;
  basePdf: number;
  basePdc: number;
  baseArmor: number;
  baseEvasion: number;
}

@Injectable({
  providedIn: 'root',
})
export class ApiService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = environment.apiBaseUrl;

  login(credentials: LoginRequest): Observable<AuthResponse> {
    return this.http.post<AuthResponse>(`${this.baseUrl}/login`, credentials, {
      withCredentials: true,
    });
  }

  logout(): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/auth/logout`, {}, { withCredentials: true });
  }

  getRegistrationMode(): Observable<RegistrationMode> {
    return this.http.get<RegistrationMode>(`${this.baseUrl}/auth/registration-mode`);
  }

  register(payload: RegisterRequest): Observable<{ message: string }> {
    return this.http.post<{ message: string }>(`${this.baseUrl}/register`, payload);
  }

  updateProfileUsername(username: string): Observable<User> {
    return this.http.put<User>(`${this.baseUrl}/profile/username`, { username });
  }

  updateProfileAvatar(avatarUrl: string | null): Observable<User> {
    return this.http.put<User>(`${this.baseUrl}/profile/avatar`, { avatarUrl });
  }

  updateProfilePassword(currentPassword: string, newPassword: string): Observable<void> {
    return this.http.put<void>(`${this.baseUrl}/profile/password`, {
      currentPassword,
      newPassword,
    });
  }

  adminSearchUsers(q: string): Observable<PageResult<AdminUser>> {
    return this.http.get<PageResult<AdminUser>>(`${this.baseUrl}/admin/users`, {
      params: { q, size: '20' },
    });
  }

  adminLinkAccount(playerId: number, username: string): Observable<void> {
    return this.http.put<void>(`${this.baseUrl}/admin/players/${playerId}/account`, { username });
  }

  adminUnlinkAccount(playerId: number): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/admin/players/${playerId}/account`);
  }

  adminGetBoardAdmins(): Observable<BoardAdminEntry[]> {
    return this.http.get<BoardAdminEntry[]>(`${this.baseUrl}/admin/board-admins`);
  }

  adminGrantBoardAdmin(boardId: number, userId: number): Observable<void> {
    return this.http.put<void>(`${this.baseUrl}/admin/instances/${boardId}/admins/${userId}`, {});
  }

  adminRevokeBoardAdmin(boardId: number, userId: number): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/admin/instances/${boardId}/admins/${userId}`);
  }

  adminGetBoardPresets(): Observable<BoardPresetSummary[]> {
    return this.http.get<BoardPresetSummary[]>(`${this.baseUrl}/admin/board-presets`);
  }

  adminGetBoardPreset(key: string): Observable<BoardPreset> {
    return this.http.get<BoardPreset>(`${this.baseUrl}/admin/board-presets/${key}`);
  }

  createBoard(board: Board): Observable<Board> {
    return this.http.post<Board>(`${this.baseUrl}/boards`, board);
  }

  adminCreateTemplatePlayer(payload: TemplatePlayerRequest): Observable<Player> {
    return this.http.post<Player>(`${this.baseUrl}/admin/players/template`, payload);
  }

  adminAssignStartingSectors(playerId: number, sectorNumbers: number[]): Observable<void> {
    return this.http.put<void>(`${this.baseUrl}/admin/players/${playerId}/starting-sectors`, {
      sectorNumbers,
    });
  }

  adminStartGame(): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/admin/board/start`, {});
  }

  adminGetPreparationStatus(): Observable<AdminPreparationStatus[]> {
    return this.http.get<AdminPreparationStatus[]>(`${this.baseUrl}/admin/preparation-status`);
  }

  adminSetPlayerKind(playerId: number, kind: 'HUMAN' | 'COMPUTER'): Observable<void> {
    return this.http.put<void>(`${this.baseUrl}/admin/players/${playerId}/kind`, { kind });
  }

  adminSetAutoResolve(autoResolve: boolean): Observable<void> {
    return this.http.put<void>(`${this.baseUrl}/admin/board/auto-resolve`, { autoResolve });
  }

  endTurn(): Observable<TurnStatus> {
    return this.http.post<TurnStatus>(`${this.baseUrl}/turn/end`, {});
  }

  placePreparationCharacter(sectorNumber: number): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/preparation/character`, { sectorNumber });
  }

  placePreparationBuilding(buildingId: number, sectorNumber: number): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/preparation/buildings/${buildingId}`, {
      sectorNumber,
    });
  }

  distributePreparationUnits(
    sectorNumber: number,
    quantity: number,
    classes: string[],
  ): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/preparation/units`, {
      sectorNumber,
      quantity,
      classes,
    });
  }

  unplacePreparationCharacter(): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/preparation/character`);
  }

  unplacePreparationBuilding(buildingId: number): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/preparation/buildings/${buildingId}`);
  }

  unplacePreparationUnits(
    sectorNumber: number,
    quantity: number,
    classes: string[],
  ): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/preparation/units/undo`, {
      sectorNumber,
      quantity,
      classes,
    });
  }

  resetPreparation(): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/preparation/reset`, {});
  }

  markPreparationReady(): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/preparation/ready`, {});
  }

  unmarkPreparationReady(): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/preparation/ready`);
  }

  adminResetPreparation(playerId: number): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/admin/players/${playerId}/preparation/reset`, {});
  }

  getCurrentPlayer(): Observable<Player> {
    return this.http.get<Player>(`${this.baseUrl}/players/me`);
  }

  sellResourcesBatch(items: SellResourceBatchItem[]): Observable<ResourceBatchSaleResponse> {
    return this.http.post<ResourceBatchSaleResponse>(
      `${this.baseUrl}/players/resources/sell-batch`,
      { items },
    );
  }

  adminExportPlayer(id: number): Observable<Record<string, unknown>> {
    return this.http.get<Record<string, unknown>>(`${this.baseUrl}/admin/players/${id}/export`);
  }

  adminImportPlayer(file: File, password?: string): Observable<Player> {
    const formData = new FormData();
    formData.append('file', file);
    if (password) {
      formData.append('password', password);
    }
    return this.http.post<Player>(`${this.baseUrl}/admin/players/import`, formData);
  }

  adminDeletePlayer(id: number): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/admin/players/${id}`);
  }

  adminUpdatePlayerName(playerId: number, name: string): Observable<void> {
    return this.http.put<void>(`${this.baseUrl}/admin/players/${playerId}/name`, { name });
  }

  adminCreateCharacter(playerId: number, payload: AdminCharacterPayload): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/admin/players/${playerId}/character`, payload);
  }

  adminUpdateCharacter(playerId: number, payload: AdminCharacterPayload): Observable<void> {
    return this.http.put<void>(`${this.baseUrl}/admin/players/${playerId}/character`, payload);
  }

  adminDeleteCharacter(playerId: number): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/admin/players/${playerId}/character`);
  }

  adminReassignSector(sectorNumber: number, playerId: number | null): Observable<void> {
    return this.http.put<void>(`${this.baseUrl}/admin/sectors/${sectorNumber}/owner`, {
      playerId,
    });
  }

  adminGetAudit(
    playerId: number,
    page: number,
    size: number,
  ): Observable<PageResult<AdminAuditEntry>> {
    return this.http.get<PageResult<AdminAuditEntry>>(`${this.baseUrl}/admin/audit`, {
      params: { playerId, page, size },
    });
  }

  adminUpdateRankingComment(playerId: number, comment: string): Observable<void> {
    return this.http.put<void>(`${this.baseUrl}/admin/players/${playerId}/ranking-comment`, {
      comment,
    });
  }

  adminAdjustWinner(playerId: number): Observable<unknown> {
    return this.http.put<unknown>(`${this.baseUrl}/admin/game/winner`, { playerId });
  }

  adminSaveGazette(turn: number, content: GazetteContent): Observable<GazetteAdminIssue> {
    return this.http.put<GazetteAdminIssue>(`${this.baseUrl}/admin/game/gazette/${turn}`, content);
  }

  adminPublishGazette(turn: number, content: GazetteContent): Observable<GazetteAdminIssue> {
    return this.http.post<GazetteAdminIssue>(
      `${this.baseUrl}/admin/game/gazette/${turn}/publish`,
      content,
    );
  }

  adminDeleteGazetteDraft(turn: number): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/admin/game/gazette/${turn}`);
  }

  adminSetMoney(playerId: number, amount: number): Observable<void> {
    return this.http.put<void>(`${this.baseUrl}/admin/players/${playerId}/money`, { amount });
  }

  adminAddResource(playerId: number, name: string, quantity: number): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/admin/players/${playerId}/resources`, {
      name,
      quantity,
    });
  }

  adminRemoveResource(playerId: number, name: string, quantity: number): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/admin/players/${playerId}/resources`, {
      params: { name, quantity },
    });
  }

  adminAddEquipment(playerId: number, name: string, quantity: number): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/admin/players/${playerId}/equipments`, {
      name,
      quantity,
    });
  }

  adminRemoveEquipment(
    playerId: number,
    name: string,
    quantity: number,
    includeEquipped: boolean,
  ): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/admin/players/${playerId}/equipments`, {
      params: { name, quantity, includeEquipped: String(includeEquipped) },
    });
  }

  adminAddUnits(
    playerId: number,
    payload: { type: string; classes: string[]; quantity: number; sectorNumber: number | null },
  ): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/admin/players/${playerId}/units`, payload);
  }

  adminDeleteUnit(playerId: number, unitId: number): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/admin/players/${playerId}/units/${unitId}`);
  }

  adminUpdateUnit(
    playerId: number,
    unitId: number,
    payload: { experience: number; classes: string[]; injured: boolean },
  ): Observable<void> {
    return this.http.put<void>(
      `${this.baseUrl}/admin/players/${playerId}/units/${unitId}`,
      payload,
    );
  }

  adminMoveUnit(playerId: number, unitId: number, sectorNumber: number | null): Observable<void> {
    return this.http.put<void>(`${this.baseUrl}/admin/players/${playerId}/units/${unitId}/sector`, {
      sectorNumber,
    });
  }

  adminEquipUnit(playerId: number, unitId: number, name: string): Observable<void> {
    return this.http.post<void>(
      `${this.baseUrl}/admin/players/${playerId}/units/${unitId}/equipments`,
      { name },
    );
  }

  adminUnequipUnit(playerId: number, unitId: number, name: string): Observable<void> {
    return this.http.delete<void>(
      `${this.baseUrl}/admin/players/${playerId}/units/${unitId}/equipments`,
      { params: { name } },
    );
  }

  adminAddVehicles(
    playerId: number,
    payload: { vehicleType: string; quantity: number; sectorNumber: number | null },
  ): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/admin/players/${playerId}/vehicles`, payload);
  }

  adminDeleteVehicle(playerId: number, vehicleId: number): Observable<void> {
    return this.http.delete<void>(
      `${this.baseUrl}/admin/players/${playerId}/vehicles/${vehicleId}`,
    );
  }

  adminSetVehicleCrew(
    playerId: number,
    vehicleId: number,
    pilotId: number | null,
    passengerIds: number[],
  ): Observable<void> {
    return this.http.put<void>(
      `${this.baseUrl}/admin/players/${playerId}/vehicles/${vehicleId}/crew`,
      { pilotId, passengerIds },
    );
  }

  adminAddBankResource(playerId: number, name: string, quantity: number): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/admin/players/${playerId}/bank/resources`, {
      name,
      quantity,
    });
  }

  adminRemoveBankResource(playerId: number, name: string, quantity: number): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/admin/players/${playerId}/bank/resources`, {
      params: { name, quantity },
    });
  }

  adminAddCacheEquipment(
    playerId: number,
    buildingId: number,
    name: string,
    quantity: number,
  ): Observable<void> {
    return this.http.post<void>(
      `${this.baseUrl}/admin/players/${playerId}/buildings/${buildingId}/equipments`,
      { name, quantity },
    );
  }

  adminRemoveCacheEquipment(
    playerId: number,
    buildingId: number,
    name: string,
    quantity: number,
  ): Observable<void> {
    return this.http.delete<void>(
      `${this.baseUrl}/admin/players/${playerId}/buildings/${buildingId}/equipments`,
      { params: { name, quantity } },
    );
  }

  adminAddBuilding(
    playerId: number,
    payload: { buildingType: string; sectorNumber: number | null },
  ): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/admin/players/${playerId}/buildings`, payload);
  }

  adminDeleteBuilding(playerId: number, buildingId: number): Observable<void> {
    return this.http.delete<void>(
      `${this.baseUrl}/admin/players/${playerId}/buildings/${buildingId}`,
    );
  }

  saveSectorNote(boardId: number, sectorNumber: number, note: string): Observable<void> {
    return this.http.put<void>(`${this.baseUrl}/boards/${boardId}/sectors/${sectorNumber}/note`, {
      note,
    });
  }

  // Board — import en 2 étapes : upload des assets visuels (image + SVG),
  // puis import du board.json en lui passant les URLs renvoyées par l'étape 1.
  adminUploadBoardAssets(
    mapImage: File,
    svgOverlay: File,
  ): Observable<{ mapImageUrl: string; svgOverlayUrl: string; svgSectorCount: number }> {
    const formData = new FormData();
    formData.append('mapImage', mapImage);
    formData.append('svgOverlay', svgOverlay);
    return this.http.post<{ mapImageUrl: string; svgOverlayUrl: string; svgSectorCount: number }>(
      `${this.baseUrl}/admin/boards/assets`,
      formData,
    );
  }

  adminImportBoard(
    file: File,
    mapImageUrl?: string,
    svgOverlayUrl?: string,
    name?: string,
    autoResolve?: boolean,
  ): Observable<Board> {
    const formData = new FormData();
    formData.append('file', file);
    if (mapImageUrl) formData.append('mapImageUrl', mapImageUrl);
    if (svgOverlayUrl) formData.append('svgOverlayUrl', svgOverlayUrl);
    if (name) formData.append('name', name);
    if (autoResolve !== undefined) formData.append('autoResolve', String(autoResolve));
    return this.http.post<Board>(`${this.baseUrl}/admin/boards/import`, formData);
  }

  // Tour courant (admin) — source unique de vérité gérée par TurnService côté backend.
  getCurrentTurn(): Observable<number> {
    return this.http.get<number>(`${this.baseUrl}/turn/current`);
  }

  adminGetCurrentTurn(): Observable<{ currentTurn: number }> {
    return this.http.get<{ currentTurn: number }>(`${this.baseUrl}/admin/turn/current`);
  }

  // Aperçu (dry-run) de la résolution des mouvements du tour courant :
  // calcule les conflits potentiels sans persister (ordres laissés PENDING).
  adminPreviewMovements(): Observable<MovementResolutionResult> {
    return this.http.post<MovementResolutionResult>(
      `${this.baseUrl}/admin/turn/movements/preview`,
      {},
    );
  }

  // Résolution pas-à-pas par hop : l'admin démarre la session, avance hop par
  // hop, résout manuellement chaque bataille du hop courant, puis finalise
  // (incrémente le tour). Verrouille les autres résolutions pendant la session.
  adminStartResolution(): Observable<TurnResolutionState> {
    return this.http.post<TurnResolutionState>(`${this.baseUrl}/admin/turn/resolve/start`, {});
  }

  adminGetResolutionState(): Observable<TurnResolutionState> {
    return this.http.get<TurnResolutionState>(`${this.baseUrl}/admin/turn/resolve/state`);
  }

  adminAdvanceHop(): Observable<TurnResolutionState> {
    return this.http.post<TurnResolutionState>(`${this.baseUrl}/admin/turn/resolve/next-hop`, {});
  }

  adminResolveBattle(conflictId: number): Observable<ResolvedBattle> {
    return this.http.post<ResolvedBattle>(
      `${this.baseUrl}/admin/turn/resolve/resolve-battle`,
      {},
      { params: { conflictId } },
    );
  }

  adminResolveElimination(
    victimPlayerId: number,
    killerPlayerId: number | null,
  ): Observable<TurnResolutionState> {
    return this.http.post<TurnResolutionState>(
      `${this.baseUrl}/admin/turn/resolve/elimination`,
      {},
      {
        params: {
          victimPlayerId,
          ...(killerPlayerId !== null ? { killerPlayerId } : {}),
        },
      },
    );
  }

  adminFinalizeResolution(): Observable<TurnFinalizeResult> {
    return this.http.post<TurnFinalizeResult>(`${this.baseUrl}/admin/turn/resolve/finalize`, {});
  }

  adminAbortResolution(): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/admin/turn/resolve`);
  }

  adminGetTurnJournal(turn: number): Observable<TurnExport> {
    return this.http.get<TurnExport>(`${this.baseUrl}/admin/turn-journals/${turn}`);
  }

  adminSeedDevScenario(): Observable<ScenarioSummary> {
    return this.http.post<ScenarioSummary>(
      `${this.baseUrl}/admin/dev/seed-resolution-scenario`,
      {},
    );
  }

  adminSeedStandoffScenario(): Observable<ScenarioSummary> {
    return this.http.post<ScenarioSummary>(`${this.baseUrl}/admin/dev/seed-standoff-scenario`, {});
  }

  adminSeedCombatScenario(code: string): Observable<ScenarioSummary> {
    return this.http.post<ScenarioSummary>(
      `${this.baseUrl}/admin/dev/seed-combat-scenario/${encodeURIComponent(code)}`,
      {},
    );
  }

  adminSeedExchangeScenario(): Observable<ExchangeScenarioSummary> {
    return this.http.post<ExchangeScenarioSummary>(
      `${this.baseUrl}/admin/dev/seed-exchange-scenario`,
      {},
    );
  }

  adminSeedAllianceScenario(): Observable<ScenarioSummary> {
    return this.http.post<ScenarioSummary>(`${this.baseUrl}/admin/dev/seed-alliance-scenario`, {});
  }

  adminSeedResourceSaleScenario(): Observable<ScenarioSummary> {
    return this.http.post<ScenarioSummary>(
      `${this.baseUrl}/admin/dev/seed-resource-sale-scenario`,
      {},
    );
  }

  adminPlayDemoTurns(): Observable<ScenarioSummary> {
    return this.http.post<ScenarioSummary>(`${this.baseUrl}/admin/dev/play-demo-turns`, {});
  }

  adminSeedEndGame(): Observable<ScenarioSummary> {
    return this.http.post<ScenarioSummary>(`${this.baseUrl}/admin/dev/seed-end-game`, {});
  }

  adminNavigateToTurn(turn: number): Observable<{ currentTurn: number }> {
    return this.http.post<{ currentTurn: number }>(`${this.baseUrl}/admin/dev/turn/${turn}`, {});
  }

  getPlayerVehicles(): Observable<Vehicle[]> {
    return this.http.get<Vehicle[]>(`${this.baseUrl}/vehicles/my`);
  }

  getReserveUnits(): Observable<Unit[]> {
    return this.http.get<Unit[]>(`${this.baseUrl}/units/reserve`);
  }

  buyUnitsBatch(items: BuyUnitBatchItem[]): Observable<Unit[]> {
    return this.http.post<Unit[]>(`${this.baseUrl}/units/buy-batch`, { items });
  }

  placeUnit(unitId: number, boardId: number, sectorNumber: number): Observable<Unit> {
    return this.http.post<Unit>(`${this.baseUrl}/units/${unitId}/place`, {
      boardId,
      sectorNumber,
    });
  }

  buyVehiclesBatch(items: BuyVehicleBatchItem[]): Observable<Vehicle[]> {
    return this.http.post<Vehicle[]>(`${this.baseUrl}/vehicles/buy-batch`, { items });
  }

  placeVehicle(vehicleId: number, boardId: number, sectorNumber: number): Observable<Vehicle> {
    return this.http.post<Vehicle>(`${this.baseUrl}/vehicles/${vehicleId}/place`, {
      boardId,
      sectorNumber,
    });
  }

  setVehicleCrew(
    vehicleId: number,
    pilotId: number | null,
    passengerIds: number[],
  ): Observable<Vehicle> {
    return this.http.put<Vehicle>(`${this.baseUrl}/vehicles/${vehicleId}/crew`, {
      pilotId,
      passengerIds,
    });
  }

  placeVehicleMovement(vehicleId: number, route: number[]): Observable<MovementOrder> {
    return this.http.post<MovementOrder>(`${this.baseUrl}/vehicles/${vehicleId}/movement`, {
      route,
    });
  }

  buyEquipments(items: BuyEquipmentItem[]): Observable<Player> {
    return this.http.post<Player>(`${this.baseUrl}/players/equipment/buy`, items);
  }

  assignUnitEquipment(unitId: number, equipmentName: string): Observable<Unit> {
    return this.http.post<Unit>(`${this.baseUrl}/units/${unitId}/equipment`, {
      equipmentName,
    });
  }

  autoEquipUnits(categories: string[], equipmentNames: string[]): Observable<AutoEquipResult> {
    return this.http.post<AutoEquipResult>(`${this.baseUrl}/units/auto-equip`, {
      categories,
      equipmentNames,
    });
  }

  removeUnitEquipment(unitId: number, equipmentName: string): Observable<Unit> {
    return this.http.delete<Unit>(`${this.baseUrl}/units/${unitId}/equipment`, {
      body: { equipmentName },
    });
  }

  placeFootOrder(entityIds: number[], route: number[]): Observable<MovementOrder> {
    return this.http.post<MovementOrder>(`${this.baseUrl}/units/movement/foot`, {
      entityIds,
      route,
    });
  }

  getPlayerMovementOrders(): Observable<MovementOrder[]> {
    return this.http.get<MovementOrder[]>(`${this.baseUrl}/units/movement`);
  }

  cancelMovementOrder(orderId: number): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/units/movement/${orderId}`);
  }

  placeSniperOrder(unitId: number, targetSectorNumber: number): Observable<SniperOrder> {
    return this.http.post<SniperOrder>(`${this.baseUrl}/units/${unitId}/sniper-orders`, {
      targetSectorNumber,
    });
  }

  getPlayerSniperOrders(): Observable<SniperOrder[]> {
    return this.http.get<SniperOrder[]>(`${this.baseUrl}/units/sniper-orders`);
  }

  cancelSniperOrder(orderId: number): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/units/sniper-orders/${orderId}`);
  }

  getPlayerActions(): Observable<PlayerAction[]> {
    return this.http.get<PlayerAction[]>(`${this.baseUrl}/players/actions`);
  }

  getBattleReports(): Observable<BattleReport[]> {
    return this.http.get<BattleReport[]>(`${this.baseUrl}/battle-reports`);
  }

  undoPlayerActions(actionId: number): Observable<PlayerAction[]> {
    return this.http.post<PlayerAction[]>(`${this.baseUrl}/players/actions/${actionId}/undo`, {});
  }

  undoAllPlayerActions(): Observable<PlayerAction[]> {
    return this.http.post<PlayerAction[]>(`${this.baseUrl}/players/actions/undo-all`, {});
  }

  harvest(choice: HarvestChoice, sectorNumbers: number[]): Observable<PlayerAction[]> {
    return this.http.post<PlayerAction[]>(`${this.baseUrl}/players/actions/harvest`, {
      choice,
      sectorNumbers,
    });
  }

  moveBuilding(buildingId: number, boardId: number, newSectorNumber: number): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/buildings/${buildingId}/move`, {
      boardId,
      newSectorNumber,
    });
  }

  discardWeaponCacheEquipment(
    buildingId: number,
    equipmentName: string,
    quantity: number,
  ): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/buildings/${buildingId}/weapon-cache/discard`, {
      equipmentName,
      quantity,
    });
  }

  getExchangeOffers(): Observable<ExchangeOffer[]> {
    return this.http.get<ExchangeOffer[]>(`${this.baseUrl}/bank/offers`);
  }

  createExchangeOffer(payload: CreateExchangeOfferPayload): Observable<ExchangeOffer> {
    return this.http.post<ExchangeOffer>(`${this.baseUrl}/bank/offers`, payload);
  }

  acceptExchangeOffer(offerId: number): Observable<ExchangeOffer> {
    return this.http.post<ExchangeOffer>(`${this.baseUrl}/bank/offers/${offerId}/accept`, {});
  }

  declineExchangeOffer(offerId: number): Observable<ExchangeOffer> {
    return this.http.post<ExchangeOffer>(`${this.baseUrl}/bank/offers/${offerId}/decline`, {});
  }

  cancelExchangeOffer(offerId: number): Observable<ExchangeOffer> {
    return this.http.post<ExchangeOffer>(`${this.baseUrl}/bank/offers/${offerId}/cancel`, {});
  }

  getAllianceMe(): Observable<AllianceMe> {
    return this.http.get<AllianceMe>(`${this.baseUrl}/alliances/me`);
  }

  getPlayerSummaries(size = 100): Observable<PageResult<Player>> {
    return this.http.get<PageResult<Player>>(`${this.baseUrl}/players`, { params: { size } });
  }

  proposeAlliance(kind: ProposalKind, targetPlayerId: number): Observable<AllianceProposal> {
    return this.http.post<AllianceProposal>(`${this.baseUrl}/alliances/proposals`, {
      kind,
      targetPlayerId,
    });
  }

  acceptAllianceProposal(proposalId: number): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/alliances/proposals/${proposalId}/accept`, {});
  }

  declineAllianceProposal(proposalId: number): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/alliances/proposals/${proposalId}/decline`, {});
  }

  withdrawAllianceProposal(proposalId: number): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/alliances/proposals/${proposalId}`);
  }

  betrayAlliance(allianceId: number): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/alliances/${allianceId}/betray`, {});
  }

  getAnnouncements(): Observable<Announcement[]> {
    return this.http.get<Announcement[]>(`${this.baseUrl}/announcements`);
  }

  adminGetPendingCaptures(): Observable<PendingCapture[]> {
    return this.http.get<PendingCapture[]>(`${this.baseUrl}/admin/pending-captures`);
  }

  adminResolvePendingCapture(pendingId: number, playerId: number): Observable<void> {
    return this.http.post<void>(
      `${this.baseUrl}/admin/pending-captures/${pendingId}/resolve`,
      null,
      {
        params: { playerId },
      },
    );
  }

  adminDismissPendingCapture(pendingId: number): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/admin/pending-captures/${pendingId}`);
  }

  getNotifications(): Observable<NotificationFeed> {
    return this.http.get<NotificationFeed>(`${this.baseUrl}/notifications`);
  }

  markNotificationRead(notificationId: number): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/notifications/${notificationId}/read`, {});
  }

  markNotificationUnread(notificationId: number): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/notifications/${notificationId}/unread`, {});
  }

  markAllNotificationsRead(): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/notifications/read-all`, {});
  }
}
