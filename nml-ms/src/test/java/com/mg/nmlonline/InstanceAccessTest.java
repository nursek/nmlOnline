package com.mg.nmlonline;

import com.mg.nmlonline.domain.model.board.Board;
import com.mg.nmlonline.domain.model.board.BoardAdmin;
import com.mg.nmlonline.domain.model.player.Player;
import com.mg.nmlonline.domain.model.sector.Sector;
import com.mg.nmlonline.config.TestDataInitializer;
import com.mg.nmlonline.domain.model.user.User;
import com.mg.nmlonline.domain.service.JwtService;
import com.mg.nmlonline.infrastructure.repository.BoardAdminRepository;
import com.mg.nmlonline.infrastructure.repository.BoardRepository;
import com.mg.nmlonline.infrastructure.repository.PlayerRepository;
import com.mg.nmlonline.infrastructure.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@EmbeddedPostgresTest
@AutoConfigureMockMvc
@DisplayName("Multi-parties — isolation des données et rôle MJ par partie")
class InstanceAccessTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private BoardRepository boardRepository;
    @Autowired
    private PlayerRepository playerRepository;
    @Autowired
    private BoardAdminRepository boardAdminRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private JwtService jwtService;

    private Board secondBoard;
    private User gameMaster;

    @AfterEach
    void cleanup() {
        if (secondBoard != null && secondBoard.getId() != null && boardRepository.existsById(secondBoard.getId())) {
            boardRepository.deleteById(secondBoard.getId());
        }
        if (gameMaster != null && gameMaster.getId() != null) {
            userRepository.deleteById(gameMaster.getId());
        }
    }

    @Test
    @DisplayName("un compte est joueur sur une partie et MJ sur une autre, sans fuite")
    void playerOnTwoInstancesIsAdminOnOne() throws Exception {
        Long firstBoardId = DemoFixtures.mainBoardId(boardRepository);
        secondBoard = createBoard("Partie isolée");
        Long secondBoardId = secondBoard.getId();

        gameMaster = createUser("mj_isole");
        Long userId = gameMaster.getId();
        Player onFirst = createPlayer("JoueurPartie1", userId, firstBoardId);
        boardAdminRepository.save(new BoardAdmin(secondBoardId, userId));
        String token = DemoFixtures.tokenFor(gameMaster, jwtService);

        mockMvc.perform(get("/api/instances").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == %d)].role".formatted(secondBoardId)).value("MJ"))
                .andExpect(jsonPath("$[?(@.id == %d)].role".formatted(firstBoardId)).value("PLAYER"));

        mockMvc.perform(get("/api/players/me")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Board-Id", String.valueOf(firstBoardId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(onFirst.getName()));

        mockMvc.perform(get("/api/admin/players")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Board-Id", String.valueOf(secondBoardId)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/players")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Board-Id", String.valueOf(firstBoardId)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("un admin plateforme délègue un MJ à une seule partie")
    void platformAdminDelegatesGameMaster() throws Exception {
        Long boardId = DemoFixtures.mainBoardId(boardRepository);
        gameMaster = createUser("mj_delegue");
        String adminToken = DemoFixtures.tokenFor(
                userRepository.findByUsername(TestDataInitializer.ADMIN), jwtService);

        mockMvc.perform(put("/api/admin/instances/{boardId}/admins/{userId}", boardId, gameMaster.getId())
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Board-Id", String.valueOf(boardId)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/admin/players")
                        .header("Authorization", "Bearer " + DemoFixtures.tokenFor(gameMaster, jwtService))
                        .header("X-Board-Id", String.valueOf(boardId)))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/admin/instances/{boardId}/admins/{userId}", boardId, gameMaster.getId())
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Board-Id", String.valueOf(boardId)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/admin/players")
                        .header("Authorization", "Bearer " + DemoFixtures.tokenFor(gameMaster, jwtService))
                        .header("X-Board-Id", String.valueOf(boardId)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("une partie ne soigne ni ne liste les joueurs de l autre")
    void boardsDoNotLeakPlayers() throws Exception {
        Long firstBoardId = DemoFixtures.mainBoardId(boardRepository);
        secondBoard = createBoard("Partie étanche");
        User reader = userRepository.findByUsername(TestDataInitializer.USER_1);
        Player onlyOnSecond = createPlayer("JoueurEtanche", reader.getId(), secondBoard.getId());
        String token = DemoFixtures.tokenFor(reader, jwtService);

        mockMvc.perform(get("/api/players")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Board-Id", String.valueOf(secondBoard.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.name == 'JoueurEtanche')]").exists());

        mockMvc.perform(get("/api/players")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Board-Id", String.valueOf(firstBoardId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.name == 'JoueurEtanche')]").doesNotExist());

        playerRepository.deleteById(onlyOnSecond.getId());
    }

    @Test
    @DisplayName("sans en-tête : 400 avec plusieurs parties, 400 si invalide, 403 si inconnue ou hors portée")
    void headerValidationFailsClosed() throws Exception {
        Long firstBoardId = DemoFixtures.mainBoardId(boardRepository);
        secondBoard = createBoard("Partie en-tête");
        String token = DemoFixtures.tokenFor(
                userRepository.findByUsername(TestDataInitializer.USER_1), jwtService);

        mockMvc.perform(get("/api/turn/current").header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/boards/" + secondBoard.getId())
                        .header("Authorization", "Bearer " + token)
                        .header("X-Board-Id", String.valueOf(firstBoardId)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/boards/" + firstBoardId)
                        .header("Authorization", "Bearer " + token)
                        .header("X-Board-Id", String.valueOf(firstBoardId)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/turn/current")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Board-Id", "abc"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/turn/current")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Board-Id", "999999"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("un MJ ne peut pas éditer un joueur d une autre partie")
    void gameMasterCannotEditPlayerFromAnotherBoard() throws Exception {
        Long firstBoardId = DemoFixtures.mainBoardId(boardRepository);
        secondBoard = createBoard("Partie MJ");
        gameMaster = createUser("mj_scope");
        Player outsider = createPlayer("JoueurAutrePartie", null, firstBoardId);
        boardAdminRepository.save(new BoardAdmin(secondBoard.getId(), gameMaster.getId()));
        String token = DemoFixtures.tokenFor(gameMaster, jwtService);

        mockMvc.perform(put("/api/admin/players/{id}/money", outsider.getId())
                        .header("Authorization", "Bearer " + token)
                        .header("X-Board-Id", String.valueOf(secondBoard.getId()))
                        .contentType("application/json")
                        .content("{\"amount\":999999}"))
                .andExpect(status().isForbidden());

        // URI.create : un gabarit String serait ré-encodé (%25) puis refusé par le pare-feu, sans jamais atteindre le filtre.
        mockMvc.perform(put(java.net.URI.create("/api/admin/%70layers/" + outsider.getId() + "/money"))
                        .header("Authorization", "Bearer " + token)
                        .header("X-Board-Id", String.valueOf(secondBoard.getId()))
                        .contentType("application/json")
                        .content("{\"amount\":999999}"))
                .andExpect(status().isForbidden());

        playerRepository.deleteById(outsider.getId());
    }

    @Test
    @DisplayName("un compte sans participation ne lit pas une partie en la nommant dans l en-tête")
    void accountOutsideBoardCannotReadIt() throws Exception {
        Long firstBoardId = DemoFixtures.mainBoardId(boardRepository);
        gameMaster = createUser("intrus_lecture");
        String token = DemoFixtures.tokenFor(gameMaster, jwtService);

        mockMvc.perform(get("/api/boards")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Board-Id", String.valueOf(firstBoardId)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("un MJ ne contourne pas la portée avec un id de joueur non canonique")
    void gameMasterCannotBypassPlayerScopeWithNonCanonicalId() throws Exception {
        Long firstBoardId = DemoFixtures.mainBoardId(boardRepository);
        secondBoard = createBoard("Partie MJ non canonique");
        gameMaster = createUser("mj_scope_non_canonique");
        Player outsider = createPlayer("JoueurAutrePartieNonCanonique", null, firstBoardId);
        boardAdminRepository.save(new BoardAdmin(secondBoard.getId(), gameMaster.getId()));
        String token = DemoFixtures.tokenFor(gameMaster, jwtService);

        mockMvc.perform(put("/api/admin/players/+{id}/money", outsider.getId())
                        .header("Authorization", "Bearer " + token)
                        .header("X-Board-Id", String.valueOf(secondBoard.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":999999}"))
                .andExpect(status().isForbidden());

        playerRepository.deleteById(outsider.getId());
    }

    @Test
    @DisplayName("un MJ ne peut pas s.octroyer des droits plateforme")
    void gameMasterCannotUsePlatformEndpoints() throws Exception {
        secondBoard = createBoard("Partie escalade");
        gameMaster = createUser("mj_escalade");
        boardAdminRepository.save(new BoardAdmin(secondBoard.getId(), gameMaster.getId()));
        String token = DemoFixtures.tokenFor(gameMaster, jwtService);

        mockMvc.perform(put("/api/admin/instances/{boardId}/admins/{userId}",
                        secondBoard.getId(), gameMaster.getId())
                        .header("Authorization", "Bearer " + token)
                        .header("X-Board-Id", String.valueOf(secondBoard.getId())))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("supprimer une partie supprime ses participations, jamais les comptes")
    void deletingBoardRemovesOnlyItsParticipations() throws Exception {
        secondBoard = createBoard("Partie à supprimer");
        User account = userRepository.findByUsername(TestDataInitializer.USER_1);
        Player doomed = createPlayer("JoueurSupprime", account.getId(), secondBoard.getId());
        String adminToken = DemoFixtures.tokenFor(
                userRepository.findByUsername(TestDataInitializer.ADMIN), jwtService);

        mockMvc.perform(delete("/api/boards/{id}", secondBoard.getId())
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Board-Id", String.valueOf(secondBoard.getId())))
                .andExpect(status().isNoContent());

        assertFalse(boardRepository.existsById(secondBoard.getId()));
        assertFalse(playerRepository.existsById(doomed.getId()));
        assertNotNull(userRepository.findByUsername(TestDataInitializer.USER_1),
                "Le compte global survit à la suppression de la partie");
        secondBoard = null;
    }

    @Test
    @DisplayName("la liste des parties ne contient que celles du compte connecté")
    void instanceListIsScopedToTheAccount() throws Exception {
        Long firstBoardId = DemoFixtures.mainBoardId(boardRepository);
        secondBoard = createBoard("Partie non jouée");
        gameMaster = createUser("solo_player");
        Player solo = createPlayer("Solo", gameMaster.getId(), firstBoardId);
        String token = DemoFixtures.tokenFor(gameMaster, jwtService);

        mockMvc.perform(get("/api/instances").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(firstBoardId))
                .andExpect(jsonPath("$[0].participant").value(true));

        User delegated = createUser("mj_sans_joueur");
        boardAdminRepository.save(new BoardAdmin(secondBoard.getId(), delegated.getId()));
        mockMvc.perform(get("/api/instances")
                        .header("Authorization", "Bearer " + DemoFixtures.tokenFor(delegated, jwtService)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].participant").value(true))
                .andExpect(jsonPath("$[0].role").value("MJ"));

        String adminToken = DemoFixtures.tokenFor(
                userRepository.findByUsername(TestDataInitializer.ADMIN), jwtService);
        int boardCount = (int) boardRepository.count();
        mockMvc.perform(get("/api/instances").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(boardCount))
                .andExpect(jsonPath("$[?(@.id == " + secondBoard.getId() + ")].participant")
                        .value(hasItem(false)))
                .andExpect(jsonPath("$[?(@.id == " + secondBoard.getId() + ")].role")
                        .value(hasItem("ADMIN")));

        playerRepository.deleteById(solo.getId());
        userRepository.deleteById(delegated.getId());
    }

    @Test
    @DisplayName("un MJ ne peut pas provisionner de compte via l'import")
    void gameMasterCannotResetPrivilegedPasswordThroughImport() throws Exception {
        secondBoard = createBoard("Partie import");
        gameMaster = createUser("mj_import");
        boardAdminRepository.save(new BoardAdmin(secondBoard.getId(), gameMaster.getId()));

        User reserved = new User();
        reserved.setUsername("compte_reserve_import");
        reserved.setPassword("hash-avant");
        reserved.setRole("ADMIN");
        User savedReserved = userRepository.save(reserved);
        String token = DemoFixtures.tokenFor(gameMaster, jwtService);

        try {
            mockMvc.perform(multipart("/api/admin/players/import")
                            .file(new MockMultipartFile("file", "joueur.json",
                                    MediaType.APPLICATION_JSON_VALUE,
                                    "{\"name\":\"compte_reserve_import\"}".getBytes()))
                            .param("password", "pwned")
                            .header("Authorization", "Bearer " + token)
                            .header("X-Board-Id", String.valueOf(secondBoard.getId())))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.detail").value(
                            "La création de compte est réservée à l'administrateur plateforme"));

            assertEquals("hash-avant",
                    userRepository.findByUsername("compte_reserve_import").getPassword());
        } finally {
            userRepository.deleteById(savedReserved.getId());
        }
    }

    @Test
    @DisplayName("l'import avec mot de passe est refusé après le démarrage de la partie")
    void platformAdminCannotImportAccountAfterStart() throws Exception {
        Long boardId = DemoFixtures.mainBoardId(boardRepository);
        String adminToken = DemoFixtures.tokenFor(
                userRepository.findByUsername(TestDataInitializer.ADMIN), jwtService);

        mockMvc.perform(multipart("/api/admin/players/import")
                        .file(new MockMultipartFile("file", "joueur.json",
                                MediaType.APPLICATION_JSON_VALUE,
                                "{\"name\":\"audit_active_import\"}".getBytes()))
                        .param("password", "whatever123")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Board-Id", String.valueOf(boardId)))
                .andExpect(status().isConflict());

        assertNull(userRepository.findByUsername("audit_active_import"));
    }

    private Board createBoard(String name) {
        Board board = new Board();
        board.setName(name);
        Sector sector = new Sector();
        sector.setBoard(board);
        sector.setNumber(1);
        sector.setName("Secteur 1");
        board.getSectorsList().add(sector);
        return boardRepository.save(board);
    }

    private User createUser(String username) {
        User user = new User();
        user.setUsername(username);
        user.setPassword("{noop}irrelevant");
        user.setRole("USER");
        return userRepository.save(user);
    }

    private Player createPlayer(String name, Long userId, Long boardId) {
        Player player = new Player(name);
        player.setUserId(userId);
        player.setBoardId(boardId);
        return playerRepository.save(player);
    }
}
