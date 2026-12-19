package com.mg.nmlonline.domain.service;

import com.mg.nmlonline.api.dto.AutoEquipResultDto;
import com.mg.nmlonline.api.dto.BuyEquipmentItemDto;
import com.mg.nmlonline.api.dto.BuyUnitRequestDto;
import com.mg.nmlonline.domain.model.action.PlayerAction;
import com.mg.nmlonline.domain.model.action.PlayerActionStatus;
import com.mg.nmlonline.domain.model.action.PlayerActionType;
import com.mg.nmlonline.domain.model.board.Board;
import com.mg.nmlonline.domain.model.building.Building;
import com.mg.nmlonline.domain.model.building.WeaponCache;
import com.mg.nmlonline.domain.model.equipment.Equipment;
import com.mg.nmlonline.domain.model.movement.MovementOrder;
import com.mg.nmlonline.domain.model.player.Player;
import com.mg.nmlonline.domain.model.sector.Sector;
import com.mg.nmlonline.domain.model.unit.Unit;
import com.mg.nmlonline.domain.model.unit.UnitClass;
import com.mg.nmlonline.domain.model.unit.UnitType;
import com.mg.nmlonline.domain.model.vehicle.Vehicle;
import com.mg.nmlonline.infrastructure.repository.BoardRepository;
import com.mg.nmlonline.infrastructure.repository.PlayerActionRepository;
import com.mg.nmlonline.infrastructure.repository.PlayerRepository;
import com.mg.nmlonline.infrastructure.repository.UnitRepository;
import com.mg.nmlonline.infrastructure.repository.VehicleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
public class ComputerPlayerService {

    private static final Logger logger = LoggerFactory.getLogger(ComputerPlayerService.class);
    private static final double HQ_RECONSTRUCTION_COST = 7500;
    private static final double EQUIPMENT_BUDGET_CAP = 6000;
    private static final Map<UnitClass, String> EQUIPMENT_BY_CLASS = Map.of(
            UnitClass.LEGER, "Pistolet 9mm",
            UnitClass.TIREUR, "Mitrailleuse",
            UnitClass.MASTODONTE, "Fusil à pompe");

    private final BoardRepository boardRepository;
    private final PlayerRepository playerRepository;
    private final UnitRepository unitRepository;
    private final PlayerActionRepository actionRepository;
    private final VehicleRepository vehicleRepository;
    private final PlayerService playerService;
    private final UnitService unitService;
    private final MovementService movementService;
    private final BuildingService buildingService;
    private final EquipmentService equipmentService;
    private final PreparationService preparationService;
    private final TurnLock turnLock;
    private final TransactionTemplate transactionTemplate;

