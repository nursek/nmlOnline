package com.mg.nmlonline.config;

import com.mg.nmlonline.domain.model.board.Board;
import com.mg.nmlonline.domain.model.player.Player;
import com.mg.nmlonline.infrastructure.repository.BoardRepository;
import com.mg.nmlonline.infrastructure.repository.PlayerRepository;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TurnEndedFilterTest {

    private final BoardRepository boardRepository = mock(BoardRepository.class);
    private final PlayerRepository playerRepository = mock(PlayerRepository.class);
    private final TurnEndedFilter filter = new TurnEndedFilter(boardRepository, playerRepository);

    private record Result(MockHttpServletResponse response, MockFilterChain chain) {
    }

    private Result perform(String method, String uri, Long userId, Long boardId) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        if (boardId != null) {
            request.setAttribute(BoardScopeFilter.BOARD_ID_ATTRIBUTE, boardId);
        }
        if (userId != null) {
            request.setAttribute("userId", userId);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        return new Result(response, chain);
    }

    private void assertBlocked(String method, String uri) throws Exception {
        Result result = perform(method, uri, 1L, 1L);
        assertEquals(409, result.response().getStatus());
        assertNull(result.chain().getRequest(), "La requête ne doit pas atteindre la chaîne");
    }

    private void assertPassed(String method, String uri, Long userId) throws Exception {
        Result result = perform(method, uri, userId, 1L);
        assertEquals(200, result.response().getStatus());
        assertNotNull(result.chain().getRequest(), "La requête doit atteindre la chaîne");
    }

    private Board board(boolean autoResolve, int currentTurn) {
        Board board = new Board();
        board.setId(1L);
        board.setAutoResolve(autoResolve);
        board.setCurrentTurn(currentTurn);
        return board;
    }

    private Player player(Integer turnReadyTurn) {
        Player player = new Player("Joueur");
        player.setTurnReadyTurn(turnReadyTurn);
        return player;
    }

    @Test
    void blocksMutationsAfterThePlayersTurnIsEnded() throws Exception {
        Board board = board(true, 1);
        when(boardRepository.findById(1L)).thenReturn(Optional.of(board));
        when(playerRepository.findByUserIdAndBoardId(1L, 1L))
                .thenReturn(Optional.of(player(1)));

        assertBlocked("POST", "/api/players/equipment/buy");
        assertBlocked("PUT", "/api/units/1/equipment");
        assertBlocked("PATCH", "/api/players/me");
        assertBlocked("DELETE", "/api/exchanges/offers/5");
    }

    @Test
    void letsTurnEndAndExcludedPathsPass() throws Exception {
        Board board = board(true, 1);
        when(boardRepository.findById(1L)).thenReturn(Optional.of(board));
        when(playerRepository.findByUserIdAndBoardId(1L, 1L))
                .thenReturn(Optional.of(player(1)));

        assertPassed("POST", "/api/turn/end", 1L);
        assertPassed("POST", "/api/notifications/4/read", 1L);
        assertPassed("POST", "/api/admin/turn/resolve/start", 1L);
        assertPassed("POST", "/api/auth/refresh", 1L);
        assertPassed("PUT", "/api/profile/avatar", 1L);
        assertPassed("GET", "/api/players/me", 1L);
        assertPassed("POST", "/api/players/equipment/buy", null);
    }

    @Test
    void letsMutationsPassWhenTurnIsStillOpenOrAutoResolveIsOff() throws Exception {
        Board board = board(true, 1);
        when(boardRepository.findById(1L)).thenReturn(Optional.of(board));
        when(playerRepository.findByUserIdAndBoardId(1L, 1L))
                .thenReturn(Optional.of(player(null)));

        assertPassed("POST", "/api/players/equipment/buy", 1L);

        when(playerRepository.findByUserIdAndBoardId(1L, 1L))
                .thenReturn(Optional.of(player(1)));
        board.setAutoResolve(false);
        assertPassed("POST", "/api/players/equipment/buy", 1L);
    }

    @Test
    void letsMutationsPassOutsideARunningGameOrWhenBoardIsMissing() throws Exception {
        when(playerRepository.findByUserIdAndBoardId(1L, 1L))
                .thenReturn(Optional.of(player(1)));
        when(boardRepository.findById(1L)).thenReturn(Optional.empty());
        assertPassed("POST", "/api/players/equipment/buy", 1L);

        Board preparation = board(true, 0);
        when(boardRepository.findById(1L)).thenReturn(Optional.of(preparation));
        assertPassed("POST", "/api/players/equipment/buy", 1L);

        Board finished = board(true, 1);
        finished.setFinishedAt(Instant.now());
        when(boardRepository.findById(1L)).thenReturn(Optional.of(finished));
        assertPassed("POST", "/api/players/equipment/buy", 1L);

        Result noBoardId = perform("POST", "/api/players/equipment/buy", 1L, null);
        assertEquals(200, noBoardId.response().getStatus());
        assertNotNull(noBoardId.chain().getRequest());
    }
}
