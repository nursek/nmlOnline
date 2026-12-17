package com.mg.nmlonline;

import com.mg.nmlonline.api.dto.AdminTemplatePlayerRequestDto;
import com.mg.nmlonline.api.dto.AdminPreparationStatusDto;
import com.mg.nmlonline.api.dto.BoardDto;
import com.mg.nmlonline.config.TestDataInitializer;
import com.mg.nmlonline.domain.model.board.Board;
import com.mg.nmlonline.domain.model.sector.Sector;
import com.mg.nmlonline.domain.service.AdminService;
import com.mg.nmlonline.domain.service.AutoTurnService;
import com.mg.nmlonline.domain.service.BoardService;
import com.mg.nmlonline.domain.service.ComputerPlayerService;
import com.mg.nmlonline.domain.service.GameSetupService;
import com.mg.nmlonline.domain.service.JwtService;
import com.mg.nmlonline.domain.service.TurnReadyService;
import com.mg.nmlonline.domain.model.movement.MovementOrder;
import com.mg.nmlonline.domain.model.movement.MovementStatus;
import com.mg.nmlonline.infrastructure.repository.BoardRepository;
import com.mg.nmlonline.infrastructure.repository.MovementOrderRepository;
import com.mg.nmlonline.infrastructure.repository.PlayerRepository;
import com.mg.nmlonline.infrastructure.repository.UnitRepository;
import com.mg.nmlonline.infrastructure.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@EmbeddedPostgresTest
@AutoConfigureMockMvc
@DisplayName("Joueurs ordinateurs et résolution automatique")
class ComputerPlayersAutoTurnTest extends DemoDatabaseReset {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private BoardService boardService;
    @Autowired
    private GameSetupService gameSetupService;
    @Autowired
    private AdminService adminService;
    @Autowired
    private PlayerRepository playerRepository;
    @Autowired
    private UnitRepository unitRepository;
    @Autowired
    private BoardRepository boardRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private TurnReadyService turnReadyService;
    @Autowired
    private AutoTurnService autoTurnService;
    @Autowired
    private ComputerPlayerService computerPlayerService;
    @Autowired
    private MovementOrderRepository movementOrderRepository;

    private Board createBoard() {
        String name = "Auto " + UUID.randomUUID();
        Board board = new Board();
        board.setName(name);
        for (int number = 1; number <= 6; number++) {
            board.addSector(new Sector(number, "Secteur " + number));
        }
        for (int number = 1; number < 6; number++) {
            board.getSector(number).addNeighbor(number + 1);
            board.getSector(number + 1).addNeighbor(number);
        }
        return boardService.saveBoard(board, name);
    }

    private Board createDuelBoard() {
        String name = "Duel " + UUID.randomUUID();
        Board board = new Board();
        board.setName(name);
        board.addSector(new Sector(3, "Secteur 3"));
        board.addSector(new Sector(4, "Secteur 4"));
        board.getSector(3).addNeighbor(4);
        board.getSector(4).addNeighbor(3);
        return boardService.saveBoard(board, name);
    }

    private Long createTemplatePlayer(Long boardId, String name, List<Integer> sectors, String kind) {
        return gameSetupService.createTemplatePlayer(boardId,
                new AdminTemplatePlayerRequestDto(name, "ORKS", sectors, null, kind)).getId();
    }

    private String humanToken() {
        return "Bearer " + DemoFixtures.tokenFor(
                userRepository.findByUsername(TestDataInitializer.USER_1), jwtService);
    }

