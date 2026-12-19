package com.mg.nmlonline;

import com.mg.nmlonline.domain.model.user.User;
import com.mg.nmlonline.domain.service.UserService;
import com.mg.nmlonline.infrastructure.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EmbeddedPostgresTest
@Transactional
class UserServiceRefreshTokenTest {

    @Autowired
    private UserService userService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    @DisplayName("La rotation du refresh ne réécrit pas un mot de passe changé entre-temps")
    void refreshRotationKeepsConcurrentPasswordChange() {
        User user = new User();
        user.setUsername("refreshrotationprobe");
        user.setRole("USER");
        user.setPassword(userService.encodePassword("oldpass123"));
        userRepository.saveAndFlush(user);

        User snapshot = userRepository.findByUsername("refreshrotationprobe");
        entityManager.clear();

        userService.updatePassword(user.getId(), "oldpass123", "newpass456");
        userService.saveRefreshToken(snapshot, "probe-hash", "probe-jti",
                System.currentTimeMillis() + 60_000);
        entityManager.flush();
        entityManager.clear();

        User reloaded = userRepository.findById(user.getId()).orElseThrow();
        assertTrue(userService.checkAndUpgradePassword(reloaded, "newpass456"),
                "Le nouveau mot de passe doit survivre à la rotation");
        assertFalse(userService.checkAndUpgradePassword(reloaded, "oldpass123"),
                "L'ancien mot de passe ne doit pas être restauré");
        assertEquals("probe-jti", reloaded.getRefreshTokenJti());
    }
}
