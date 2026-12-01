package com.example.depres.util;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SecretRedactorTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "https://user:password@repo.example.com/maven/g/A/1.0",
            "http://alice:s3cr3t@10.0.0.1:8081/repo",
            "https://ci-token:token123@host/path",
            "repo address user:hunter2@git.example.org/x.git"
    })
    void credentialsAreRedacted(String text) {
        String redacted = SecretRedactor.redact(text);
        assertFalse(redacted.contains("password"), "密码不得出现: " + redacted);
        assertFalse(redacted.contains("s3cr3t"), "密码不得出现: " + redacted);
        assertFalse(redacted.contains("hunter2"), "密码不得出现: " + redacted);
        assertFalse(redacted.contains("user:password"), "完整凭据形式不得出现: " + redacted);
        assertFalse(SecretRedactor.containsCredential(redacted),
                "脱敏后不应再含凭据: " + redacted);
        assertTrue(redacted.contains("@"), "主机与 @ 应保留以便定位仓库: " + redacted);
    }

    @Test
    void redactionKeepsHostAndPath() {
        String redacted = SecretRedactor.redact("https://alice:secret@repo.example/maven/g/A/1.0");
        assertTrue(redacted.startsWith("https://***@repo.example/maven/g/A/1.0"), redacted);
        assertFalse(redacted.contains("alice"));
        assertFalse(redacted.contains("secret"));
    }

    @Test
    void ordinaryCoordinatesAndNullAreUntouched() {
        assertEquals("g:A:1.0", SecretRedactor.redact("g:A:1.0"));
        assertEquals("", SecretRedactor.redact(""));
        assertEquals(null, SecretRedactor.redact(null));
        assertDoesNotThrow(() -> SecretRedactor.redact("no credentials here"));
        assertFalse(SecretRedactor.containsCredential("g:A:1.0"));
        assertFalse(SecretRedactor.containsCredential(null));
    }

    @Test
    void messageWithEmbeddedUrlInExceptionStyleIsRedacted() {
        String upstream = "GET failed: https://deploy:Pa$$w0rd@repo.internal/artifacts/C/2.0";
        String safe = SecretRedactor.redact(upstream);
        assertFalse(safe.contains("Pa$$w0rd"));
        assertTrue(safe.contains("repo.internal/artifacts/C/2.0"));
    }
}
