package com.opspilot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Settings of the access tokens issued by the API.
 *
 * <p>Tokens are signed with HS256 using {@code secret}. The secret comes from
 * configuration, so tokens stay valid across restarts and every replica
 * accepts tokens issued by the others.
 */
@ConfigurationProperties(prefix = "app.security.jwt")
public record JwtProperties(String secret, String issuer, Duration ttl) {

    /** HS256 needs a key at least as long as the hash output (256 bits). */
    static final int MIN_SECRET_BYTES = 32;

    public JwtProperties {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalArgumentException(
                    "app.security.jwt.secret (OPSPILOT_JWT_SECRET) must have at least "
                            + MIN_SECRET_BYTES + " bytes");
        }
        if (issuer == null || issuer.isBlank()) {
            throw new IllegalArgumentException("app.security.jwt.issuer must not be blank");
        }
        if (ttl == null || ttl.isNegative() || ttl.isZero()) {
            throw new IllegalArgumentException("app.security.jwt.ttl must be positive");
        }
    }
}
