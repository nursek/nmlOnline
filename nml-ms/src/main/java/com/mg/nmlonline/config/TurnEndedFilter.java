package com.mg.nmlonline.config;

import com.mg.nmlonline.domain.model.board.Board;
import com.mg.nmlonline.domain.model.player.Player;
import com.mg.nmlonline.infrastructure.repository.BoardRepository;
import com.mg.nmlonline.infrastructure.repository.PlayerRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class TurnEndedFilter extends OncePerRequestFilter {

    private final BoardRepository boardRepository;
    private final PlayerRepository playerRepository;

    public TurnEndedFilter(BoardRepository boardRepository, PlayerRepository playerRepository) {
        this.boardRepository = boardRepository;
        this.playerRepository = playerRepository;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        Object userId = request.getAttribute("userId");
        Object boardId = request.getAttribute(BoardScopeFilter.BOARD_ID_ATTRIBUTE);
        if (!(userId instanceof Long id) || !(boardId instanceof Long boardKey)
                || !isMutation(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }
        String path = RequestPaths.decoded(request);
        if (!path.startsWith("/api/") || path.startsWith("/api/admin/")
                || path.startsWith("/api/notifications/") || path.startsWith("/api/auth/")
                || path.startsWith("/api/profile/") || path.startsWith("/api/turn/")
                || path.equals("/api/login") || path.equals("/api/register")
                || path.equals("/api/instances")) {
            filterChain.doFilter(request, response);
            return;
        }
        Board board = boardRepository.findById(boardKey).orElse(null);
        if (board == null || !board.isAutoResolve() || board.isPreparation() || board.isFinished()) {
            filterChain.doFilter(request, response);
            return;
        }
        Player player = playerRepository.findByUserIdAndBoardId(id, boardKey).orElse(null);
        if (player != null && player.hasEndedTurn(board.getCurrentTurn())) {
            response.setStatus(HttpStatus.CONFLICT.value());
            response.setContentType("application/problem+json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"status\":409,\"title\":\"Conflict\","
                    + "\"detail\":\"Tour terminé — attendez la résolution automatique.\"}");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private static boolean isMutation(String method) {
        return "POST".equals(method) || "PUT".equals(method)
                || "PATCH".equals(method) || "DELETE".equals(method);
    }
}
