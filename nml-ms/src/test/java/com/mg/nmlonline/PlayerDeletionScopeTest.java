package com.mg.nmlonline;

import com.mg.nmlonline.domain.model.board.Board;
import com.mg.nmlonline.domain.model.player.Player;
import com.mg.nmlonline.domain.model.sector.Sector;
import com.mg.nmlonline.domain.model.unit.Unit;
import com.mg.nmlonline.domain.model.unit.UnitClass;
import com.mg.nmlonline.domain.service.AdminService;
import com.mg.nmlonline.infrastructure.repository.BoardRepository;
import com.mg.nmlonline.infrastructure.repository.PlayerRepository;
import com.mg.nmlonline.infrastructure.repository.SectorRepository;
import com.mg.nmlonline.infrastructure.repository.UnitRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EmbeddedPostgresTest
@Transactional
class PlayerDeletionScopeTest {

    @Autowired
    private AdminService adminService;
    @Autowired
    private BoardRepository boardRepository;
    @Autowired
    private PlayerRepository playerRepository;
    @Autowired
    private SectorRepository sectorRepository;
    @Autowired
    private UnitRepository unitRepository;
    @Autowired
    private EntityManager entityManager;

    @Test
    @DisplayName("Supprimer un joueur ne détruit pas les unités tierces de ses secteurs")
    void deletingPlayerKeepsForeignUnits() {
        Long boardId = DemoFixtures.mainBoardId(boardRepository);
        Board board = boardRepository.findById(boardId).orElseThrow();
        Sector sector = board.getAllSectors().iterator().next();

        Player victim = new Player("audit_victim_player");
        victim.setBoardId(boardId);
        victim = playerRepository.save(victim);
        Player other = new Player("audit_other_player");
        other.setBoardId(boardId);
        other = playerRepository.save(other);

        sector.setOwnerAndColor(victim.getId(), "#123456");
        boardRepository.save(board);

        Unit foreignUnit = new Unit(0.0, UnitClass.TIREUR);
        foreignUnit.setPlayerId(other.getId());
        foreignUnit.setSector(sector);
        foreignUnit = unitRepository.saveAndFlush(foreignUnit);
        Long unitId = foreignUnit.getId();

        adminService.deletePlayer(victim.getId());
        entityManager.flush();
        entityManager.clear();

        assertTrue(unitRepository.findById(unitId).isPresent(),
                "L'unité d'un autre joueur doit survivre à la suppression");
        Sector reloaded = sectorRepository
                .findById(new Sector.SectorId(boardId, sector.getNumber()))
                .orElseThrow();
        assertNull(reloaded.getOwnerId());
    }
}