    @Test
    @DisplayName("Le joueur ordinateur démarre sans compte, joue et la fin de tour déclenche la résolution")
    void computerPlaysAndEndTurnResolvesAutomatically() throws Exception {
        Board board = createBoard();
        Long boardId = board.getId();
        Long humanId = createTemplatePlayer(boardId, "Humain", List.of(1), null);
        Long computerId = createTemplatePlayer(boardId, "Ordinateur", List.of(4), "COMPUTER");
        adminService.linkAccount(humanId, TestDataInitializer.USER_1);
        assertThrows(IllegalStateException.class,
                () -> adminService.linkAccount(computerId, TestDataInitializer.USER_2));
        gameSetupService.setAutoResolve(boardId, true);

        gameSetupService.startGame(boardId);

        Board started = boardRepository.findById(boardId).orElseThrow();
        assertEquals(1, started.getCurrentTurn());
        AdminPreparationStatusDto prep = gameSetupService.preparationStatus(boardId).stream()
                .filter(status -> status.playerId().equals(computerId))
                .findFirst().orElseThrow();
        assertEquals("COMPUTER", prep.kind());
        assertEquals(1, prep.sectorCount());
        assertEquals(3, prep.buildingsPlaced());
        assertTrue(prep.characterPlaced());
        assertEquals(0, prep.unitsUnclassified());
        assertEquals(100, unitRepository.findByPlayerIdAndSectorIsNotNull(computerId).size());

        Long humanUserId = userRepository.findByUsername(TestDataInitializer.USER_1).getId();
        assertTrue(turnReadyService.endTurn(humanUserId, boardId).turnEnded());
        mockMvc.perform(post("/api/players/equipment/buy")
                        .header("Authorization", humanToken())
                        .header("X-Board-Id", boardId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"name\":\"Pistolet 9mm\",\"quantity\":1}]"))
                .andExpect(status().isConflict());
        assertEquals(1, boardRepository.findById(boardId).orElseThrow().getCurrentTurn());

        assertTrue(autoTurnService.resolveIfReady(boardId));

        Board afterFirstTurn = boardRepository.findById(boardId).orElseThrow();
        assertEquals(2, afterFirstTurn.getCurrentTurn());
        assertTrue(ownedSectors(boardId, computerId) > 1,
                "L'ordinateur doit avoir étendu son territoire vers un secteur neutre");
        assertTrue(playerRepository.findById(computerId).orElseThrow()
                        .getStats().getMoney() < 20_000,
                "L'ordinateur doit avoir acheté de l'équipement");

        mockMvc.perform(post("/api/turn/end")
                        .header("Authorization", humanToken())
                        .header("X-Board-Id", boardId.toString())
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autoResolve").value(true))
                .andExpect(jsonPath("$.turnEnded").value(false))
                .andExpect(jsonPath("$.currentTurn").value(3));

        assertEquals(120, unitRepository.findByPlayerId(computerId).size(),
                "L'ordinateur doit recruter des LARBIN au tour 2");
    }

    private long ownedSectors(Long boardId, Long playerId) {
        BoardDto board = boardService.getAllBoardsDto(boardId, null, true).getFirst();
        return board.getSectors().values().stream()
                .filter(sector -> playerId.equals(sector.getOwnerId()))
                .count();
    }

    @Test
    @DisplayName("L'ordinateur attaque un secteur ennemi adjacent avec ses unités disponibles")
    void computerAttacksAdjacentEnemy() {
        Board board = createDuelBoard();
        Long boardId = board.getId();
        Long humanId = createTemplatePlayer(boardId, "Humain", List.of(3), null);
        Long computerId = createTemplatePlayer(boardId, "Ordinateur", List.of(4), "COMPUTER");
        adminService.linkAccount(humanId, TestDataInitializer.USER_1);
        gameSetupService.startGame(boardId);

        computerPlayerService.playTurn(boardId);

        List<MovementOrder> orders = movementOrderRepository.findByPlayerIdAndTurnAndStatus(
                computerId, 1, MovementStatus.PENDING);
        assertFalse(orders.isEmpty(), "L'ordinateur doit attaquer le secteur ennemi adjacent");
        assertTrue(orders.stream().anyMatch(order -> order.getToSectorNumber() == 3));
    }

    @Test
    @DisplayName("La résolution automatique résout un combat entre un ordinateur et un humain")
    void autoTurnResolvesBattleAgainstHuman() {
        Board board = createDuelBoard();
        Long boardId = board.getId();
        Long humanId = createTemplatePlayer(boardId, "Humain", List.of(3), null);
        createTemplatePlayer(boardId, "Ordinateur", List.of(4), "COMPUTER");
        adminService.linkAccount(humanId, TestDataInitializer.USER_1);
        gameSetupService.setAutoResolve(boardId, true);
        gameSetupService.startGame(boardId);
        Long humanUserId = userRepository.findByUsername(TestDataInitializer.USER_1).getId();

        assertTrue(turnReadyService.endTurn(humanUserId, boardId).turnEnded());
        assertTrue(autoTurnService.resolveIfReady(boardId));

        assertEquals(2, boardRepository.findById(boardId).orElseThrow().getCurrentTurn(),
                "Le combat contre l'humain doit être résolu par la boucle automatique");
    }
}
