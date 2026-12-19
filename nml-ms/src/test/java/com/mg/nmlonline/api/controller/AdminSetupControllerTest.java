package com.mg.nmlonline.api.controller;

import com.mg.nmlonline.config.BoardScopeFilter;
import com.mg.nmlonline.domain.service.AutoTurnService;
import com.mg.nmlonline.domain.service.GameSetupService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class AdminSetupControllerTest {

    @Test
    void startingAGameTriggersAutomaticResolutionWhenApplicable() {
        GameSetupService gameSetupService = mock(GameSetupService.class);
        AutoTurnService autoTurnService = mock(AutoTurnService.class);
        AdminSetupController controller = new AdminSetupController(gameSetupService, autoTurnService);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(BoardScopeFilter.BOARD_ID_ATTRIBUTE, 42L);

        controller.startGame(request);

        verify(gameSetupService).startGame(42L);
        verify(autoTurnService).resolveIfReady(42L);
    }
}
