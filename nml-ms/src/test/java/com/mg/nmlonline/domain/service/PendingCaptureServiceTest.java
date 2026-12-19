package com.mg.nmlonline.domain.service;

import com.mg.nmlonline.api.dto.PendingCaptureDto;
import com.mg.nmlonline.domain.model.alliance.PendingCapture;
import com.mg.nmlonline.domain.model.board.Board;
import com.mg.nmlonline.domain.model.sector.Sector;
import com.mg.nmlonline.domain.model.player.Player;
import com.mg.nmlonline.infrastructure.repository.BoardRepository;
import com.mg.nmlonline.infrastructure.repository.PendingCaptureRepository;
import com.mg.nmlonline.infrastructure.repository.PlayerRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Attribution en attente : une seule ligne par secteur et par tour")
class PendingCaptureServiceTest {

    @Mock
    PendingCaptureRepository repository;

    @Mock
    BoardRepository boardRepository;

    @Mock
    PlayerRepository playerRepository;

    @Mock
    TurnLock turnLock;

    @InjectMocks
    PendingCaptureService service;

    private Board boardWithSector() {
        Board board = new Board();
        board.setId(7L);
        board.addSector(new Sector(1, "Objectif"));
        return board;
    }

    @Test
    @DisplayName("Ligne déjà en attente pour le secteur, même d'un tour précédent : aucune nouvelle ligne")
    void queueNeutralSkipsDuplicate() {
        Board board = boardWithSector();
        when(repository.existsByBoardIdAndSectorNumberAndResolvedFalse(7L, 1)).thenReturn(true);

        service.queueNeutral(board, 1, 4, List.of(1L, 2L));

        verify(repository, never()).save(any(PendingCapture.class));
    }

    @Test
    @DisplayName("Première conquête : le secteur devient neutre et la ligne est créée")
    void queueNeutralCreatesPendingCapture() {
        Board board = boardWithSector();
        when(repository.existsByBoardIdAndSectorNumberAndResolvedFalse(7L, 1)).thenReturn(false);

        service.queueNeutral(board, 1, 3, List.of(1L, 2L));

        assertNull(board.getSector(1).getOwnerId());
        verify(repository).save(any(PendingCapture.class));
    }

    @Test
    @DisplayName("resolve attribue le secteur avec la couleur d'un autre secteur du joueur")
    void resolveAssignsSectorWithPlayerColor() {
        Board board = boardWithSector();
        Sector owned = new Sector(2, "Autre secteur");
        owned.setOwnerAndColor(42L, "#123456");
        board.addSector(owned);
        PendingCapture pending = PendingCapture.create(7L, 1, 3, List.of(42L));
        pending.setId(11L);
        when(repository.findById(11L)).thenReturn(Optional.of(pending));
        when(boardRepository.findById(7L)).thenReturn(Optional.of(board));
        Player candidate = new Player("Candidat");
        candidate.setId(42L);
        candidate.setBoardId(7L);
        when(playerRepository.findById(42L)).thenReturn(Optional.of(candidate));

        service.resolve(7L, 11L, 42L);

        assertEquals(42L, board.getSector(1).getOwnerId());
        assertEquals("#123456", board.getSector(1).getColor(), "La couleur vient d'un autre secteur du joueur");
        assertTrue(pending.isResolved());
        verify(boardRepository).save(board);
        verify(repository).save(pending);
    }

    @Test
    @DisplayName("resolve d'une attribution déjà résolue → IllegalStateException")
    void resolveAlreadyResolvedThrows() {
        PendingCapture pending = PendingCapture.create(7L, 1, 3, List.of(42L));
        pending.setResolved(true);
        when(repository.findById(11L)).thenReturn(Optional.of(pending));

        assertThrows(IllegalStateException.class, () -> service.resolve(7L, 11L, 42L));
    }

