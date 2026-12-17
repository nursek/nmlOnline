package com.mg.nmlonline.domain.service;

import com.mg.nmlonline.api.dto.TurnStatusDto;
import com.mg.nmlonline.domain.model.board.Board;
import com.mg.nmlonline.domain.model.player.Player;
import com.mg.nmlonline.infrastructure.repository.BoardRepository;
import com.mg.nmlonline.infrastructure.repository.PlayerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional
public class TurnReadyService {

    private final BoardRepository boardRepository;
    private final PlayerRepository playerRepository;
    private final TurnLock turnLock;

    public TurnReadyService(BoardRepository boardRepository,
                            PlayerRepository playerRepository,
                            TurnLock turnLock) {
        this.boardRepository = boardRepository;
        this.playerRepository = playerRepository;
        this.turnLock = turnLock;
    }

    public TurnStatusDto endTurn(Long userId, Long boardId) {
        Player player = playerRepository.findByUserIdAndBoardIdForUpdate(userId, boardId)
                .orElseThrow(() -> new IllegalArgumentException("Joueur introuvable"));
        Board board = boardRepository.findByIdForUpdate(boardId)
                .orElseThrow(() -> new IllegalArgumentException("Plateau introuvable : " + boardId));
        if (board.isFinished()) {
            throw new IllegalStateException("Partie terminée : le tour ne peut plus être terminé");
        }
        if (board.isPreparation()) {
            throw new IllegalStateException("Partie en préparation : le tour 0 n'est pas terminé");
        }
        if (!board.isAutoResolve()) {
            throw new IllegalStateException("La résolution automatique n'est pas activée pour cette partie");
        }
        if (turnLock.isLocked(boardId)) {
            throw new IllegalStateException("La résolution du tour est en cours");
        }
        if (player.isComputer()) {
            throw new IllegalStateException("Un joueur ordinateur joue automatiquement");
        }
        if (player.isEliminated()) {
            throw new IllegalStateException("Un joueur éliminé ne peut pas terminer le tour");
        }
        int turn = board.getCurrentTurn();
        if (!player.hasEndedTurn(turn)) {
            player.setTurnReadyTurn(turn);
            playerRepository.save(player);
        }
        return status(board, player);
    }

    @Transactional(readOnly = true)
    public TurnStatusDto status(Long userId, Long boardId) {
        Board board = boardRepository.findById(boardId)
                .orElseThrow(() -> new IllegalArgumentException("Plateau introuvable : " + boardId));
        Player player = userId == null ? null
                : playerRepository.findByUserIdAndBoardId(userId, boardId).orElse(null);
        return status(board, player);
    }

    private TurnStatusDto status(Board board, Player player) {
        List<Player> players = playerRepository.findByBoardId(board.getId());
        int turn = board.getCurrentTurn();
        List<Player> humansAlive = players.stream()
                .filter(candidate -> !candidate.isComputer() && !candidate.isEliminated())
                .toList();
        long humansEnded = humansAlive.stream()
                .filter(candidate -> candidate.hasEndedTurn(turn))
                .count();
        return new TurnStatusDto(turn, board.isAutoResolve(),
                player != null && player.hasEndedTurn(turn),
                humansAlive.size(), humansEnded,
                turnLock.isLocked(board.getId()), board.isFinished());
    }
}