    public ComputerPlayerService(BoardRepository boardRepository,
                                 PlayerRepository playerRepository,
                                 UnitRepository unitRepository,
                                 PlayerActionRepository actionRepository,
                                 VehicleRepository vehicleRepository,
                                 PlayerService playerService,
                                 UnitService unitService,
                                 MovementService movementService,
                                 BuildingService buildingService,
                                 EquipmentService equipmentService,
                                 PreparationService preparationService,
                                 TurnLock turnLock,
                                 PlatformTransactionManager transactionManager) {
        this.boardRepository = boardRepository;
        this.playerRepository = playerRepository;
        this.unitRepository = unitRepository;
        this.actionRepository = actionRepository;
        this.vehicleRepository = vehicleRepository;
        this.playerService = playerService;
        this.unitService = unitService;
        this.movementService = movementService;
        this.buildingService = buildingService;
        this.equipmentService = equipmentService;
        this.preparationService = preparationService;
        this.turnLock = turnLock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /** Appelé une fois par tour, avant la résolution : chaque joueur ordinateur agit dans sa propre transaction. */
    public void playTurn(Long boardId) {
        Board board = boardRepository.findById(boardId).orElse(null);
        if (board == null || board.isFinished() || board.isPreparation() || turnLock.isLocked(boardId)) {
            return;
        }
        int turn = board.getCurrentTurn();
        List<Long> computerIds = playerRepository.findByBoardId(boardId).stream()
                .filter(Player::isComputer)
                .filter(player -> !player.isEliminated())
                .filter(player -> !player.hasEndedTurn(turn))
                .map(Player::getId)
                .toList();
        for (Long playerId : computerIds) {
            try {
                transactionTemplate.executeWithoutResult(status -> playComputerTurn(playerId, boardId, turn));
            } catch (RuntimeException e) {
                logger.warn("Tour ordinateur ignoré pour le joueur {} (partie {}, tour {}) : {}",
                        playerId, boardId, turn, e.getMessage(), e);
            }
        }
    }

    /** Placement initial d'un joueur ordinateur, dans la transaction de démarrage de partie. */
    public void prepareForStart(Player player, Board board) {
        if (!player.isComputer()) {
            return;
        }
        List<Sector> owned = board.getSectorsByOwner(player.getId()).stream()
                .sorted(Comparator.comparingInt(Sector::getNumber))
                .toList();
        if (owned.isEmpty()) {
            return;
        }
        Long boardId = board.getId();
        if (player.getCharacter() != null && player.getCharacter().getSector() == null) {
            preparationService.placeCharacterForPlayer(player.getId(), boardId,
                    owned.getFirst().getNumber());
        }
        List<Building> buildings = player.getBuildings().stream()
                .filter(building -> building.getSector() == null)
                .sorted(Comparator.comparing(Building::getId,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        for (int i = 0; i < buildings.size(); i++) {
            Sector target = owned.get(i % owned.size());
            preparationService.placeBuildingForPlayer(player.getId(), boardId,
                    buildings.get(i).getId(), target.getNumber());
        }
        int total = (int) unitRepository.findByPlayerIdAndSectorIsNull(player.getId()).stream()
                .filter(unit -> !unit.isDestroyed() && unit.getClasses().isEmpty())
                .count();
        if (total == 0) {
            return;
        }
        int sectors = owned.size();
        int base = total / sectors;
        int remainder = total % sectors;
        for (int i = 0; i < sectors; i++) {
            int quantity = base + (i < remainder ? 1 : 0);
            if (quantity <= 0) {
                continue;
            }
            int leger = quantity * 3 / 5;
            int tireur = quantity / 4;
            int mastodonte = quantity - leger - tireur;
            distribute(owned.get(i).getNumber(), "LEGER", leger, player.getId(), boardId);
            distribute(owned.get(i).getNumber(), "TIREUR", tireur, player.getId(), boardId);
            distribute(owned.get(i).getNumber(), "MASTODONTE", mastodonte,
                    player.getId(), boardId);
        }
    }

    private void distribute(int sectorNumber, String unitClass, int quantity,
                            Long playerId, Long boardId) {
        if (quantity <= 0) {
            return;
        }
        preparationService.distributeUnitsForPlayer(playerId, boardId, sectorNumber, quantity,
                List.of(unitClass));
    }

    private void playComputerTurn(Long playerId, Long boardId, int turn) {
        Board board = boardRepository.findById(boardId)
                .orElseThrow(() -> new IllegalStateException("Plateau introuvable : " + boardId));
        if (board.isFinished() || board.isPreparation() || board.getCurrentTurn() != turn) {
            return;
        }
        Player player = playerRepository.findByIdForUpdate(playerId)
                .orElseThrow(() -> new IllegalStateException("Joueur introuvable : " + playerId));
        if (!player.isComputer() || player.isEliminated() || !boardId.equals(player.getBoardId())
                || player.hasEndedTurn(turn) || turnLock.isLocked(boardId)) {
            return;
        }
        if (!board.getSectorsByOwner(playerId).isEmpty()) {
            reconstructHeadquartersIfNeeded(player, boardId);
            double money = player.getStats().getMoney();
            double equipmentBudget = Math.min(EQUIPMENT_BUDGET_CAP, money * 0.25);
            buyUnits(player, boardId, turn, money - equipmentBudget);
            placeReserveUnits(player, board);
            buyAndEquip(player, board, equipmentBudget);
            issueMovementOrders(player, board, turn);
        }
        player.setTurnReadyTurn(turn);
        playerRepository.save(player);
    }

    private void reconstructHeadquartersIfNeeded(Player player, Long boardId) {
        if (player.getStats().getMoney() < HQ_RECONSTRUCTION_COST) {
            return;
        }
        buildingService.getHeadquarters(player.getId()).ifPresent(hq -> {
            if (!hq.isOperational() && !hq.isCaptured()) {
                buildingService.reconstructHeadquartersSameLocation(player.getId(), boardId);
            }
        });
    }

    private void buyUnits(Player player, Long boardId, int turn, double budget) {
        double remainingBudget = budget;
        Map<String, Integer> purchased = purchasedByType(player.getId(), turn);
        List<BuyUnitRequestDto> items = new ArrayList<>();
        List<UnitType> order = List.of(UnitType.LARBIN, UnitType.VOYOU, UnitType.MALFRAT);
        Map<UnitType, String> classByType = Map.of(
                UnitType.LARBIN, UnitClass.LEGER.name(),
                UnitType.VOYOU, UnitClass.TIREUR.name(),
                UnitType.MALFRAT, UnitClass.MASTODONTE.name());
        for (UnitType type : order) {
            if (!type.isAvailableAt(turn)) {
                continue;
            }
            int available = type.maxPerTurnAt(turn) - purchased.getOrDefault(type.name(), 0);
            if (available <= 0 || type.getCost() <= 0) {
                continue;
            }
            int quantity = (int) Math.min(available, Math.floor(remainingBudget / type.getCost()));
            if (quantity <= 0) {
                continue;
            }
            BuyUnitRequestDto request = new BuyUnitRequestDto();
            request.setUnitType(type.name());
            request.setUnitClass(classByType.get(type));
            request.setQuantity(quantity);
            items.add(request);
            remainingBudget -= (double) quantity * type.getCost();
        }
        if (!items.isEmpty()) {
            unitService.buyUnitsForPlayer(player.getId(), items, boardId);
        }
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

    private void placeReserveUnits(Player player, Board board) {
        List<Sector> owned = board.getSectorsByOwner(player.getId()).stream()
                .sorted(Comparator.comparingInt(Sector::getNumber))
                .toList();
        if (owned.isEmpty()) {
            return;
        }
        List<Unit> reserves = unitRepository.findByPlayerIdAndSectorIsNull(player.getId()).stream()
                .filter(unit -> !unit.isDestroyed())
                .sorted(Comparator.comparing(Unit::getId))
                .toList();
        int index = 0;
        for (Unit unit : reserves) {
            if (unit.getClasses().isEmpty()) {
                unit.setClasses(List.of(UnitClass.LEGER));
                unit.recalculateBaseStats();
                unitRepository.save(unit);
            }
            Sector target = owned.get(index % owned.size());
            unitService.placeUnitForPlayer(player.getId(), unit.getId(), board.getId(),
                    target.getNumber());
            index++;
        }
    }

    private void buyAndEquip(Player player, Board board, double budget) {
        if (budget < 100) {
            return;
        }
        List<Unit> deployed = board.getSectorsByOwner(player.getId()).stream()
                .flatMap(sector -> sector.getArmy().stream())
                .filter(unit -> player.getId().equals(unit.getPlayerId()) && !unit.isDestroyed())
                .toList();
        UnitClass[] classes = {UnitClass.LEGER, UnitClass.TIREUR, UnitClass.MASTODONTE};
        List<Equipment> equipmentChoices = new ArrayList<>();
        List<Long> remainingNeeded = new ArrayList<>();
        for (UnitClass unitClass : classes) {
            Equipment equipment = equipmentService.findByName(EQUIPMENT_BY_CLASS.get(unitClass))
                    .orElse(null);
            if (equipment == null || equipment.getCost() <= 0) {
                continue;
            }
            long needy = deployed.stream()
                    .filter(unit -> unit.getClasses().contains(unitClass))
                    .filter(unit -> unit.canEquip(equipment))
                    .count();
            if (needy == 0) {
                continue;
            }
            equipmentChoices.add(equipment);
            remainingNeeded.add(needy);
        }
        int[] quantities = new int[equipmentChoices.size()];
        double remainingBudget = budget;
        boolean progressed = true;
        while (progressed) {
            progressed = false;
            for (int i = 0; i < equipmentChoices.size(); i++) {
                Equipment equipment = equipmentChoices.get(i);
                if (remainingNeeded.get(i) > 0 && remainingBudget >= equipment.getCost()) {
                    remainingNeeded.set(i, remainingNeeded.get(i) - 1);
                    quantities[i]++;
                    remainingBudget -= equipment.getCost();
                    progressed = true;
                }
            }
        }
        List<BuyEquipmentItemDto> items = new ArrayList<>();
        int totalQuantity = 0;
        for (int i = 0; i < equipmentChoices.size(); i++) {
            if (quantities[i] == 0) {
                continue;
            }
            BuyEquipmentItemDto item = new BuyEquipmentItemDto();
            item.setName(equipmentChoices.get(i).getName());
            item.setQuantity(quantities[i]);
            items.add(item);
            totalQuantity += quantities[i];
        }
        if (items.isEmpty()) {
            return;
        }
        List<WeaponCache> caches = player.getUsableWeaponCaches();
        if (!caches.isEmpty()) {
            int requiredCapacity = totalQuantity;
            WeaponCache target = caches.stream()
                    .filter(cache -> cache.getAvailableCapacity() >= requiredCapacity)
                    .findFirst()
                    .orElse(null);
            if (target == null) {
                return;
            }
            for (BuyEquipmentItemDto item : items) {
                item.setCacheId(target.getId());
            }
        }
        playerService.buyEquipments(player.getId(), items);
        AutoEquipResultDto result = unitService.autoEquipForPlayer(
                player.getId(), null, null, board.getId());
        logger.debug("Équipement ordinateur {} : {} équipement(s) sur {} unité(s)",
                player.getName(), result.getEquippedCount(), result.getUnitCount());
    }

    private void issueMovementOrders(Player player, Board board, int turn) {
        Long playerId = player.getId();
        List<Sector> owned = board.getSectorsByOwner(playerId).stream()
                .sorted(Comparator.comparingInt(Sector::getNumber))
                .toList();
        if (owned.isEmpty()) {
            return;
        }
        Integer hqSector = buildingService.getHeadquarters(playerId)
                .map(hq -> hq.getSector() != null ? hq.getSector().getNumber() : null)
                .orElse(null);
        Set<Long> orderedEntities = new HashSet<>();
        for (MovementOrder order : movementService.getPlayerOrders(playerId, turn)) {
            orderedEntities.addAll(order.getEntityIds());
        }
        Set<Long> inVehicles = new HashSet<>();
        for (Vehicle vehicle : vehicleRepository.findByPlayerId(playerId)) {
            if (vehicle.getPilot() != null && vehicle.getPilot().getId() != null) {
                inVehicles.add(vehicle.getPilot().getId());
            }
            for (var passenger : vehicle.getPassengers()) {
                if (passenger != null && passenger.getId() != null) {
                    inVehicles.add(passenger.getId());
                }
            }
        }
        Set<Integer> targeted = new HashSet<>();
        for (Sector sector : owned) {
            List<Unit> sectorUnits = sector.getArmy().stream()
                    .filter(unit -> playerId.equals(unit.getPlayerId()) && !unit.isDestroyed())
                    .toList();
            if (sectorUnits.isEmpty()) {
                continue;
            }
            boolean threatened = sector.getNeighbors().stream()
                    .map(board::getSector)
                    .filter(Objects::nonNull)
                    .anyMatch(neighbor -> neighbor.getOwnerId() != null
                            && !playerId.equals(neighbor.getOwnerId()));
            double keepRatio = threatened ? 0.6
                    : (Objects.equals(hqSector, sector.getNumber()) ? 0.5 : 0.4);
            int garrison = (int) Math.ceil(sectorUnits.size() * keepRatio);
            int movable = sectorUnits.size() - garrison;
            if (movable <= 0) {
                continue;
            }
            List<Sector> candidates = sector.getNeighbors().stream()
                    .map(board::getSector)
                    .filter(Objects::nonNull)
                    .filter(neighbor -> !playerId.equals(neighbor.getOwnerId()))
                    .filter(neighbor -> !targeted.contains(neighbor.getNumber()))
                    .sorted(Comparator
                            .comparingInt((Sector neighbor) -> neighbor.getOwnerId() == null ? 0 : 1)
                            .thenComparing(Comparator.comparingDouble(Sector::getIncome).reversed())
                            .thenComparingInt(Sector::getNumber))
                    .toList();
            Sector target = null;
            for (Sector candidate : candidates) {
                if (candidate.getOwnerId() != null && movable < 5) {
                    continue;
                }
                target = candidate;
                break;
            }
            if (target == null) {
                continue;
            }
            List<Long> movers = sectorUnits.stream()
                    .filter(unit -> unit.getId() != null
                            && !orderedEntities.contains(unit.getId())
                            && !inVehicles.contains(unit.getId()))
                    .sorted(Comparator.comparing(Unit::getId))
                    .limit(movable)
                    .map(Unit::getId)
                    .toList();
            if (movers.isEmpty()) {
                continue;
            }
            unitService.placeFootOrderForPlayer(playerId, movers,
                    List.of(sector.getNumber(), target.getNumber()), board.getId());
            orderedEntities.addAll(movers);
            targeted.add(target.getNumber());
        }
    }
}
