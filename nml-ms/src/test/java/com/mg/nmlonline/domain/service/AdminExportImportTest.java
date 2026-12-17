package com.mg.nmlonline.domain.service;

import com.mg.nmlonline.EmbeddedPostgresTest;
import com.mg.nmlonline.domain.model.player.Player;
import com.mg.nmlonline.domain.model.board.Board;
import com.mg.nmlonline.DemoFixtures;
import com.mg.nmlonline.infrastructure.repository.BoardRepository;
import com.mg.nmlonline.infrastructure.repository.PlayerRepository;
import com.mg.nmlonline.domain.service.PlayerImportService.PlayerDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Non-régression : les sections character et buildings (historiquement absentes) doivent être relisibles par l'import. */
@EmbeddedPostgresTest
@DisplayName("AdminService — Export character & buildings")
class AdminExportImportTest {

    @Autowired
    private AdminService adminService;

    @Autowired
    private AdminPlayerEditService adminPlayerEditService;

    @Autowired
    private PlayerRepository playerRepository;

    @Autowired
    private BoardRepository boardRepository;

    private Long boardId() {
        return DemoFixtures.mainBoardId(boardRepository);
    }

    @Autowired
    private PlayerImportService playerImportService;

    @Autowired
    private BoardImportService boardImportService;

    @Autowired
    private JsonMapper objectMapper;

    @Test
    @DisplayName("Import board strict : un champ inconnu est refusé")
    void boardImportRejectsUnknownField() {
        assertThrows(JacksonException.class,
                () -> boardImportService.importBoardFromJson("{\"name\":\"Carte\",\"champInconnu\":1}"));
    }

    @Test
    @DisplayName("Import board : le champ autoResolve est relu")
    void boardImportReadsAutoResolve() throws Exception {
        Board board = boardImportService.importBoardFromJson(
                "{\"name\":\"Carte\",\"autoResolve\":true,\"sectors\":[]}");
        assertTrue(board.isAutoResolve());
    }

    @Test
    @DisplayName("export produit une section character et buildings, relisible par l'import")
    void exportCharacterAndBuildingsRoundTrip() throws Exception {
        Player nursek = playerRepository.findByBoardIdAndName(boardId(), "nursek")
                .orElseThrow(() -> new AssertionError("Le joueur nursek doit être importé au démarrage (profil test)"));

        Map<String, Object> exported = adminService.exportPlayer(nursek.getId());

        Object characterObj = exported.get("character");
        assertNotNull(characterObj, "La section character doit être exportée");
        assertInstanceOf(Map.class, characterObj);
        @SuppressWarnings("unchecked")
        Map<String, Object> character = (Map<String, Object>) characterObj;
        assertEquals("Ratcatcher", character.get("name"));
        assertTrue(character.containsKey("sectorNumber"), "La section character doit porter sectorNumber");
        assertEquals(2, ((Number) character.get("sectorNumber")).intValue(),
                "Le personnage doit être affecté au secteur 2");
        assertEquals(300.0, ((Number) character.get("baseAttack")).doubleValue());
        assertEquals(250.0, ((Number) character.get("baseDefense")).doubleValue());
        assertEquals(100.0, ((Number) character.get("basePdf")).doubleValue());
        assertEquals(0.0, ((Number) character.get("basePdc")).doubleValue());
        assertEquals(0.0, ((Number) character.get("baseArmor")).doubleValue());
        assertEquals(0.0, ((Number) character.get("baseEvasion")).doubleValue());

        Object buildingsObj = exported.get("buildings");
        assertNotNull(buildingsObj, "La section buildings doit être exportée");
        assertInstanceOf(List.class, buildingsObj);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> buildings = (List<Map<String, Object>>) buildingsObj;
        assertEquals(3, buildings.size());
        var types = buildings.stream().map(b -> b.get("type")).toList();
        assertTrue(types.contains("HEADQUARTERS"));
        assertTrue(types.contains("WEAPON_CACHE"));
        assertTrue(types.contains("BANK"));
        for (Map<String, Object> b : buildings) {
            assertTrue(b.containsKey("sectorNumber"), "Chaque bâtiment doit porter sectorNumber");
            assertEquals(2, ((Number) b.get("sectorNumber")).intValue(),
                    "Chaque bâtiment doit être affecté au secteur 2");
        }

        String json = objectMapper.writeValueAsString(exported);
        PlayerDTO dto = playerImportService.parse(json);
        assertEquals("nursek", dto.name);
        assertNotNull(dto.character, "L'import doit retrouver la section character");
        @SuppressWarnings("unchecked")
        Map<String, Object> charParsed = objectMapper.convertValue(dto.character, Map.class);
        assertEquals("Ratcatcher", charParsed.get("name"));
        assertEquals(300.0, ((Number) charParsed.get("baseAttack")).doubleValue());
        assertEquals(250.0, ((Number) charParsed.get("baseDefense")).doubleValue());
        assertNotNull(dto.buildings, "L'import doit retrouver la section buildings");
        assertEquals(3, dto.buildings.size());
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    @DisplayName("Export : les ressources stockées en banque sont conservées")
    void exportIncludesBankResources() {
        Player nursek = playerRepository.findByBoardIdAndName(boardId(), "nursek")
                .orElseThrow(() -> new AssertionError("Le joueur nursek doit être importé au démarrage (profil test)"));
        adminPlayerEditService.addBankResource(nursek.getId(), "Caisse d'armes", 3);

        Map<String, Object> exported = adminService.exportPlayer(nursek.getId());

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> resources = (List<Map<String, Object>>) exported.get("resources");
        assertTrue(resources.stream().anyMatch(resource -> "Caisse d'armes".equals(resource.get("name"))
                        && ((Number) resource.get("quantity")).intValue() == 3),
                "Les ressources de la banque doivent figurer dans l'export");
    }
}
