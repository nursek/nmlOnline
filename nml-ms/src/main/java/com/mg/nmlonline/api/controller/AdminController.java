package com.mg.nmlonline.api.controller;

import com.mg.nmlonline.api.dto.AdminAllianceHistoryDto;
import com.mg.nmlonline.api.dto.AdminBoardAdminDto;
import com.mg.nmlonline.api.dto.AdminLinkAccountRequestDto;
import com.mg.nmlonline.api.dto.AdminMovementOrderDto;
import com.mg.nmlonline.api.dto.AdminUserDto;
import com.mg.nmlonline.api.dto.BoardPresetDto;
import com.mg.nmlonline.api.dto.BoardPresetSummaryDto;
import com.mg.nmlonline.api.dto.ExchangeOfferDto;
import com.mg.nmlonline.api.dto.MovementResolutionResultDto;
import com.mg.nmlonline.api.dto.BoardDto;
import com.mg.nmlonline.api.dto.PlayerDto;
import com.mg.nmlonline.api.dto.RankingCommentRequestDto;
import com.mg.nmlonline.api.dto.ResolvedBattleDto;
import com.mg.nmlonline.api.dto.TurnFinalizeResultDto;
import com.mg.nmlonline.api.dto.TurnJournalDto;
import com.mg.nmlonline.api.dto.TurnResolutionStateDto;
import com.mg.nmlonline.config.BoardScopeFilter;
import com.mg.nmlonline.domain.model.movement.MovementStatus;
import com.mg.nmlonline.domain.service.AdminService;
import com.mg.nmlonline.domain.service.AllianceService;
import com.mg.nmlonline.domain.service.BoardAssetStorageService;
import com.mg.nmlonline.domain.service.BoardPresetService;
import com.mg.nmlonline.domain.service.ComputerPlayerService;
import com.mg.nmlonline.domain.service.ExchangeOfferService;
import com.mg.nmlonline.domain.service.MovementAdminService;
import com.mg.nmlonline.domain.service.PlayerService;
import com.mg.nmlonline.domain.service.RankingService;
import com.mg.nmlonline.domain.service.TurnJournalService;
import com.mg.nmlonline.domain.service.TurnResolutionOrchestrator;
import com.mg.nmlonline.domain.service.TurnService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasAnyRole('ADMIN', 'INSTANCE_ADMIN')")
public class AdminController {

    private static final Logger logger = LoggerFactory.getLogger(AdminController.class);

    private final AdminService adminService;
    private final PlayerService playerService;
    private final BoardAssetStorageService boardAssetStorageService;
    private final BoardPresetService boardPresetService;
    private final TurnService turnService;
    private final MovementAdminService movementAdminService;
    private final TurnResolutionOrchestrator turnResolutionOrchestrator;
    private final RankingService rankingService;
    private final ExchangeOfferService exchangeOfferService;
    private final AllianceService allianceService;
    private final TurnJournalService turnJournalService;
    private final ComputerPlayerService computerPlayerService;

    public AdminController(AdminService adminService,
                           PlayerService playerService,
                           BoardAssetStorageService boardAssetStorageService,
                           BoardPresetService boardPresetService,
                           TurnService turnService,
                           MovementAdminService movementAdminService,
                           TurnResolutionOrchestrator turnResolutionOrchestrator,
                           RankingService rankingService,
                           ExchangeOfferService exchangeOfferService,
                           AllianceService allianceService,
                           TurnJournalService turnJournalService,
                           ComputerPlayerService computerPlayerService) {
        this.adminService = adminService;
        this.playerService = playerService;
        this.boardAssetStorageService = boardAssetStorageService;
        this.boardPresetService = boardPresetService;
        this.turnService = turnService;
        this.movementAdminService = movementAdminService;
        this.turnResolutionOrchestrator = turnResolutionOrchestrator;
        this.rankingService = rankingService;
        this.exchangeOfferService = exchangeOfferService;
        this.allianceService = allianceService;
        this.turnJournalService = turnJournalService;
        this.computerPlayerService = computerPlayerService;
    }

