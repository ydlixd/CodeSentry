package com.codesentry.service.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecurityKeyServiceTest {

    private static final String CONFIGURED_JWT = "jwt-secret-from-environment-0123456789abcdef";
    private static final String CONFIGURED_CREDENTIAL = "credential-key-from-environment-0123456789abcdef";

    @Test
    void configuredKeysTakePrecedence(@TempDir Path dir) {
        SecurityKeyService keys = new SecurityKeyService(CONFIGURED_JWT, CONFIGURED_CREDENTIAL, dir.toString());
        assertEquals(CONFIGURED_JWT, keys.jwtSecret());
        assertEquals(CONFIGURED_CREDENTIAL, keys.credentialKey());
        assertNotEquals(keys.jwtSecret(), keys.credentialKey());
    }

    @Test
    void generatedKeysArePersistedAndReloaded(@TempDir Path dir) {
        SecurityKeyService first = new SecurityKeyService("", "", dir.toString());
        SecurityKeyService second = new SecurityKeyService("", "", dir.toString());

        assertTrue(first.jwtSecret().length() >= 32);
        assertTrue(first.credentialKey().length() >= 32);
        assertEquals(first.jwtSecret(), second.jwtSecret());
        assertEquals(first.credentialKey(), second.credentialKey());
        assertTrue(dir.resolve("jwt-secret.key").toFile().isFile());
        assertTrue(dir.resolve("credential.key").toFile().isFile());
    }

    @Test
    void rejectsShortConfiguredKey(@TempDir Path dir) {
        assertThrows(IllegalStateException.class,
                () -> new SecurityKeyService("too-short", CONFIGURED_CREDENTIAL, dir.toString()));
        assertThrows(IllegalStateException.class,
                () -> new SecurityKeyService(CONFIGURED_JWT, "too-short", dir.toString()));
    }
}
