package com.mg.nmlonline.domain.service;

import com.mg.nmlonline.api.dto.PendingCaptureDto;
import com.mg.nmlonline.api.dto.PendingEliminationDto;
import com.mg.nmlonline.api.dto.TurnResolutionStateDto;
import com.mg.nmlonline.domain.model.board.Board;
import com.mg.nmlonline.domain.model.player.Player;
import com.mg.nmlonline.infrastructure.repository.BoardRepository;
import com.mg.nmlonline.infrastructure.repository.PlayerRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class AutoTurnService {

    private static final Logger logger = LoggerFactory.getLogger(AutoTurnService.class);

    private final BoardRepository boardRepository;
    private final PlayerRepository playerRepository;
    private final TurnLock turnLock;
    private final ComputerPlayerService computerPlayerService;
    private final TurnResolutionOrchestrator turnResolutionOrchestrator;
    private final PendingCaptureService pendingCaptureService;
    private final Set<Long> running = ConcurrentHashMap.newKeySet();

    public AutoTurnService(BoardRepository boardRepository,
                           PlayerRepository playerRepository,
                           TurnLock turnLock,
                           ComputerPlayerService computerPlayerService,
                           TurnResolutionOrchestrator turnResolutionOrchestrator,
                           PendingCaptureService pendingCaptureService) {
        this.boardRepository = boardRepository;
        this.playerRepository = playerRepository;
        this.turnLock = turnLock;
        this.computerPlayerService = computerPlayerService;
        this.turnResolutionOrchestrator = turnResolutionOrchestrator;
        this.pendingCaptureService = pendingCaptureService;
    }

    public boolean resolveIfReady(Long boardId) {
        if (!running.add(boardId)) {
            return false;
        }
        try {
            boolean resolved = false;
            while (true) {
                Board board = boardRepository.findById(boardId).orElse(null);
                if (board == null || !board.isAutoResolve() || board.isFinished()
                        || board.isPreparation() || turnLock.isLocked(boardId)) {
                    return resolved;
                }
                int turn = board.getCurrentTurn();
                List<Player> humansAlive = playerRepository.findByBoardId(boardId).stream()
                        .filter(player -> !player.isComputer() && !player.isEliminated())
                        .toList();
                if (!humansAlive.isEmpty()
                        && humansAlive.stream().anyMatch(player -> !player.hasEndedTurn(turn))) {
                    return resolved;
                }
                computerPlayerService.playTurn(boardId);
                synchronized (turnResolutionOrchestrator) {
                    Board current = boardRepository.findById(boardId).orElse(null);
                    if (current == null || current.isFinished()
                            || current.getCurrentTurn() != turn) {
                        return resolved;
                    }
                    TurnResolutionStateDto state;
                    try {
                        state = turnResolutionOrchestrator.startSession(boardId);
                    } catch (RuntimeException e) {
                        logger.info("Résolution automatique non démarrée (partie {}, tour {}) : {}",
                                boardId, turn, e.getMessage());
                        return resolved;
                    }
                    try {
                        while (true) {
                            if (!state.getPendingConflicts().isEmpty()) {
                                int conflictId = state.getPendingConflicts().getFirst()
                                        .getConflictId();
                                turnResolutionOrchestrator.resolveBattle(boardId, conflictId);
                                state = turnResolutionOrchestrator.getState(boardId);
                                continue;
                            }
                            if (!state.getPendingEliminations().isEmpty()) {
                                for (PendingEliminationDto pending :
                                        new ArrayList<>(state.getPendingEliminations())) {
                                    Long killerId = pending.getParticipants().size() == 1
                                            ? pending.getParticipants().getFirst().getPlayerId()
                                            : null;
                                    turnResolutionOrchestrator.resolveElimination(boardId,
                                            pending.getVictimPlayerId(), killerId);
                                }
                                state = turnResolutionOrchestrator.getState(boardId);
                                continue;
                            }
                            if (state.getCurrentStep() < state.getMaxSteps()) {
                                state = turnResolutionOrchestrator.advanceHop(boardId);
                                continue;
                            }
                            break;
                        }
                        turnResolutionOrchestrator.finalizeTurn(boardId);
                    } catch (RuntimeException e) {
                        logger.warn("Résolution automatique interrompue (partie {}, tour {}) : {}",
                                boardId, turn, e.getMessage(), e);
                        turnResolutionOrchestrator.abort(boardId);
                        return resolved;
                    }
                }
                resolvePendingCaptures(boardId);
                resolved = true;
                Board after = boardRepository.findById(boardId).orElse(null);
                if (after == null || after.isFinished()) {
                    return true;
                }
                List<Player> playersAfter = playerRepository.findByBoardId(boardId);
                if (playersAfter.stream()
                        .anyMatch(player -> !player.isComputer() && !player.isEliminated())) {
                    return true;
                }
                if (playersAfter.stream().filter(player -> !player.isEliminated()).count() <= 1) {
                    return true;
                }
            }
        } finally {
            running.remove(boardId);
        }
    }

    private void resolvePendingCaptures(Long boardId) {
        for (PendingCaptureDto pending : pendingCaptureService.list(boardId)) {
            if (pending.getCandidates() == null || pending.getCandidates().isEmpty()) {
                pendingCaptureService.dismiss(boardId, pending.getId());
            } else {
                pendingCaptureService.resolve(boardId, pending.getId(),
                        pending.getCandidates().getFirst().getPlayerId());
            }
        }
    }
}