    private Long boardId(HttpServletRequest request) {
        return (Long) request.getAttribute(BoardScopeFilter.BOARD_ID_ATTRIBUTE);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/instances/{boardId}/admins/{userId}")
    public ResponseEntity<Void> grantBoardAdmin(@PathVariable Long boardId, @PathVariable Long userId,
                                                HttpServletRequest request) {
        if (!boardId.equals(boardId(request))) {
            return ResponseEntity.status(403).build();
        }
        adminService.grantBoardAdmin(boardId, userId);
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/instances/{boardId}/admins/{userId}")
    public ResponseEntity<Void> revokeBoardAdmin(@PathVariable Long boardId, @PathVariable Long userId,
                                                 HttpServletRequest request) {
        if (!boardId.equals(boardId(request))) {
            return ResponseEntity.status(403).build();
        }
        adminService.revokeBoardAdmin(boardId, userId);
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/users")
    public Page<AdminUserDto> searchUsers(@RequestParam(defaultValue = "") String q, Pageable pageable) {
        return adminService.searchUsers(q, pageable);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/board-admins")
    public List<AdminBoardAdminDto> listBoardAdmins(HttpServletRequest request) {
        return adminService.listBoardAdmins(boardId(request));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/players/{id}/account")
    public ResponseEntity<Void> linkAccount(@PathVariable Long id,
                                            @Valid @RequestBody AdminLinkAccountRequestDto request) {
        adminService.linkAccount(id, request.username());
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/players/{id}/account")
    public ResponseEntity<Void> unlinkAccount(@PathVariable Long id) {
        adminService.unlinkAccount(id);
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/board-presets")
    public List<BoardPresetSummaryDto> listBoardPresets() {
        return boardPresetService.list();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/board-presets/{key}")
    public BoardPresetDto getBoardPreset(@PathVariable String key) {
        return boardPresetService.get(key);
    }

    @GetMapping("/players")
    public Page<PlayerDto> getAllPlayers(Pageable pageable, HttpServletRequest request) {
        return playerService.findAllDto(boardId(request), pageable);
    }

    @GetMapping("/exchanges")
    public ResponseEntity<Page<ExchangeOfferDto>> getAllExchanges(@RequestParam(required = false) String status,
                                                                  Pageable pageable, HttpServletRequest request) {
        try {
            return ResponseEntity.ok(exchangeOfferService.getAllOffers(boardId(request), status, pageable));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }
    }

    @GetMapping("/alliances")
    public AdminAllianceHistoryDto getAllianceHistory(HttpServletRequest request) {
        return allianceService.getHistory(boardId(request));
    }

    @GetMapping("/players/{id}/export")
    public ResponseEntity<Map<String, Object>> exportPlayer(@PathVariable Long id) {
        Map<String, Object> exportData = adminService.exportPlayer(id);
        return ResponseEntity.ok(exportData);
    }

    /**
     * Import upsert par nom. Avec password : crée le compte User s'il est absent ; un compte existant est lié
     * sans toucher à son mot de passe (jamais de reset via l'import), et un compte ADMIN est refusé.
     * Sans password : joueur seul (compte géré par ailleurs en dev).
     */
    @PostMapping(value = "/players/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PlayerDto> importPlayer(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "password", required = false) String password,
            HttpServletRequest request
    ) throws java.io.IOException {
        String jsonContent = new String(file.getBytes(), StandardCharsets.UTF_8);
        return ResponseEntity.ok(adminService.importPlayerDto(jsonContent, password, boardId(request)));
    }

    @DeleteMapping("/players/{id}")
    public ResponseEntity<Map<String, String>> deletePlayer(@PathVariable Long id) {
        adminService.deletePlayer(id);
        return ResponseEntity.ok(Map.of("message", "Joueur supprimé avec succès"));
    }

    @PutMapping("/players/{id}/ranking-comment")
    public ResponseEntity<Map<String, String>> updateRankingComment(
            @PathVariable Long id,
            @Valid @RequestBody RankingCommentRequestDto request) {
        rankingService.updateRankingComment(id, request.getComment());
        return ResponseEntity.ok(Map.of("message", "Commentaire enregistré"));
    }

    /**
     * Étape 1/2 création board prod : stocke les assets, renvoie URLs + compte de secteurs
     * du SVG pour valider le board.json à venir.
     */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping(value = "/boards/assets", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> uploadBoardAssets(
            @RequestParam("mapImage") MultipartFile mapImage,
            @RequestParam("svgOverlay") MultipartFile svgOverlay) throws java.io.IOException {
        String mapUrl = boardAssetStorageService.storeImage(mapImage);
        BoardAssetStorageService.StoredSvg svg = boardAssetStorageService.storeSvg(svgOverlay);
        return ResponseEntity.ok(Map.of(
                "mapImageUrl", mapUrl,
                "svgOverlayUrl", svg.url(),
                "svgSectorCount", svg.sectorCount()
        ));
    }

    /**
     * Étape 2/2 : import board.json (liste plate) ; les URLs de /boards/assets override celles du JSON.
     */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping(value = "/boards/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<BoardDto> importBoard(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "mapImageUrl", required = false) String mapImageUrl,
            @RequestParam(value = "svgOverlayUrl", required = false) String svgOverlayUrl,
            @RequestParam(value = "name", required = false) String name,
            @RequestParam(value = "autoResolve", required = false) Boolean autoResolve)
            throws java.io.IOException {
        String jsonContent = new String(file.getBytes(), StandardCharsets.UTF_8);
        return ResponseEntity.ok(adminService.importBoardDto(jsonContent, mapImageUrl, svgOverlayUrl,
                name, autoResolve));
    }

    @GetMapping("/turn/current")
    public Map<String, Object> getCurrentTurn(HttpServletRequest request) {
        return Map.of("currentTurn", turnService.getCurrentTurn(boardId(request)));
    }

    @GetMapping("/turn/orders")
    public List<AdminMovementOrderDto> getOrders(
            @RequestParam(value = "status", required = false) MovementStatus status,
            HttpServletRequest request) {
        Long boardId = boardId(request);
        return movementAdminService.getOrdersForTurn(boardId, turnService.getCurrentTurn(boardId), status);
    }

    /**
     * Dry-run : calcule la résolution sans persister (ordres restent PENDING).
     */
    @PostMapping("/turn/movements/preview")
    public MovementResolutionResultDto previewMovements(HttpServletRequest request) {
        Long boardId = boardId(request);
        return movementAdminService.previewMovements(boardId, turnService.getCurrentTurn(boardId));
    }

    /**
     * Démarre une session pas-à-pas ; verrouille les autres résolutions ; 409 si déjà active.
     */
    @PostMapping("/turn/resolve/start")
    public TurnResolutionStateDto startResolution(HttpServletRequest request) {
        TurnResolutionStateDto state;
        // Moniteur pris ici, hors transaction : celui du service se relâche avant le commit et laisserait lire un état d'avant-étape.
        synchronized (turnResolutionOrchestrator) {
            computerPlayerService.playTurn(boardId(request));
            state = turnResolutionOrchestrator.startSession(boardId(request));
        }
        logger.info("[ADMIN] Session pas-à-pas démarrée — tour à résoudre: {}", state.getTurnEnding());
        return state;
    }

    @GetMapping("/turn/resolve/state")
    public TurnResolutionStateDto getResolutionState(HttpServletRequest request) {
        return turnResolutionOrchestrator.getState(boardId(request));
    }

    /**
     * Avance d'un hop ; 409 si batailles en attente ou tous hops déjà faits.
     */
    @PostMapping("/turn/resolve/next-hop")
    public TurnResolutionStateDto advanceHop(HttpServletRequest request) {
        synchronized (turnResolutionOrchestrator) {
            return turnResolutionOrchestrator.advanceHop(boardId(request));
        }
    }

    /**
     * Résout la bataille conflictId (du DTO d'état) ; 404 si introuvable/déjà résolu.
     */
    @PostMapping("/turn/resolve/resolve-battle")
    public ResolvedBattleDto resolveBattle(@RequestParam int conflictId, HttpServletRequest request) {
        ResolvedBattleDto report;
        synchronized (turnResolutionOrchestrator) {
            report = turnResolutionOrchestrator.resolveBattle(boardId(request), conflictId);
        }
        logger.info("[ADMIN] Bataille résolue au secteur {} — {} pertes attaquant, {} pertes défenseur",
                report.getSectorNumber(), report.getAttackerCasualties(), report.getDefenderCasualties());
        return report;
    }

    @PostMapping("/turn/resolve/elimination")
    public TurnResolutionStateDto resolveElimination(@RequestParam Long victimPlayerId,
                                                     @RequestParam(required = false) Long killerPlayerId,
                                                     HttpServletRequest request) {
        synchronized (turnResolutionOrchestrator) {
            return turnResolutionOrchestrator.resolveElimination(boardId(request), victimPlayerId, killerPlayerId);
        }
    }

    /**
     * Finalise : incrémente le tour ; 409 si hops/batailles incomplets ; libère le verrou.
     */
    @PostMapping("/turn/resolve/finalize")
    public TurnFinalizeResultDto finalizeResolution(HttpServletRequest request) {
        synchronized (turnResolutionOrchestrator) {
            return turnResolutionOrchestrator.finalizeTurn(boardId(request));
        }
    }

    /** Journal complet d'un tour finalisé (404 si aucun archivage pour ce tour). */
    @GetMapping("/turn-journals/{turn}")
    public TurnJournalDto getTurnJournal(@PathVariable int turn, HttpServletRequest request) {
        return turnJournalService.findByTurn(boardId(request), turn);
    }

    /**
     * Abandon soft : libère le verrou sans rollback des positions/combats déjà effectués.
     */
    @DeleteMapping("/turn/resolve")
    public ResponseEntity<Map<String, String>> abortResolution(HttpServletRequest request) {
        turnResolutionOrchestrator.abort(boardId(request));
        return ResponseEntity.ok(Map.of("message", "Session pas-à-pas abandonnée (positions déjà déplacées conservées)"));
    }

    @org.springframework.web.bind.annotation.ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> handleIllegalState(IllegalStateException e) {
        return ResponseEntity.status(409).body(Map.of("error", e.getMessage()));
    }

    @org.springframework.web.bind.annotation.ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleIllegalArgument(IllegalArgumentException e) {
        return ResponseEntity.status(404).body(Map.of("error", e.getMessage()));
    }
}
