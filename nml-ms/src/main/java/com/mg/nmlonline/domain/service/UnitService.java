package com.mg.nmlonline.domain.service;

import com.mg.nmlonline.api.dto.AutoEquipResultDto;
import com.mg.nmlonline.api.dto.BuyUnitRequestDto;
import com.mg.nmlonline.api.dto.MovementOrderDto;
import com.mg.nmlonline.api.dto.UnitCatalogDto;
import com.mg.nmlonline.api.dto.UnitCatalogEntryDto;
import com.mg.nmlonline.api.dto.UnitDto;
import com.mg.nmlonline.domain.exception.InsufficientFundsException;
import com.mg.nmlonline.domain.model.action.PlayerAction;
import com.mg.nmlonline.domain.model.action.PlayerActionStatus;
import com.mg.nmlonline.domain.model.action.PlayerActionType;
import com.mg.nmlonline.domain.model.board.Board;
import com.mg.nmlonline.domain.model.equipment.Equipment;
import com.mg.nmlonline.domain.model.equipment.EquipmentCategory;
import com.mg.nmlonline.domain.model.equipment.EquipmentStack;
import com.mg.nmlonline.domain.model.movement.MovementOrder;
import com.mg.nmlonline.domain.model.player.Player;
import com.mg.nmlonline.domain.model.sector.Sector;
import com.mg.nmlonline.domain.model.unit.Unit;
import com.mg.nmlonline.domain.model.unit.UnitClass;
import com.mg.nmlonline.domain.model.unit.UnitEquipment;
import com.mg.nmlonline.domain.model.unit.UnitType;
import com.mg.nmlonline.infrastructure.repository.PlayerActionRepository;
import com.mg.nmlonline.infrastructure.repository.SectorRepository;
import com.mg.nmlonline.infrastructure.repository.SniperOrderRepository;
import com.mg.nmlonline.infrastructure.repository.UnitRepository;
import com.mg.nmlonline.mapper.MovementMapper;
import com.mg.nmlonline.mapper.UnitMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Gestion des unités par un joueur authentifié : recrutement, équipement et ordres à pied.
 *
 * <p>Ownership : {@code playerId} jamais lu depuis le corps — re-dérivé du {@code userId}
 * du JWT ; tout écart lève {@link SecurityException} → 403.
 */
@Service
@Transactional
public class UnitService {

    private final BoardService boardService;
    private final PlayerService playerService;
    private final PlayerActionService playerActionService;
    private final MovementService movementService;
    private final TurnService turnService;
    private final TurnLock turnLock;
    private final UnitRepository unitRepository;
    private final PlayerActionRepository actionRepository;
    private final SectorRepository sectorRepository;
    private final SniperOrderRepository sniperOrderRepository;
    private final UnitMapper unitMapper;
    private final MovementMapper movementMapper;
    private final EntityManager em;

    public UnitService(BoardService boardService,
                        PlayerService playerService,
                        PlayerActionService playerActionService,
                        MovementService movementService,
                        TurnService turnService,
                        TurnLock turnLock,
                        UnitRepository unitRepository,
                        PlayerActionRepository actionRepository,
                        SectorRepository sectorRepository,
                        SniperOrderRepository sniperOrderRepository,
                        UnitMapper unitMapper,
                        MovementMapper movementMapper,
                        EntityManager em) {
        this.boardService = boardService;
        this.playerService = playerService;
        this.playerActionService = playerActionService;
        this.movementService = movementService;
        this.turnService = turnService;
        this.turnLock = turnLock;
        this.unitRepository = unitRepository;
        this.actionRepository = actionRepository;
        this.sectorRepository = sectorRepository;
        this.sniperOrderRepository = sniperOrderRepository;
        this.unitMapper = unitMapper;
        this.movementMapper = movementMapper;
        this.em = em;
    }

