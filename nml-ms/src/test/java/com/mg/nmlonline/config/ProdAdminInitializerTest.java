package com.mg.nmlonline.config;

import com.mg.nmlonline.domain.model.user.User;
import com.mg.nmlonline.domain.service.UserService;
import com.mg.nmlonline.infrastructure.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Bootstrap prod — le compte admin ne suit pas un pseudo mutable")
class ProdAdminInitializerTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserService userService;

    private ProdAdminInitializer initializer() {
        return new ProdAdminInitializer(userRepository, userService, "new-password");
    }

    @Test
    @DisplayName("un compte non ADMIN nommé admin bloque le démarrage au lieu d'être promu")
    void refusesToPromoteNonAdminAccount() {
        User hijacker = new User();
        hijacker.setId(9L);
        hijacker.setUsername(UserService.BOOTSTRAP_ADMIN_USERNAME);
        hijacker.setRole("USER");
        when(userRepository.findByUsername(UserService.BOOTSTRAP_ADMIN_USERNAME)).thenReturn(hijacker);

        assertThrows(IllegalStateException.class, () -> initializer().init());

        verify(userRepository, never()).save(any(User.class));
        verify(userService, never()).encodePassword(any());
        verify(userService, never()).resetRefreshToken(any());
    }

    @Test
    @DisplayName("le reset de mot de passe du compte admin révoque aussi le refresh token")
    void resetRevokesRefreshToken() {
        User admin = new User();
        admin.setId(1L);
        admin.setUsername(UserService.BOOTSTRAP_ADMIN_USERNAME);
        admin.setRole("ADMIN");
        when(userRepository.findByUsername(UserService.BOOTSTRAP_ADMIN_USERNAME)).thenReturn(admin);
        when(userService.encodePassword("new-password")).thenReturn("hashed");

        initializer().init();

        assertEquals("hashed", admin.getPassword());
        verify(userRepository).save(admin);
        verify(userService).resetRefreshToken(admin);
    }
}
