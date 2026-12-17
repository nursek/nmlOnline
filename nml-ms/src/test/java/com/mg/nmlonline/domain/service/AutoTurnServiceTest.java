package com.mg.nmlonline.domain.service;

import com.mg.nmlonline.api.dto.PendingCaptureDto;
import com.mg.nmlonline.api.dto.PendingConflictDto;
import com.mg.nmlonline.api.dto.PendingEliminationDto;
import com.mg.nmlonline.api.dto.TurnResolutionStateDto;
import com.mg.nmlonline.domain.model.board.Board;
import com.mg.nmlonline.domain.model.player.Player;
import com.mg.nmlonline.domain.model.player.PlayerKind;
import com.mg.nmlonline.infrastructure.repository.BoardRepository;
import com.mg.nmlonline.infrastructure.repository.PlayerRepository;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AutoTurnServiceTest {

    private final BoardRepository boardRepository = mock(BoardRepository.class);
    private final PlayerRepository playerRepository = mock(PlayerRepository.class);
    private final TurnLock turnLock = mock(TurnLock.class);
    private final ComputerPlayerService computerPlayerService = mock(ComputerPlayerService.class);
    private final TurnResolutionOrchestrator orchestrator = mock(TurnResolutionOrchestrator.class);
    private final PendingCaptureService pendingCaptureService = mock(PendingCaptureService.class);
    private final AutoTurnService service = new AutoTurnService(boardRepository, playerRepository,
            turnLock, computerPlayerService, orchestrator, pendingCaptureService);

    private Board board() {
        Board board = new Board();
        board.setId(1L);
        board.setAutoResolve(true);
        board.setCurrentTurn(1);
        return board;
    }

    private Player human(boolean ended) {
        Player player = new Player("Humain");
        player.setKind(PlayerKind.HUMAN);
        player.setTurnReadyTurn(ended ? 1 : null);
        return player;
    }

    private TurnResolutionStateDto state(List<PendingConflictDto> conflicts,
                                         List<PendingEliminationDto> eliminations,
                                         int step, int maxSteps) {
        TurnResolutionStateDto state = new TurnResolutionStateDto();
        state.setPendingConflicts(conflicts);
        state.setPendingEliminations(eliminations);
        state.setCurrentStep(step);
        state.setMaxSteps(maxSteps);
        return state;
    }

    private PendingCaptureDto captureWithCandidate() {
        PendingCaptureDto capture = new PendingCaptureDto();
        capture.setId(5L);
        PendingCaptureDto.CandidateDto candidate = new PendingCaptureDto.CandidateDto();
        candidate.setPlayerId(20L);
        capture.setCandidates(List.of(candidate));
        return capture;
    }

    @Test
    void resolvesConflictsEliminationsHopsAndPendingCaptures() {
        Board board = board();
        when(boardRepository.findById(1L)).thenReturn(Optional.of(board));
        when(playerRepository.findByBoardId(1L)).thenReturn(List.of(human(true)));
        when(turnLock.isLocked(1L)).thenReturn(false);
        when(pendingCaptureService.list(1L)).thenReturn(List.of(captureWithCandidate()));

        PendingConflictDto conflict = new PendingConflictDto();
        conflict.setConflictId(7);
        PendingEliminationDto elimination = new PendingEliminationDto();
        elimination.setVictimPlayerId(10L);
        PendingEliminationDto.ParticipantDto first = new PendingEliminationDto.ParticipantDto();
        first.setPlayerId(20L);
        PendingEliminationDto.ParticipantDto second = new PendingEliminationDto.ParticipantDto();
        second.setPlayerId(30L);
        elimination.setParticipants(List.of(first, second));

        when(orchestrator.startSession(1L))
                .thenReturn(state(List.of(conflict), List.of(), 0, 1));
        when(orchestrator.getState(1L))
                .thenReturn(state(List.of(), List.of(elimination), 0, 1))
                .thenReturn(state(List.of(), List.of(), 0, 1));
        when(orchestrator.advanceHop(1L))
                .thenReturn(state(List.of(), List.of(), 1, 1));

        assertTrue(service.resolveIfReady(1L));

        verify(computerPlayerService).playTurn(1L);
        verify(orchestrator).resolveBattle(1L, 7);
        verify(orchestrator).resolveElimination(1L, 10L, null);
        verify(orchestrator).advanceHop(1L);
        verify(orchestrator).finalizeTurn(1L);
        verify(pendingCaptureService).resolve(1L, 5L, 20L);
    }

    @Test
    void abortsTheResolutionSessionWhenAnAutomaticStepFails() {
        Board board = board();
        when(boardRepository.findById(1L)).thenReturn(Optional.of(board));
        when(playerRepository.findByBoardId(1L)).thenReturn(List.of(human(true)));
        when(turnLock.isLocked(1L)).thenReturn(false);
        PendingConflictDto conflict = new PendingConflictDto();
        conflict.setConflictId(7);
        when(orchestrator.startSession(1L))
                .thenReturn(state(List.of(conflict), List.of(), 0, 1));
        when(orchestrator.resolveBattle(1L, 7))
                .thenThrow(new IllegalStateException("bataille impossible"));

        assertFalse(service.resolveIfReady(1L));

        verify(orchestrator).abort(1L);
        verify(orchestrator, never()).finalizeTurn(anyLong());
    }

    @Test
    void resolvesComputerOnlyTurnsWithoutWaitingForAHuman() {
        Board board = board();
        Player computer = new Player("Ordinateur");
        computer.setKind(PlayerKind.COMPUTER);
        when(boardRepository.findById(1L)).thenReturn(Optional.of(board));
        when(playerRepository.findByBoardId(1L)).thenReturn(List.of(computer));
        when(turnLock.isLocked(1L)).thenReturn(false);
        when(orchestrator.startSession(1L))
                .thenReturn(state(List.of(), List.of(), 0, 0));
        Mockito.doAnswer(invocation -> {
            board.setFinishedAt(Instant.now());
            return null;
        }).when(orchestrator).finalizeTurn(1L);
        when(pendingCaptureService.list(1L)).thenReturn(List.of());

        assertTrue(service.resolveIfReady(1L));

        verify(computerPlayerService).playTurn(1L);
        verify(orchestrator).finalizeTurn(1L);
    }
}
