package com.opspilot.config;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtConfigTest {

    private static final String SECRET = "test-only-jwt-secret-with-at-least-32-bytes";

    @Test
    void tokenIssuedBeforeRestartIsAcceptedAfterRestart() {
        JwtProperties properties = properties(SECRET);
        String token = new JwtConfig().jwtEncoder(properties)
                .encode(JwtEncoderParameters.from(claims()))
                .getTokenValue();

        // A new configuration instance simulates a restart or another replica.
        Jwt decoded = new JwtConfig().jwtDecoder(properties).decode(token);

        assertEquals("user-1", decoded.getSubject());
    }

    @Test
    void rejectsTokenSignedWithAnotherSecret() {
        String token = new JwtConfig().jwtEncoder(properties("another-secret-that-also-has-32-bytes!!"))
                .encode(JwtEncoderParameters.from(claims()))
                .getTokenValue();

        assertThrows(JwtException.class, () -> new JwtConfig().jwtDecoder(properties(SECRET)).decode(token));
    }

    @Test
    void requiresSecretWithAtLeast32Bytes() {
        assertThrows(IllegalArgumentException.class, () -> properties("too-short"));
        assertThrows(IllegalArgumentException.class, () -> properties(""));
        assertThrows(IllegalArgumentException.class, () -> properties(null));
    }

    @Test
    void requiresPositiveTtl() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new JwtProperties(SECRET, "opspilot", Duration.ZERO)
        );
    }

    private JwtProperties properties(String secret) {
        return new JwtProperties(secret, "opspilot", Duration.ofHours(1));
    }

    private JwtClaimsSet claims() {
        Instant now = Instant.now();
        return JwtClaimsSet.builder()
                .issuer("opspilot")
                .subject("user-1")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(60))
                .build();
    }
}