    public Unit assignEquipment(Long unitId, Long userId, String equipmentName, Long boardId) {
        requireTurnOpen(boardId);
        Player player = requirePlayerByUserIdForUpdate(userId, boardId);
        Board board = boardService.getBoardById(player.getBoardId())
                .orElseThrow(() -> new IllegalStateException("Aucun plateau disponible."));
        Unit unit = requireUnit(board, unitId);
        requireOwnedBy(unit, player);

        EquipmentStack stack = player.findAvailableEquipmentStack(equipmentName);
        if (stack == null) {
            if (player.findEquipmentStack(equipmentName) == null) {
                throw new IllegalArgumentException(
                        "Équipement \"" + equipmentName + "\" introuvable dans l'inventaire du joueur.");
            }
            throw new IllegalArgumentException(
                    "Aucun exemplaire disponible de \"" + equipmentName + "\" dans l'inventaire.");
        }

        if (!unit.canEquip(stack.getEquipment())) {
            throw new IllegalArgumentException(
                    "L'unité #" + unit.getId() + " ne peut pas équiper \"" + equipmentName
                            + "\" (classe incompatible ou catégorie pleine).");
        }

        unit.addEquipment(stack.getEquipment());
        player.decrementEquipmentAvailability(stack.getEquipment());
        playerService.save(player);
        boardService.save(board);
        playerActionService.recordEquipUnit(player.getId(), unit.getId(), equipmentName);
        return unit;
    }

    public Unit removeEquipment(Long unitId, Long userId, String equipmentName, Long boardId) {
        requireTurnOpen(boardId);
        Player player = requirePlayerByUserIdForUpdate(userId, boardId);
        Board board = boardService.getBoardById(player.getBoardId())
                .orElseThrow(() -> new IllegalStateException("Aucun plateau disponible."));
        Unit unit = requireUnit(board, unitId);
        requireOwnedBy(unit, player);

        // Retrouver l'Equipment du catalogue par nom : s'il n'est plus en stock, on ne peut l'identifier.
        EquipmentStack stack = player.findEquipmentStack(equipmentName);

        if (stack == null) {
            throw new IllegalArgumentException(
                    "Aucun équipement \"" + equipmentName + "\" dans l'inventaire du joueur.");
        }

        // Sans orphanRemoval : em.remove d'une occurrence (les doublons doivent survivre au clic).
        UnitEquipment row = unit.removeOneEquipment(equipmentName);
        if (row == null) {
            throw new IllegalArgumentException(
                    "L'unité #" + unit.getId() + " ne porte pas l'équipement \"" + equipmentName + "\".");
        }
        em.remove(row);

        player.incrementEquipmentAvailability(stack.getEquipment());
        playerService.save(player);
        boardService.save(board);
        playerActionService.recordUnequipUnit(player.getId(), unit.getId(), equipmentName);
        return unit;
    }

    public AutoEquipResultDto autoEquipRemaining(Long userId, List<String> categoryNames,
                                                 List<String> equipmentNames, Long boardId) {
        requireTurnOpen(boardId);
        Player player = requirePlayerByUserIdForUpdate(userId, boardId);
        return autoEquipRemaining(player, categoryNames, equipmentNames, boardId);
    }

    public AutoEquipResultDto autoEquipForPlayer(Long playerId, List<String> categoryNames,
                                                 List<String> equipmentNames, Long boardId) {
        requireTurnOpen(boardId);
        Player player = requirePlayerByIdForUpdate(playerId, boardId);
        return autoEquipRemaining(player, categoryNames, equipmentNames, boardId);
    }

