package com.mg.nmlonline.config;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtSecretValidatorTest {

    @Test
    void rejectsPublishedSecretsAndAcceptsRandomOnes() {
        assertThrows(IllegalArgumentException.class, () -> new JwtSecretValidator(
                "dev-only-secret-key-at-least-32-characters-long-do-not-use-in-prod",
                "dev-only-pepper-secret-at-least-16-characters"));
        assertThrows(IllegalArgumentException.class, () -> new JwtSecretValidator(
                "test-secret-key-for-ci-at-least-32-chars-long",
                "test-pepper-value-for-ci-tests-only"));
        assertDoesNotThrow(() -> new JwtSecretValidator(
                UUID.randomUUID() + "-" + UUID.randomUUID(),
                UUID.randomUUID().toString()));
    }

    @Test
    void rejectsPublishedHistoricalDefaultsAndReadmeExamples() {
        List<String> publishedSecrets = List.of(
                "default-secret-key-very-long-for-hmac-sha256-change-in-prod",
                "votre-cle-secrete-jwt-tres-longue-minimum-32-caracteres",
                "votre-cle-secrete-jwt-tres-longue-minimum-32-caracteres-pour-hs256",
                "votre-cle-secrete-jwt-tres-longue-minimum-32-caracteres-pour-hs512",
                "secret-key-very-long-for-hmac-sha256-1234567890");
        List<String> publishedPeppers = List.of(
                "default-pepper-secret-change-in-production",
                "votre-pepper-secret-pour-hash-refresh-token-change-in-prod",
                "your-16+-char-production-pepper");

        for (String secret : publishedSecrets) {
            assertThrows(IllegalArgumentException.class,
                    () -> new JwtSecretValidator(secret, UUID.randomUUID().toString()),
                    "Le secret publié doit être refusé : " + secret);
        }
        for (String pepper : publishedPeppers) {
            assertThrows(IllegalArgumentException.class,
                    () -> new JwtSecretValidator(
                            UUID.randomUUID() + "-" + UUID.randomUUID(), pepper),
                    "Le pepper publié doit être refusé : " + pepper);
        }
    }
}
