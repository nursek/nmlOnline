package com.mg.nmlonline.api.controller;

import com.mg.nmlonline.api.dto.TurnStatusDto;
import com.mg.nmlonline.config.BoardScopeFilter;
import com.mg.nmlonline.domain.service.AutoTurnService;
import com.mg.nmlonline.domain.service.TurnReadyService;
import com.mg.nmlonline.domain.service.TurnService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/turn")
public class TurnController {

    private final TurnService turnService;
    private final TurnReadyService turnReadyService;
    private final AutoTurnService autoTurnService;

    public TurnController(TurnService turnService,
                          TurnReadyService turnReadyService,
                          AutoTurnService autoTurnService) {
        this.turnService = turnService;
        this.turnReadyService = turnReadyService;
        this.autoTurnService = autoTurnService;
    }

    @GetMapping("/current")
    public ResponseEntity<Integer> getCurrentTurn(HttpServletRequest request) {
        return ResponseEntity.ok(turnService.getCurrentTurn(
                (Long) request.getAttribute(BoardScopeFilter.BOARD_ID_ATTRIBUTE)));
    }

    @GetMapping("/status")
    public ResponseEntity<TurnStatusDto> getStatus(HttpServletRequest request) {
        return ResponseEntity.ok(turnReadyService.status(
                (Long) request.getAttribute("userId"),
                (Long) request.getAttribute(BoardScopeFilter.BOARD_ID_ATTRIBUTE)));
    }

    @PostMapping("/end")
    public ResponseEntity<TurnStatusDto> endTurn(HttpServletRequest request) {
        Long userId = (Long) request.getAttribute("userId");
        Long boardId = (Long) request.getAttribute(BoardScopeFilter.BOARD_ID_ATTRIBUTE);
        TurnStatusDto status = turnReadyService.endTurn(userId, boardId);
        if (status.autoResolve() && status.humansAlive() > 0
                && status.humansEnded() >= status.humansAlive()) {
            autoTurnService.resolveIfReady(boardId);
            status = turnReadyService.status(userId, boardId);
        }
        return ResponseEntity.ok(status);
    }
}