    private AutoEquipResultDto autoEquipRemaining(Player player, List<String> categoryNames,
                                                  List<String> equipmentNames, Long boardId) {
        Board board = boardService.getBoardById(player.getBoardId())
                .orElseThrow(() -> new IllegalStateException("Aucun plateau disponible."));
        List<EquipmentCategory> categories = parseEquipmentCategories(categoryNames);
        Set<String> allowedNames = equipmentNames == null || equipmentNames.isEmpty()
                ? null
                : new HashSet<>(equipmentNames);

        Map<String, Equipment> candidatesByName = new LinkedHashMap<>();
        Map<String, Integer> remainingByName = new HashMap<>();
        for (EquipmentStack stack : player.getAllEquipmentStacks()) {
            Equipment equipment = stack.getEquipment();
            if (equipment == null || stack.getAvailable() <= 0) {
                continue;
            }
            if (allowedNames != null && !allowedNames.contains(equipment.getName())) {
                continue;
            }
            candidatesByName.putIfAbsent(equipment.getName(), equipment);
            remainingByName.merge(equipment.getName(), stack.getAvailable(), Integer::sum);
        }

        Map<EquipmentCategory, List<Equipment>> candidates = new EnumMap<>(EquipmentCategory.class);
        for (Equipment equipment : candidatesByName.values()) {
            candidates.computeIfAbsent(equipment.getCategory(), category -> new ArrayList<>())
                    .add(equipment);
        }
        // Les plus chers d'abord : le catalogue suit cette hiérarchie de puissance par classe.
        for (List<Equipment> list : candidates.values()) {
            list.sort(Comparator.comparingInt(Equipment::getCost).reversed()
                    .thenComparing(Equipment::getName));
        }

        List<Unit> units = unitRepository.findByPlayerIdAndSectorIsNotNull(player.getId()).stream()
                .filter(unit -> !unit.isDestroyed())
                .sorted(Comparator.comparingDouble(Unit::getExperience).reversed()
                        .thenComparing(Unit::getId))
                .toList();

        int equippedCount = 0;
        Set<Long> equippedUnitIds = new HashSet<>();
        for (EquipmentCategory category : categories) {
            List<Equipment> categoryCandidates = candidates.getOrDefault(category, List.of());
            if (categoryCandidates.isEmpty()) {
                continue;
            }
            for (Unit unit : units) {
                while (true) {
                    Equipment chosen = categoryCandidates.stream()
                            .filter(equipment -> remainingByName.getOrDefault(equipment.getName(), 0) > 0)
                            .filter(unit::canEquip)
                            .findFirst()
                            .orElse(null);
                    if (chosen == null) {
                        break;
                    }
                    unit.addEquipment(chosen);
                    player.decrementEquipmentAvailability(chosen);
                    remainingByName.merge(chosen.getName(), -1, Integer::sum);
                    playerActionService.recordEquipUnit(player.getId(), unit.getId(), chosen.getName());
                    equippedCount++;
                    equippedUnitIds.add(unit.getId());
                }
            }
        }

        if (equippedCount > 0) {
            playerService.save(player);
            boardService.save(board);
        }
        return new AutoEquipResultDto(equippedCount, equippedUnitIds.size());
    }

    public MovementOrder placeFootOrder(Long userId, List<Long> entityIds, List<Integer> route, Long boardId) {
        requireTurnOpen(boardId);
        // Verrou joueur : sérialise avec setCrew (occupant vs ordre à pied) sur le même ordre P→V.
        Player player = requirePlayerByUserIdForUpdate(userId, boardId);
        return placeFootOrder(player, entityIds, route, boardId);
    }

    public MovementOrder placeFootOrderForPlayer(Long playerId, List<Long> entityIds,
                                                 List<Integer> route, Long boardId) {
        requireTurnOpen(boardId);
        Player player = requirePlayerByIdForUpdate(playerId, boardId);
        return placeFootOrder(player, entityIds, route, boardId);
    }

    private MovementOrder placeFootOrder(Player player, List<Long> entityIds,
                                         List<Integer> route, Long boardId) {
        Board board = boardService.getBoardById(player.getBoardId())
                .orElseThrow(() -> new IllegalStateException("Aucun plateau disponible."));
        int turn = turnService.getCurrentTurn(boardId);
        List<Long> sniperOrdered = sniperOrderRepository.findPendingUnitIds(boardId, turn, entityIds);
        if (!sniperOrdered.isEmpty()) {
            throw new IllegalArgumentException(
                    "Entité(s) déjà engagée(s) dans un ordre sniper en attente : " + sniperOrdered + ".");
        }
        return movementService.placeFootOrder(player.getId(), turn, entityIds, route, board);
    }

    public List<MovementOrder> getPlayerPendingOrders(Long userId, Long boardId) {
        Player player = requirePlayerByUserId(userId, boardId);
        int turn = turnService.getCurrentTurn(boardId);
        return movementService.getPlayerOrders(player.getId(), turn);
    }