    @Test
    @DisplayName("list résout les noms des candidats et ignore les attributions résolues")
    void listResolvesCandidateNames() {
        PendingCapture first = PendingCapture.create(7L, 1, 3, List.of(42L, 43L));
        first.setId(11L);
        when(repository.findByBoardIdAndResolvedFalseOrderByIdAsc(7L)).thenReturn(List.of(first));
        Player a = new Player("Alpha");
        a.setId(42L);
        Player b = new Player("Beta");
        b.setId(43L);
        when(playerRepository.findAllById(Set.of(42L, 43L))).thenReturn(List.of(a, b));

        List<PendingCaptureDto> pendings = service.list(7L);

        assertEquals(1, pendings.size());
        assertEquals(7L, pendings.getFirst().getBoardId());
        assertEquals(List.of("Alpha", "Beta"), pendings.getFirst().getCandidates().stream()
                .map(PendingCaptureDto.CandidateDto::getPlayerName).toList());
    }

    @Test
    @DisplayName("resolve refuse une attribution ou un candidat d'une autre partie")
    void resolveIsScopedToTheBoard() {
        PendingCapture pending = PendingCapture.create(8L, 1, 3, List.of(42L));
        pending.setId(11L);
        when(repository.findById(11L)).thenReturn(Optional.of(pending));

        assertThrows(SecurityException.class, () -> service.resolve(7L, 11L, 42L));

        PendingCapture local = PendingCapture.create(7L, 1, 3, List.of(42L));
        local.setId(12L);
        when(repository.findById(12L)).thenReturn(Optional.of(local));
        when(boardRepository.findById(7L)).thenReturn(Optional.of(boardWithSector()));
        Player outsider = new Player("Etranger");
        outsider.setId(42L);
        outsider.setBoardId(8L);
        when(playerRepository.findById(42L)).thenReturn(Optional.of(outsider));

        assertThrows(IllegalArgumentException.class, () -> service.resolve(7L, 12L, 42L));
    }

    @Test
    @DisplayName("dismiss marque l'attribution résolue sans toucher au secteur")
    void dismissMarksResolved() {
        PendingCapture pending = PendingCapture.create(7L, 1, 3, List.of(42L));
        when(repository.findById(11L)).thenReturn(Optional.of(pending));

        service.dismiss(7L, 11L);

        assertTrue(pending.isResolved());
        verify(repository).save(pending);
    }

    @Test
    @DisplayName("resolve refuse un joueur qui n'est pas candidat à la capture")
    void resolveRefusesNonCandidate() {
        PendingCapture pending = PendingCapture.create(7L, 1, 3, List.of(42L));
        pending.setId(11L);
        when(repository.findById(11L)).thenReturn(Optional.of(pending));

        assertThrows(IllegalArgumentException.class, () -> service.resolve(7L, 11L, 99L));
        verify(boardRepository, never()).save(any(Board.class));
    }

    @Test
    @DisplayName("resolve refuse de céder le secteur à un joueur éliminé")
    void resolveRefusesEliminatedCandidate() {
        Board board = boardWithSector();
        PendingCapture pending = PendingCapture.create(7L, 1, 3, List.of(42L));
        pending.setId(11L);
        Player candidate = new Player("Elimine");
        candidate.setId(42L);
        candidate.setBoardId(7L);
        candidate.eliminate(com.mg.nmlonline.domain.model.player.EliminationCause.MAIN_CHARACTER_KILLED, 2);
        when(repository.findById(11L)).thenReturn(Optional.of(pending));
        when(boardRepository.findById(7L)).thenReturn(Optional.of(board));
        when(playerRepository.findById(42L)).thenReturn(Optional.of(candidate));

        assertThrows(IllegalArgumentException.class, () -> service.resolve(7L, 11L, 42L));
        assertNull(board.getSector(1).getOwnerId());
    }

    @Test
    @DisplayName("resolve refuse pendant une résolution de tour ouverte")
    void resolveRefusesWhileResolutionLocked() {
        PendingCapture pending = PendingCapture.create(7L, 1, 3, List.of(42L));
        pending.setId(11L);
        when(repository.findById(11L)).thenReturn(Optional.of(pending));
        when(turnLock.isLocked(7L)).thenReturn(true);

        assertThrows(IllegalStateException.class, () -> service.resolve(7L, 11L, 42L));
        verify(boardRepository, never()).save(any(Board.class));
    }
}
