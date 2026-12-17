package com.mg.nmlonline.domain.model.player;

import com.mg.nmlonline.domain.model.building.Building;
import com.mg.nmlonline.domain.model.building.WeaponCache;
import com.mg.nmlonline.domain.model.equipment.Equipment;
import com.mg.nmlonline.domain.model.equipment.EquipmentCategory;
import com.mg.nmlonline.domain.model.equipment.EquipmentStack;
import com.mg.nmlonline.domain.model.resource.PlayerResource;
import com.mg.nmlonline.domain.model.unit.GameCharacter;
import com.mg.nmlonline.domain.model.unit.Unit;
import com.mg.nmlonline.domain.model.vehicle.Vehicle;
import com.mg.nmlonline.domain.model.vehicle.VehicleType;
import jakarta.persistence.*;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.SQLRestriction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

@Entity
@Table(name = "PLAYERS")
@Getter
@Setter
@NoArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"equipments", "resources"})
public class Player {

    private static final Logger logger = LoggerFactory.getLogger(Player.class);

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "player_seq")
    @SequenceGenerator(name = "player_seq", sequenceName = "players_id_seq", allocationSize = 50)
    @EqualsAndHashCode.Include
    private Long id;

    @Version
    private Long version;

    @Column(nullable = false)
    private String name;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "board_id", nullable = false)
    private Long boardId;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 20)
    private PlayerKind kind = PlayerKind.HUMAN;

    @Enumerated(EnumType.STRING)
    @Column(name = "race")
    private PlayerRace race;

    /** Indice du MJ, exposé publiquement dans le classement militaire. */
    @Column(name = "ranking_comment", length = 500)
    private String rankingComment;

    @Column(nullable = false)
    private boolean eliminated;

    @Enumerated(EnumType.STRING)
    @Column(name = "elimination_cause", length = 40)
    private EliminationCause eliminationCause;

    @Column(name = "eliminated_turn")
    private Integer eliminatedTurn;

    @Column(name = "eliminated_by_player_id")
    private Long eliminatedByPlayerId;

    @Column(name = "preparation_ready", nullable = false)
    private boolean preparationReady;

    @Column(name = "turn_ready_turn")
    private Integer turnReadyTurn;

    @Embedded
    private PlayerStats stats = new PlayerStats();

    @Embedded
    private PlayerBonuses bonuses = new PlayerBonuses();

    @OneToOne(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "character_id")
    private GameCharacter character;

    @OneToMany(mappedBy = "player", cascade = CascadeType.ALL, orphanRemoval = true)
    @BatchSize(size = 20)
    private List<Building> buildings = new ArrayList<>();

    // Contenu de cache/banque : ces lignes gardent player_id (FK NOT NULL), filtrer évite un double inventaire.
    @OneToMany(mappedBy = "player", cascade = CascadeType.ALL, orphanRemoval = true)
    @BatchSize(size = 20)
    @SQLRestriction("weapon_cache_id IS NULL")
    private List<EquipmentStack> equipments = new ArrayList<>();

    // orphanRemoval=true + FK player_id NOT NULL : risque 500 si chemin de transfert ajouté.
    @OneToMany(mappedBy = "player", cascade = CascadeType.ALL, orphanRemoval = true)
    @BatchSize(size = 20)
    @SQLRestriction("bank_id IS NULL")
    private List<PlayerResource> resources = new ArrayList<>();

    public Player(String name) {
        this.name = name;
    }

    public boolean isComputer() {
        return kind == PlayerKind.COMPUTER;
    }

    public boolean hasEndedTurn(int turn) {
        return turnReadyTurn != null && turnReadyTurn == turn;
    }

    /** La capture du QG prime sur la mort du personnage : elle déclenche la conquête totale. */
    public void eliminate(EliminationCause cause, int turn) {
        eliminate(cause, turn, null);
    }

    public void eliminate(EliminationCause cause, int turn, Long byPlayerId) {
        if (eliminated && !(cause == EliminationCause.HEADQUARTERS_CAPTURED
                && eliminationCause != EliminationCause.HEADQUARTERS_CAPTURED)) {
            return;
        }
        eliminated = true;
        eliminationCause = cause;
        eliminatedTurn = turn;
        eliminatedByPlayerId = byPlayerId;
    }

    public Equipment getEquipmentByString(String name) {
        EquipmentStack stack = findEquipmentStack(name);
        return stack != null ? stack.getEquipment() : null;
    }

    public boolean buyEquipment(Equipment equipment, int quantity) {
        return buyEquipment(equipment, quantity, null);
    }

    public boolean buyEquipment(Equipment equipment, int quantity, WeaponCache cache) {
        if (equipment == null || quantity <=0){
            return false;
        }
        double totalCost = (double) equipment.getCost() * quantity;
        if (spendMoney(totalCost)) {
            if (cache != null) {
                addEquipmentToCache(cache, equipment, quantity);
            } else {
                addEquipmentToStack(equipment, quantity);
            }
            setTotalEquipmentValue();
            calculateTotalEconomyPower();
            return true;
        }
        return false;
    }

    public void addEquipmentToCache(WeaponCache cache, Equipment equipment, int quantity) {
        if (cache == null || equipment == null || quantity <= 0) return;
        EquipmentStack stored = cache.getStoredEquipments().stream()
                .filter(stack -> stack.getEquipment() != null
                        && equipment.getName().equals(stack.getEquipment().getName()))
                .findFirst()
                .orElseGet(() -> {
                    EquipmentStack created = new EquipmentStack(equipment);
                    created.setPlayer(this);
                    created.setQuantity(0);
                    created.setAvailable(0);
                    cache.getStoredEquipments().add(created);
                    return created;
                });
        stored.setQuantity(stored.getQuantity() + quantity);
        stored.setAvailable(stored.getAvailable() + quantity);
    }

    public List<WeaponCache> getUsableWeaponCaches() {
        return buildings.stream()
                .filter(WeaponCache.class::isInstance)
                .map(WeaponCache.class::cast)
                .filter(cache -> !cache.isDestroyed())
                .toList();
    }

    public void addEquipmentToStorage(Equipment equipment, int quantity) {
        if (equipment == null || quantity <= 0) return;
        for (WeaponCache cache : getUsableWeaponCaches()) {
            if (cache.hasCapacity(quantity)) {
                addEquipmentToCache(cache, equipment, quantity);
                return;
            }
        }
        addEquipmentToStack(equipment, quantity);
    }

    public void moveInventoryToWeaponCaches() {
        List<WeaponCache> caches = getUsableWeaponCaches();
        if (caches.isEmpty() || equipments.isEmpty()) {
            return;
        }
        for (EquipmentStack stack : new ArrayList<>(equipments)) {
            WeaponCache target = caches.stream()
                    .filter(cache -> cache.hasCapacity(stack.getQuantity()))
                    .findFirst()
                    .orElse(null);
            if (target == null) {
                continue;
            }
            EquipmentStack stored = target.getStoredEquipments().stream()
                    .filter(candidate -> candidate.getEquipment() != null
                            && stack.getEquipment().getName().equals(candidate.getEquipment().getName()))
                    .findFirst()
                    .orElseGet(() -> {
                        EquipmentStack created = new EquipmentStack(stack.getEquipment());
                        created.setPlayer(this);
                        created.setQuantity(0);
                        created.setAvailable(0);
                        target.getStoredEquipments().add(created);
                        return created;
                    });
            stored.setQuantity(stored.getQuantity() + stack.getQuantity());
            stored.setAvailable(stored.getAvailable() + stack.getAvailable());
            equipments.remove(stack);
        }
    }

    public Vehicle buyVehicle(VehicleType vehicleType) {
        if (vehicleType == null) return null;
        int cost = vehicleType.getCost();
        if (spendMoney(cost)) {
            stats.setTotalVehiclesValue(stats.getTotalVehiclesValue() + cost);
            calculateTotalEconomyPower();
            return new Vehicle(vehicleType, this.id);
        }
        return null;
    }

    public void loseVehicle(VehicleType vehicleType) {
        if (vehicleType == null) return;
        stats.setTotalVehiclesValue(
                Math.max(0, stats.getTotalVehiclesValue() - vehicleType.getCost()));
        calculateTotalEconomyPower();
    }

    public void addEquipmentToStack(Equipment equipment, int number) {
        if (equipment == null) return;

        EquipmentStack existingStack = findInventoryStack(equipment.getName());
        if (existingStack != null) {
            for (int i = 0; i < number; i++) {
                existingStack.increment();
            }
            return;
        }

        EquipmentStack newStack = new EquipmentStack(equipment);
        newStack.setPlayer(this); // côté inverse de la relation bidirectionnelle
        for (int i = 1; i < number; i++) {
            newStack.increment();
        }
        equipments.add(newStack);
    }

    public boolean isEquipmentUnavailable(Equipment equipment) {
        if (equipment == null) return true;
        return !isEquipmentAvailable(equipment.getName());
    }

    public boolean isEquipmentAvailable(String equipmentName) {
        return findAvailableEquipmentStack(equipmentName) != null;
    }

    public void decrementEquipmentAvailability(Equipment equipment) {
        if (equipment == null) return;
        decrementEquipmentAvailability(equipment.getName());
    }

    public void decrementEquipmentAvailability(String equipmentName) {
        EquipmentStack stack = findAvailableEquipmentStack(equipmentName);
        if (stack == null) {
            stack = findEquipmentStack(equipmentName);
        }
        if (stack != null) {
            stack.decrementAvailable();
            setTotalEquipmentValue();
            calculateTotalEconomyPower();
        }
    }

    public EquipmentStack findEquipmentStack(String equipmentName) {
        if (equipmentName == null) return null;
        for (EquipmentStack stack : getAllEquipmentStacks()) {
            Equipment stackEquip = stack.getEquipment();
            if (stackEquip != null && equipmentName.equals(stackEquip.getName())) {
                return stack;
            }
        }
        return null;
    }

    public EquipmentStack findAvailableEquipmentStack(String equipmentName) {
        if (equipmentName == null) return null;
        for (EquipmentStack stack : getAllEquipmentStacks()) {
            Equipment stackEquip = stack.getEquipment();
            if (stackEquip != null && equipmentName.equals(stackEquip.getName()) && stack.isAvailable()) {
                return stack;
            }
        }
        return null;
    }

    public int getAvailableEquipmentQuantity(String equipmentName) {
        if (equipmentName == null) return 0;
        int total = 0;
        for (EquipmentStack stack : getAllEquipmentStacks()) {
            Equipment stackEquip = stack.getEquipment();
            if (stackEquip != null && equipmentName.equals(stackEquip.getName())) {
                total += stack.getAvailable();
            }
        }
        return total;
    }

    public List<EquipmentStack> getAllEquipmentStacks() {
        List<EquipmentStack> all = new ArrayList<>(equipments);
        for (Building building : buildings) {
            if (building instanceof WeaponCache cache && !cache.isDestroyed()) {
                all.addAll(cache.getStoredEquipments());
            }
        }
        return all;
    }

    public void removeEquipmentStack(EquipmentStack stack) {
        if (stack == null) return;
        if (equipments.remove(stack)) {
            return;
        }
        for (Building building : buildings) {
            if (building instanceof WeaponCache cache && cache.getStoredEquipments().remove(stack)) {
                return;
            }
        }
    }

    private EquipmentStack findInventoryStack(String equipmentName) {
        if (equipmentName == null) return null;
        for (EquipmentStack stack : equipments) {
            Equipment stackEquip = stack.getEquipment();
            if (stackEquip != null && equipmentName.equals(stackEquip.getName())) {
                return stack;
            }
        }
        return null;
    }

    public void removeEquipmentFromStack(Equipment equipment) {
        if (equipment == null) return;
        EquipmentStack stack = findAvailableEquipmentStack(equipment.getName());
        if (stack == null) {
            stack = findEquipmentStack(equipment.getName());
        }
        if (stack == null) return;
        if (stack.getQuantity() > 1) {
            stack.decrement();
        } else {
            removeEquipmentStack(stack);
        }
    }

    public void setTotalEquipmentValue() {
        double equipmentValue = getAllEquipmentStacks().stream()
                .mapToDouble(stack -> stack.getEquipment().getCost() * stack.getQuantity())
                .sum();
        stats.setTotalEquipmentValue(equipmentValue);
    }

    public List<Equipment> getCompatibleEquipments(Unit unit) {
        if (unit == null) {
            return new ArrayList<>();
        }

        return getAllEquipmentStacks().stream()
                .filter(stack -> stack.getAvailable() > 0)
                .map(EquipmentStack::getEquipment)
                .filter(unit::canEquip)
                .toList();
    }

    public List<Equipment> getCompatibleEquipmentsByCategory(Unit unit, EquipmentCategory category) {
        if (unit == null || category == null) {
            return new ArrayList<>();
        }

        return getAllEquipmentStacks().stream()
                .filter(stack -> stack.getAvailable() > 0)
                .map(EquipmentStack::getEquipment)
                .filter(eq -> eq.getCategory() == category)
                .filter(unit::canEquip)
                .toList();
    }

    public boolean replaceEquipment(Unit unit, Equipment oldEquipment, Equipment newEquipment) {
        if (unit == null || newEquipment == null) {
            return false;
        }

        if (isEquipmentUnavailable(newEquipment)) {
            logger.warn("Équipement non disponible : {}", newEquipment.getName());
            return false;
        }

        if (oldEquipment != null) {
            boolean removed = unit.removeEquipment(oldEquipment);
            if (removed) {
                incrementEquipmentAvailability(oldEquipment);
                logger.info("Équipement retiré : {}", oldEquipment.getName());
            } else {
                logger.warn("Impossible de retirer l'équipement : {}", oldEquipment.getName());
                return false;
            }
        }

        boolean equipped = unit.addEquipment(newEquipment);
        if (equipped) {
            decrementEquipmentAvailability(newEquipment);
            setTotalEquipmentValue();
            logger.info("Nouvel équipement ajouté : {}", newEquipment.getName());
            return true;
        } else {
            // Retour arrière : remettre l'ancien si on l'avait retiré
            if (oldEquipment != null) {
                unit.addEquipment(oldEquipment);
                decrementEquipmentAvailability(oldEquipment);
            }
            logger.warn("Impossible d'équiper : {}", newEquipment.getName());
            return false;
        }
    }

    public boolean replaceEquipmentByCategory(Unit unit, Equipment newEquipment) {
        if (unit == null || newEquipment == null) {
            return false;
        }

        EquipmentCategory category = newEquipment.getCategory();

        long currentCount = unit.countEquipmentsByCategory(category);
        int maxAllowed = switch (category) {
            case FIREARM -> unit.getType().getMaxFirearms();
            case MELEE -> unit.getType().getMaxMeleeWeapons();
            case DEFENSIVE -> unit.getType().getMaxDefensiveEquipment();
        };

        Equipment oldEquipment = null;
        if (currentCount >= maxAllowed) {
            List<Equipment> equipmentsOfCategory = unit.getEquipmentsByCategory(category);
            if (!equipmentsOfCategory.isEmpty()) {
                oldEquipment = equipmentsOfCategory.getFirst();
            }
        }

        return replaceEquipment(unit, oldEquipment, newEquipment);
    }

    public void incrementEquipmentAvailability(Equipment equipment) {
        if (equipment == null) return;
        EquipmentStack stack = findStackWithEquippedCopy(equipment.getName());
        if (stack != null) {
            stack.incrementAvailable();
            setTotalEquipmentValue();
            calculateTotalEconomyPower();
        }
    }

    public EquipmentStack findStackWithEquippedCopy(String equipmentName) {
        if (equipmentName == null) return null;
        for (EquipmentStack stack : getAllEquipmentStacks()) {
            Equipment stackEquip = stack.getEquipment();
            if (stackEquip != null && equipmentName.equals(stackEquip.getName())
                    && stack.getAvailable() < stack.getQuantity()) {
                return stack;
            }
        }
        return findEquipmentStack(equipmentName);
    }

    public void incrementMoney(double amount) {
        if (amount > 0) {
            stats.setMoney(stats.getMoney() + amount);
            calculateTotalEconomyPower();
        }
    }

    public void decrementMoney(double amount) {
        if (amount > 0 && stats.getMoney() >= amount) {
            stats.setMoney(stats.getMoney() - amount);
            calculateTotalEconomyPower();
        }
    }

    /** Dotation initiale = argent importé à la création ; seul l'argent au-delà est transférable. */
    public void initializeStartingMoney() {
        stats.setStartingMoneyTotal(stats.getMoney());
        stats.setStartingMoneyRemaining(stats.getMoney());
    }

    public double getTransferableMoney() {
        return Math.max(0, stats.getMoney() - Math.max(0, stats.getStartingMoneyRemaining()));
    }

    /** Débit normal : la dotation de départ se vide avant les revenus. */
    public boolean spendMoney(double amount) {
        if (amount <= 0 || stats.getMoney() < amount) {
            return false;
        }
        stats.setMoney(stats.getMoney() - amount);
        double fromStarting = Math.min(amount, Math.max(0, stats.getStartingMoneyRemaining()));
        stats.setStartingMoneyRemaining(stats.getStartingMoneyRemaining() - fromStarting);
        calculateTotalEconomyPower();
        return true;
    }

    /** Part de dotation qu'un débit de ce montant va consommer (spendMoney vide la dotation en premier). */
    public double startingShareOf(double amount) {
        return Math.min(amount, Math.max(0, stats.getStartingMoneyRemaining()));
    }

    /** Remboursement d'annulation : restaure la dotation réellement consommée par l'achat annulé. */
    public void refundMoney(double amount, double startingMoneySpent) {
        if (amount <= 0) {
            return;
        }
        stats.setMoney(stats.getMoney() + amount);
        double restore = Math.min(startingMoneySpent,
                stats.getStartingMoneyTotal() - stats.getStartingMoneyRemaining());
        if (restore > 0) {
            stats.setStartingMoneyRemaining(stats.getStartingMoneyRemaining() + restore);
        }
        calculateTotalEconomyPower();
    }


    public void addResource(String resourceName, int quantity) {
        if (resourceName == null || quantity <= 0) return;

        PlayerResource existingResource = findResourceByName(resourceName);
        if (existingResource != null) {
            existingResource.addQuantity(quantity);
        } else {
            PlayerResource newResource = new PlayerResource(resourceName, quantity);
            newResource.setPlayer(this);
            resources.add(newResource);
        }
    }

    public boolean removeResource(String resourceName, int quantity) {
        if (resourceName == null || quantity <= 0) return false;

        PlayerResource resource = findResourceByName(resourceName);
        if (resource != null) {
            boolean removed = resource.removeQuantity(quantity);
            if (resource.getQuantity() == 0) {
                resources.remove(resource);
            }
            return removed;
        }
        return false;
    }

    public void removePlayerResourceEntity(PlayerResource resource) {
        resources.remove(resource);
    }

    public boolean hasResource(String resourceName, int quantity) {
        PlayerResource resource = findResourceByName(resourceName);
        return resource != null && resource.hasQuantity(quantity);
    }

    public int getResourceQuantity(String resourceName) {
        PlayerResource resource = findResourceByName(resourceName);
        return resource != null ? resource.getQuantity() : 0;
    }

    private PlayerResource findResourceByName(String resourceName) {
        if (resourceName == null) return null;
        return resources.stream()
                .filter(resource -> resourceName.equals(resource.getResourceName()))
                .findFirst()
                .orElse(null);
    }

    public void calculateTotalEconomyPower() {
        double economyPower = stats.getTotalIncome()
                + stats.getTotalEquipmentValue()
                + stats.getMoney()
                + stats.getTotalVehiclesValue();
        stats.setTotalEconomyPower(economyPower);
    }

}