    public void cancelOrder(Long userId, Long orderId, Long boardId) {
        requireTurnOpen(boardId);
        Player player = requirePlayerByUserId(userId, boardId);
        movementService.cancelOrderOrThrow(player.getId(), orderId);
    }

    @Transactional(readOnly = true)
    public UnitCatalogDto getCatalog(Long userId, Long boardId) {
        Player player = requirePlayerByUserId(userId, boardId);
        int turn = turnService.getCurrentTurn(boardId);
        Map<String, Integer> purchased = purchasedByType(player.getId(), turn);

        UnitCatalogDto catalog = new UnitCatalogDto();
        catalog.setClasses(Arrays.stream(UnitClass.values()).map(unitMapper::toUnitClassDto).toList());
        List<UnitCatalogEntryDto> entries = new ArrayList<>();
        for (UnitType type : UnitType.values()) {
            if (!type.isPurchasable()) {
                continue;
            }
            UnitCatalogEntryDto entry = new UnitCatalogEntryDto();
            entry.setName(type.name());
            entry.setCost(type.getCost());
            entry.setBaseAttack(type.getBaseAttack());
            entry.setBaseDefense(type.getBaseDefense());
            entry.setAvailableFromTurn(type.getAvailableFromTurn());
            entry.setMaxPerTurn(type.maxPerTurnAt(turn));
            entry.setPurchasedThisTurn(purchased.getOrDefault(type.name(), 0));
            entry.setAvailableNow(type.isAvailableAt(turn));
            entries.add(entry);
        }
        catalog.setEntries(entries);
        return catalog;
    }

