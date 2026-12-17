package com.mg.nmlonline.mapper;

import com.mg.nmlonline.api.dto.*;
import com.mg.nmlonline.domain.model.board.Board;
import com.mg.nmlonline.domain.model.equipment.EquipmentStack;
import com.mg.nmlonline.domain.model.player.Player;
import com.mg.nmlonline.domain.model.player.PlayerStats;
import com.mg.nmlonline.domain.model.resource.PlayerResource;
import com.mg.nmlonline.domain.model.sector.Sector;
import com.mg.nmlonline.domain.service.ResourceService;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class PlayerMapper {

    private final EquipmentMapper equipmentMapper;
    private final ResourceService resourceService;
    private final GameCharacterMapper gameCharacterMapper;
    private final BuildingMapper buildingMapper;
    private final SectorMapper sectorMapper;

    public PlayerMapper(EquipmentMapper equipmentMapper, ResourceService resourceService,
                        GameCharacterMapper gameCharacterMapper, BuildingMapper buildingMapper,
                        SectorMapper sectorMapper) {
        this.equipmentMapper = equipmentMapper;
        this.resourceService = resourceService;
        this.gameCharacterMapper = gameCharacterMapper;
        this.buildingMapper = buildingMapper;
        this.sectorMapper = sectorMapper;
    }

    public PlayerDto toDto(Player player) {
        if (player == null) return null;

        PlayerDto dto = new PlayerDto();
        dto.setId(player.getId());
        dto.setName(player.getName());
        dto.setRace(player.getRace() != null ? player.getRace().name() : null);
        dto.setKind(player.getKind().name());
        dto.setEliminated(player.isEliminated());
        dto.setEliminationCause(player.getEliminationCause() != null
                ? player.getEliminationCause().name() : null);
        dto.setEliminatedTurn(player.getEliminatedTurn());
        dto.setEliminatedByPlayerId(player.getEliminatedByPlayerId());
        dto.setPreparationReady(player.isPreparationReady());

        if (player.getStats() != null) {
            PlayerStatsDto statsDto = getPlayerStatsDto(player);
            dto.setStats(statsDto);
        }

        if (player.getEquipments() != null) {
            List<EquipmentStackDto> equipmentDtos = player.getEquipments().stream()
                    .map(this::equipmentStackToDto)
                    .toList();
            dto.setEquipments(equipmentDtos);
        }

        if (player.getResources() != null) {
            List<PlayerResourceDto> resourceDtos = player.getResources().stream()
                    .map(this::playerResourceToDto)
                    .toList();
            dto.setResources(resourceDtos);
        }

        if (player.getCharacter() != null) {
            dto.setCharacter(gameCharacterMapper.toDto(player.getCharacter()));
        }

        if (player.getBuildings() != null) {
            List<BuildingDto> buildingDtos = player.getBuildings().stream()
                    .map(building -> buildingMapper.toDto(building, player.getStats().getMoney()))
                    .toList();
            dto.setBuildings(buildingDtos);
        }

        return dto;
    }

    /** Enrichit avec les secteurs possédés ; une seule board active en jeu. */
    public PlayerDto toDtoWithSectors(Player player, Board board) {
        if (player == null) {
            return null;
        }

        PlayerDto dto = toDto(player);

        List<SectorDto> playerSectors = new ArrayList<>();
        if (board != null && player.getId() != null) {
            for (Sector sector : board.getAllSectors()) {
                if (player.getId().equals(sector.getOwnerId())) {
                    playerSectors.add(sectorMapper.toDto(sector, player.getRace()));
                }
            }
        }
        dto.setSectors(playerSectors);
        dto.setSectorCount(playerSectors.size());

        return dto;
    }

    /** Vue publique d'un autre joueur : identité + nombre de secteurs, sans état privé (argent, inventaire, armées). */
    public PlayerDto toSummaryDto(Player player, Board board) {
        if (player == null) {
            return null;
        }

        PlayerDto dto = new PlayerDto();
        dto.setId(player.getId());
        dto.setName(player.getName());
        dto.setRace(player.getRace() != null ? player.getRace().name() : null);
        dto.setKind(player.getKind().name());
        dto.setEliminated(player.isEliminated());
        dto.setEliminationCause(player.getEliminationCause() != null
                ? player.getEliminationCause().name() : null);
        dto.setEliminatedTurn(player.getEliminatedTurn());
        dto.setEliminatedByPlayerId(player.getEliminatedByPlayerId());

        int sectorCount = 0;
        if (board != null && player.getId() != null) {
            for (Sector sector : board.getAllSectors()) {
                if (player.getId().equals(sector.getOwnerId())) {
                    sectorCount++;
                }
            }
        }
        dto.setSectorCount(sectorCount);

        return dto;
    }

    private static PlayerStatsDto getPlayerStatsDto(Player player) {
        PlayerStatsDto statsDto = new PlayerStatsDto();
        PlayerStats stats = player.getStats();
        statsDto.setMoney(stats.getMoney());
        statsDto.setStartingMoneyTotal(stats.getStartingMoneyTotal());
        statsDto.setStartingMoneyRemaining(stats.getStartingMoneyRemaining());
        statsDto.setTotalIncome(stats.getTotalIncome());
        statsDto.setTotalVehiclesValue(stats.getTotalVehiclesValue());
        statsDto.setTotalEquipmentValue(stats.getTotalEquipmentValue());
        statsDto.setTotalOffensivePower(stats.getTotalOffensivePower());
        statsDto.setTotalDefensivePower(stats.getTotalDefensivePower());
        statsDto.setGlobalPower(stats.getGlobalPower());
        statsDto.setTotalEconomyPower(stats.getTotalEconomyPower());
        statsDto.setTotalAtk(stats.getTotalAtk());
        statsDto.setTotalPdf(stats.getTotalPdf());
        statsDto.setTotalPdc(stats.getTotalPdc());
        statsDto.setTotalDef(stats.getTotalDef());
        statsDto.setTotalArmor(stats.getTotalArmor());
        return statsDto;
    }

    private EquipmentStackDto equipmentStackToDto(EquipmentStack stack) {
        if (stack == null || stack.getEquipment() == null) return null;

        EquipmentStackDto dto = new EquipmentStackDto();
        dto.setEquipment(equipmentMapper.toDto(stack.getEquipment()));
        dto.setQuantity(stack.getQuantity());
        dto.setAvailable(stack.getAvailable());
        return dto;
    }

    private PlayerResourceDto playerResourceToDto(PlayerResource resource) {
        if (resource == null) return null;

        PlayerResourceDto dto = new PlayerResourceDto();
        dto.setId(resource.getId());
        dto.setName(resource.getResourceName());
        dto.setQuantity(resource.getQuantity());

        try {
            double baseValue = resourceService.getBaseValue(resource.getResourceName());
            dto.setBaseValue(baseValue);
        } catch (IllegalArgumentException e) {
            dto.setBaseValue(null);
        }

        return dto;
    }
}
