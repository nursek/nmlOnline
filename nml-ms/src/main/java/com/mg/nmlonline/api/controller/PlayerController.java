package com.mg.nmlonline.api.controller;

import com.mg.nmlonline.api.dto.BuyEquipmentItemDto;
import com.mg.nmlonline.api.dto.PlayerDto;
import com.mg.nmlonline.api.dto.PlayerStatusDto;
import com.mg.nmlonline.api.dto.ResourceBatchSaleResponseDto;
import com.mg.nmlonline.api.dto.ResourceSaleResponseDto;
import com.mg.nmlonline.api.dto.SellResourceBatchRequestDto;
import com.mg.nmlonline.domain.exception.InsufficientFundsException;
import com.mg.nmlonline.domain.model.player.Player;
import com.mg.nmlonline.config.BoardScopeFilter;
import com.mg.nmlonline.domain.service.GameEndService;
import com.mg.nmlonline.domain.service.PlayerService;
import com.mg.nmlonline.domain.service.ResourceService;
import com.mg.nmlonline.domain.service.TurnService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/players")
public class PlayerController {

    private final PlayerService playerService;
    private final ResourceService resourceService;
    private final GameEndService gameEndService;
    private final TurnService turnService;

    public PlayerController(PlayerService playerService, ResourceService resourceService,
                            GameEndService gameEndService, TurnService turnService) {
        this.playerService = playerService;
        this.resourceService = resourceService;
        this.gameEndService = gameEndService;
        this.turnService = turnService;
    }

    @GetMapping
    public Page<PlayerDto> findAll(Pageable pageable, HttpServletRequest request) {
        return playerService.findAllSummaryDto(
                (Long) request.getAttribute(BoardScopeFilter.BOARD_ID_ATTRIBUTE), pageable);
    }

    @GetMapping("/me/status")
    public PlayerStatusDto myStatus(HttpServletRequest request) {
        Long userId = (Long) request.getAttribute("userId");
        Long boardId = (Long) request.getAttribute(BoardScopeFilter.BOARD_ID_ATTRIBUTE);
        Player player = playerService.findByUserId(userId, boardId);
        GameEndService.GameOutcome game = gameEndService.getState(boardId);
        int currentTurn = turnService.getCurrentTurn(boardId);
        if (player == null) {
            return new PlayerStatusDto(false, null, null, null, false,
                    game.finished(), game.finalTurn(), game.winnerPlayerId(), game.winnerName(),
                    game.posthumous(), game.winnerAdjusted(), false, false);
        }
        boolean winner = player.getId().equals(game.winnerPlayerId());
        return new PlayerStatusDto(player.isEliminated(),
                player.getEliminationCause() != null ? player.getEliminationCause().name() : null,
                player.getEliminatedTurn(),
                player.getEliminatedByPlayerId(),
                true, game.finished(), game.finalTurn(), game.winnerPlayerId(), game.winnerName(),
                game.posthumous(), game.winnerAdjusted(), winner, player.hasEndedTurn(currentTurn));
    }

    @GetMapping("/me")
    public ResponseEntity<PlayerDto> me(HttpServletRequest request) {
        Long userId = (Long) request.getAttribute("userId");
        Long boardId = (Long) request.getAttribute(BoardScopeFilter.BOARD_ID_ATTRIBUTE);
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return playerService.findByUserIdDto(userId, boardId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/{name}")
    public ResponseEntity<PlayerDto> findByName(@PathVariable String name, HttpServletRequest request) {
        Long userId = (Long) request.getAttribute("userId");
        Long boardId = (Long) request.getAttribute(BoardScopeFilter.BOARD_ID_ATTRIBUTE);
        return playerService.findByNameDto(boardId, name, userId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/resources/{playerResourceId}/sell")
    public ResponseEntity<ResourceSaleResponseDto> sellResource(@PathVariable Long playerResourceId, @RequestParam("quantity") int quantity, HttpServletRequest request) {
        Long authenticatedUserId = (Long) request.getAttribute("userId");
        Long boardId = (Long) request.getAttribute(BoardScopeFilter.BOARD_ID_ATTRIBUTE);
        if (authenticatedUserId == null) {
            return ResponseEntity.status(401)
                    .body(new ResourceSaleResponseDto("User not authenticated", 0, null, 0));
        }
        try {
            ResourceService.SaleResult result = resourceService.sellResource(playerResourceId, quantity, authenticatedUserId, boardId);
            ResourceSaleResponseDto response = new ResourceSaleResponseDto(
                "Resource sold successfully",
                result.saleValue(),
                result.resourceName(),
                result.quantitySold()
            );
            return ResponseEntity.ok(response);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(new ResourceSaleResponseDto(e.getMessage(), 0, null, 0));
        } catch (SecurityException e) {
            return ResponseEntity.status(403).body(new ResourceSaleResponseDto(e.getMessage(), 0, null, 0));
        }
    }

    @PostMapping("/resources/sell-batch")
    public ResponseEntity<ResourceBatchSaleResponseDto> sellResourcesBatch(@Valid @RequestBody SellResourceBatchRequestDto requestDto,
                                                                           HttpServletRequest request) {
        Long authenticatedUserId = (Long) request.getAttribute("userId");
        Long boardId = (Long) request.getAttribute(BoardScopeFilter.BOARD_ID_ATTRIBUTE);
        if (authenticatedUserId == null) {
            return ResponseEntity.status(401)
                    .body(new ResourceBatchSaleResponseDto("User not authenticated", 0, List.of()));
        }
        try {
            List<ResourceService.SaleResult> results = resourceService.sellResourcesBatch(authenticatedUserId, boardId, requestDto.getItems());
            List<ResourceSaleResponseDto> sales = results.stream()
                    .map(r -> new ResourceSaleResponseDto(
                            "Resource sold successfully",
                            r.saleValue(),
                            r.resourceName(),
                            r.quantitySold()
                    ))
                    .toList();
            double totalValue = results.stream().mapToDouble(ResourceService.SaleResult::saleValue).sum();
            return ResponseEntity.ok(new ResourceBatchSaleResponseDto("Batch sale successful", totalValue, sales));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(new ResourceBatchSaleResponseDto(e.getMessage(), 0, List.of()));
        } catch (SecurityException e) {
            return ResponseEntity.status(403).body(new ResourceBatchSaleResponseDto(e.getMessage(), 0, List.of()));
        }
    }

    @PostMapping("/equipment/buy")
    public ResponseEntity<PlayerDto> buyEquipments(@RequestBody List<BuyEquipmentItemDto> items,
                                                   HttpServletRequest request) {
        Long authenticatedUserId = (Long) request.getAttribute("userId");
        Long boardId = (Long) request.getAttribute(BoardScopeFilter.BOARD_ID_ATTRIBUTE);
        if (authenticatedUserId == null) {
            return ResponseEntity.status(401).build();
        }
        Player player = playerService.findByUserId(authenticatedUserId, boardId);
        if (player == null) {
            return ResponseEntity.notFound().build();
        }
        try {
            PlayerDto dto = playerService.buyEquipmentsDto(player.getId(), items);
            return ResponseEntity.ok(dto);
        } catch (InsufficientFundsException e) {
            return ResponseEntity.status(HttpStatus.PAYMENT_REQUIRED).body(null);
        }
    }
}