    public List<Unit> buyUnits(Long userId, List<BuyUnitRequestDto> items, Long boardId) {
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("Le panier d'unités est vide");
        }
        requireTurnOpen(boardId);
        Player player = requirePlayerByUserIdForUpdate(userId, boardId);
        return buyUnits(player, items, boardId);
    }

    public List<Unit> buyUnitsForPlayer(Long playerId, List<BuyUnitRequestDto> items, Long boardId) {
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("Le panier d'unités est vide");
        }
        requireTurnOpen(boardId);
        Player player = requirePlayerByIdForUpdate(playerId, boardId);
        return buyUnits(player, items, boardId);
    }

    private List<Unit> buyUnits(Player player, List<BuyUnitRequestDto> items, Long boardId) {
        int turn = turnService.getCurrentTurn(boardId);

        record OrderLine(UnitType type, UnitClass unitClass, int quantity) {
        }
        List<OrderLine> lines = new ArrayList<>();
        Map<UnitType, Long> requested = new EnumMap<>(UnitType.class);
        long totalCost = 0;
        for (BuyUnitRequestDto item : items) {
            UnitType type = parseUnitType(item);
            UnitClass unitClass = parseUnitClass(item.getUnitClass());
            if (!type.isPurchasable()) {
                throw new IllegalArgumentException("Type d'unité non achetable : " + type.name());
            }
            if (!type.isAvailableAt(turn)) {
                throw new IllegalStateException("« " + type.name() + " » est disponible à l'achat à partir du tour "
                        + type.getAvailableFromTurn());
            }
            if (item.getQuantity() < 1) {
                throw new IllegalArgumentException("La quantité doit être au moins 1");
            }
            // Aucune expansion avant validation : une quantité arbitraire ne doit pas allouer de listes.
            lines.add(new OrderLine(type, unitClass, item.getQuantity()));
            requested.merge(type, (long) item.getQuantity(), Long::sum);
            totalCost += (long) type.getCost() * item.getQuantity();
        }

        Map<String, Integer> purchased = purchasedByType(player.getId(), turn);
        for (Map.Entry<UnitType, Long> entry : requested.entrySet()) {
            int max = entry.getKey().maxPerTurnAt(turn);
            long already = purchased.getOrDefault(entry.getKey().name(), 0);
            if (already + entry.getValue() > max) {
                throw new IllegalStateException("Limite d'achat atteinte pour " + entry.getKey().name()
                        + " : " + max + " par tour (déjà " + already + ")");
            }
        }
        if (player.getStats().getMoney() < totalCost) {
            throw new InsufficientFundsException(
                    "Fonds insuffisants pour acheter ces unités (coût total : " + totalCost + " ₡)");
        }

        List<Unit> created = new ArrayList<>();
        for (OrderLine line : lines) {
            for (int i = 0; i < line.quantity(); i++) {
                double startingShare = player.startingShareOf(line.type().getCost());
                if (!player.spendMoney(line.type().getCost())) {
                    throw new InsufficientFundsException("Fonds insuffisants pour acheter l'unité "
                            + line.type().name());
                }
                Unit unit = new Unit(line.type().getMinExp(), line.unitClass());
                unit.setPlayerId(player.getId());
                Unit saved = unitRepository.save(unit);
                created.add(saved);
                playerActionService.recordBuyUnit(player.getId(), saved.getId(), line.type().name(),
                        line.type().getCost(), startingShare);
            }
        }
        playerService.save(player);
        return created;
    }

    public Unit placeUnit(Long userId, Long unitId, Long boardId, int sectorNumber) {
        requireTurnOpen(boardId);
        // Verrou joueur d'abord : sérialise avec l'undo (joueur puis unité) et évite le double placement.
        Player player = requirePlayerByUserIdForUpdate(userId, boardId);
        return placeUnit(player, unitId, boardId, sectorNumber);
    }

    public Unit placeUnitForPlayer(Long playerId, Long unitId, Long boardId, int sectorNumber) {
        requireTurnOpen(boardId);
        Player player = requirePlayerByIdForUpdate(playerId, boardId);
        return placeUnit(player, unitId, boardId, sectorNumber);
    }

    private Unit placeUnit(Player player, Long unitId, Long boardId, int sectorNumber) {
        Unit unit = unitRepository.findById(unitId)
                .orElseThrow(() -> new EntityNotFoundException("Unité introuvable avec l'ID " + unitId));
        if (!player.getId().equals(unit.getPlayerId())) {
            throw new SecurityException("Cette unité ne vous appartient pas");
        }
        if (unit.getSector() != null) {
            throw new IllegalStateException("L'unité est déjà déployée.");
        }
        if (unit.isDestroyed()) {
            throw new IllegalStateException("L'unité est détruite.");
        }
        Sector sector = sectorRepository.findByBoard_IdAndNumber(boardId, sectorNumber)
                .orElseThrow(() -> new EntityNotFoundException("Secteur introuvable"));
        if (!player.getId().equals(sector.getOwnerId())) {
            throw new SecurityException("Vous ne possédez pas ce secteur");
        }
        sector.addUnit(unit);
        unitRepository.save(unit);
        playerActionService.recordPlaceUnit(player.getId(), unit.getId(), boardId, sectorNumber);
        return unit;
    }

    @Transactional(readOnly = true)
    public List<UnitDto> getReserveUnitsDto(Long userId, Long boardId) {
        Player player = requirePlayerByUserId(userId, boardId);
        return unitRepository.findByPlayerIdAndSectorIsNull(player.getId()).stream()
                .map(unitMapper::toDto)
                .toList();
    }

    private Map<String, Integer> purchasedByType(Long playerId, int turn) {
        Map<String, Integer> counts = new HashMap<>();
        for (PlayerAction action : actionRepository.findByPlayerIdAndTurnAndTypeAndStatus(
                playerId, turn, PlayerActionType.BUY_UNIT, PlayerActionStatus.ACTIVE)) {
            if (action.getUnitType() != null) {
                counts.merge(action.getUnitType(), 1, Integer::sum);
            }
        }
        return counts;
    }

    /** Même fermeture que la récolte : un achat pendant la résolution échapperait au placement au QG. */
    private void requireTurnOpen(Long boardId) {
        if (turnLock.isLocked(boardId)) {
            throw new IllegalStateException(
                    "La résolution du tour est en cours — réessayez après la fin du tour");
        }
    }

    private UnitType parseUnitType(BuyUnitRequestDto item) {
        if (item == null || item.getUnitType() == null || item.getUnitType().isBlank()) {
            throw new IllegalArgumentException("Le type d'unité est requis");
        }
        try {
            return UnitType.valueOf(item.getUnitType());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Type d'unité invalide : " + item.getUnitType());
        }
    }

    private UnitClass parseUnitClass(String unitClass) {
        if (unitClass == null || unitClass.isBlank()) {
            throw new IllegalArgumentException("La classe est requise");
        }
        try {
            return UnitClass.valueOf(unitClass);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Classe invalide : " + unitClass);
        }
    }

    private List<EquipmentCategory> parseEquipmentCategories(List<String> names) {
        if (names == null || names.isEmpty()) {
            return List.of(EquipmentCategory.values());
        }
        Set<EquipmentCategory> requested = new HashSet<>();
        for (String name : names) {
            if (name == null || name.isBlank()) {
                continue;
            }
            try {
                requested.add(EquipmentCategory.valueOf(name));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Catégorie d'équipement invalide : " + name);
            }
        }
        if (requested.isEmpty()) {
            throw new IllegalArgumentException("Aucune catégorie d'équipement sélectionnée.");
        }
        return Arrays.stream(EquipmentCategory.values()).filter(requested::contains).toList();
    }

    // === Mapping dans la transaction (classesSet/unitEquipments et route/entityIds sont LAZY) ===

    public UnitDto assignEquipmentDto(Long unitId, Long userId, String equipmentName, Long boardId) {
        return unitMapper.toDto(assignEquipment(unitId, userId, equipmentName, boardId));
    }

    public UnitDto removeEquipmentDto(Long unitId, Long userId, String equipmentName, Long boardId) {
        return unitMapper.toDto(removeEquipment(unitId, userId, equipmentName, boardId));
    }

    public MovementOrderDto placeFootOrderDto(Long userId, List<Long> entityIds, List<Integer> route, Long boardId) {
        return movementMapper.toDto(placeFootOrder(userId, entityIds, route, boardId));
    }

    public List<MovementOrderDto> getPlayerPendingOrdersDto(Long userId, Long boardId) {
        return getPlayerPendingOrders(userId, boardId).stream().map(movementMapper::toDto).toList();
    }

    public List<UnitDto> buyUnitsDto(Long userId, List<BuyUnitRequestDto> items, Long boardId) {
        return buyUnits(userId, items, boardId).stream().map(unitMapper::toDto).toList();
    }

    public UnitDto placeUnitDto(Long userId, Long unitId, Long boardId, int sectorNumber) {
        return unitMapper.toDto(placeUnit(userId, unitId, boardId, sectorNumber));
    }

    private Player requirePlayerByUserId(Long userId, Long boardId) {
        Player player = playerService.findByUserId(userId, boardId);
        if (player == null) {
            throw new EntityNotFoundException("Joueur introuvable pour l'utilisateur " + userId);
        }
        return player;
    }

    private Player requirePlayerByUserIdForUpdate(Long userId, Long boardId) {
        Player player = playerService.findByUserIdForUpdate(userId, boardId);
        if (player == null) {
            throw new EntityNotFoundException("Joueur introuvable pour l'utilisateur " + userId);
        }
        return player;
    }

    private Player requirePlayerByIdForUpdate(Long playerId, Long boardId) {
        Player player = playerService.findByIdForUpdate(playerId);
        if (player == null || !boardId.equals(player.getBoardId())) {
            throw new EntityNotFoundException("Joueur introuvable : " + playerId);
        }
        return player;
    }

    private Unit requireUnit(Board board, Long unitId) {
        if (unitId == null) {
            throw new IllegalArgumentException("L'ID de l'unité est requis.");
        }
        // Lookup direct par ID : évite l'ancien scan (1 SELECT lazy par secteur) jusqu'à trouver l'unité.
        Unit unit = unitRepository.findById(unitId)
                .orElseThrow(() -> new EntityNotFoundException("Unité introuvable avec l'ID " + unitId));
        if (unit.getSector() == null || unit.getSector().getBoard() == null
                || !unit.getSector().getBoard().getId().equals(board.getId())) {
            throw new EntityNotFoundException("Unité introuvable avec l'ID " + unitId);
        }
        return unit;
    }

    private void requireOwnedBy(Unit unit, Player player) {
        if (player.getId() == null || !player.getId().equals(unit.getPlayerId())) {
            throw new SecurityException("Cette unité n'appartient pas au joueur authentifié.");
        }
    }
}
