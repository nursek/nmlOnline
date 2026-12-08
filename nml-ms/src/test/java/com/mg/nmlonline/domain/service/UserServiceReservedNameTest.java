package com.mg.nmlonline.domain.service;

import com.mg.nmlonline.domain.model.user.User;
import com.mg.nmlonline.infrastructure.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Pseudo du bootstrap admin réservé")
class UserServiceReservedNameTest {

    @Mock
    private UserRepository userRepo;

    @Mock
    private PasswordEncoder encoder;

    @Mock
    private JwtService jwtService;

    private UserService service() {
        return new UserService(userRepo, encoder, jwtService, "pepper");
    }

    @Test
    @DisplayName("le compte admin ne peut pas libérer son pseudo")
    void adminCannotRenameAway() {
        User admin = user("admin");
        when(userRepo.findById(1L)).thenReturn(Optional.of(admin));

        assertThrows(IllegalArgumentException.class,
                () -> service().updateUsername(1L, "autre-pseudo"));
    }

    @Test
    @DisplayName("un autre compte ne peut pas prendre le pseudo admin")
    void otherAccountCannotTakeAdminName() {
        User user = user("joueur");
        when(userRepo.findById(1L)).thenReturn(Optional.of(user));

        assertThrows(IllegalArgumentException.class,
                () -> service().updateUsername(1L, "admin"));
    }

    @Test
    void onlyExactBootstrapNameIsReserved() {
        assertTrue(service().isReservedUsername("admin"));
        assertFalse(service().isReservedUsername("Admin"));
        assertFalse(service().isReservedUsername(null));
    }

    private static User user(String username) {
        User user = new User();
        user.setId(1L);
        user.setUsername(username);
        user.setRole("USER");
        return user;
    }
}
