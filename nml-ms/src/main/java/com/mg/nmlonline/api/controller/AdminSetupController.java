package com.mg.nmlonline.api.controller;

import com.mg.nmlonline.api.dto.AdminPreparationStatusDto;
import com.mg.nmlonline.api.dto.AdminPlayerKindRequestDto;
import com.mg.nmlonline.api.dto.AdminAutoResolveRequestDto;
import com.mg.nmlonline.api.dto.AdminStartingSectorsRequestDto;
import com.mg.nmlonline.api.dto.AdminTemplatePlayerRequestDto;
import com.mg.nmlonline.api.dto.PlayerDto;
import com.mg.nmlonline.config.BoardScopeFilter;
import com.mg.nmlonline.domain.service.AutoTurnService;
import com.mg.nmlonline.domain.service.GameSetupService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminSetupController {

    private final GameSetupService gameSetupService;
    private final AutoTurnService autoTurnService;

    public AdminSetupController(GameSetupService gameSetupService,
                                AutoTurnService autoTurnService) {
        this.gameSetupService = gameSetupService;
        this.autoTurnService = autoTurnService;
    }

    @PostMapping("/players/template")
    public PlayerDto createTemplatePlayer(@Valid @RequestBody AdminTemplatePlayerRequestDto request,
                                          HttpServletRequest httpRequest) {
        return gameSetupService.createTemplatePlayer(boardId(httpRequest), request);
    }

    @PutMapping("/players/{id}/starting-sectors")
    public ResponseEntity<Void> assignStartingSectors(
            @PathVariable Long id,
            @Valid @RequestBody AdminStartingSectorsRequestDto request,
            HttpServletRequest httpRequest) {
        gameSetupService.assignStartingSectors(boardId(httpRequest), id, request.sectorNumbers());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/players/{id}/kind")
    public ResponseEntity<Void> setPlayerKind(
            @PathVariable Long id,
            @Valid @RequestBody AdminPlayerKindRequestDto request,
            HttpServletRequest httpRequest) {
        gameSetupService.setPlayerKind(boardId(httpRequest), id, request.kind());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/preparation-status")
    public List<AdminPreparationStatusDto> preparationStatus(HttpServletRequest httpRequest) {
        return gameSetupService.preparationStatus(boardId(httpRequest));
    }

    @PostMapping("/board/start")
    public ResponseEntity<Void> startGame(HttpServletRequest httpRequest) {
        Long boardId = boardId(httpRequest);
        gameSetupService.startGame(boardId);
        autoTurnService.resolveIfReady(boardId);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/board/auto-resolve")
    public ResponseEntity<Void> setAutoResolve(@Valid @RequestBody AdminAutoResolveRequestDto request,
                                               HttpServletRequest httpRequest) {
        gameSetupService.setAutoResolve(boardId(httpRequest), request.autoResolve());
        return ResponseEntity.noContent().build();
    }

    private Long boardId(HttpServletRequest request) {
        return (Long) request.getAttribute(BoardScopeFilter.BOARD_ID_ATTRIBUTE);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> handleConflict(IllegalStateException e) {
        return ResponseEntity.status(409).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleBadRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }
}
