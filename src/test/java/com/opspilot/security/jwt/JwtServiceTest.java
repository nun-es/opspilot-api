package com.opspilot.security.jwt;

import com.opspilot.config.JwtConfig;
import com.opspilot.config.JwtProperties;
import com.opspilot.enums.UserStatus;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import com.opspilot.security.AuthenticationUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    private JwtEncoder encoder;
    private JwtDecoder decoder;
    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        JwtProperties properties = new JwtProperties(
                "test-only-jwt-secret-with-at-least-32-bytes",
                "opspilot",
                Duration.ofHours(1)
        );
        JwtConfig config = new JwtConfig();
        encoder = config.jwtEncoder(properties);
        decoder = config.jwtDecoder(properties);
        jwtService = new JwtService(encoder, properties);
    }

    @Test
    void shouldGenerateSignedTokenWithIdentityTenantRolesAndOneHourLifetime() {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        User user = user(userId, tenantId);
        AuthenticationUser principal = new AuthenticationUser(user, List.of());
        UsernamePasswordAuthenticationToken authentication = UsernamePasswordAuthenticationToken.authenticated(
                principal,
                null,
                List.of(
                        new SimpleGrantedAuthority("ROLE_ADMIN"),
                        new SimpleGrantedAuthority("ROLE_AGENT"),
                        new SimpleGrantedAuthority("SCOPE_internal")
                )
        );

        String token = jwtService.generateToken(authentication);
        Jwt jwt = decoder.decode(token);

        assertEquals("opspilot", jwt.getClaimAsString("iss"));
        assertEquals(userId.toString(), jwt.getSubject());
        assertEquals(tenantId.toString(), jwt.getClaimAsString("tenantId"));
        assertEquals(List.of("ADMIN", "AGENT"), jwt.getClaimAsStringList("roles"));
        assertNotNull(jwt.getIssuedAt());
        assertNotNull(jwt.getExpiresAt());
        assertEquals(Duration.ofHours(1), Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt()));
    }

    @Test
    void shouldRejectTokenWithTamperedSignature() {
        User user = user(UUID.randomUUID(), UUID.randomUUID());
        AuthenticationUser principal = new AuthenticationUser(user, List.of());
        String token = jwtService.generateToken(UsernamePasswordAuthenticationToken.authenticated(
                principal,
                null,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
        ));
        int signatureStart = token.lastIndexOf('.') + 1;
        char replacement = token.charAt(signatureStart) == 'A' ? 'B' : 'A';
        String tampered = token.substring(0, signatureStart)
                + replacement
                + token.substring(signatureStart + 1);

        assertThrows(JwtException.class, () -> decoder.decode(tampered));
    }

    @Test
    void shouldRejectExpiredSignedToken() {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("opspilot")
                .subject(UUID.randomUUID().toString())
                .issuedAt(now.minusSeconds(120))
                .expiresAt(now.minusSeconds(60))
                .claim("tenantId", UUID.randomUUID().toString())
                .claim("roles", List.of("ADMIN"))
                .build();
        String expired = encoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();

        assertThrows(JwtException.class, () -> decoder.decode(expired));
    }

    @Test
    void shouldRejectTokenFromAnotherIssuer() {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("someone-else")
                .subject(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(60))
                .claim("tenantId", UUID.randomUUID().toString())
                .claim("roles", List.of("ADMIN"))
                .build();
        String foreign = encoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();

        assertThrows(JwtException.class, () -> decoder.decode(foreign));
    }

    @Test
    void shouldRejectUnexpectedPrincipalType() {
        UsernamePasswordAuthenticationToken authentication = UsernamePasswordAuthenticationToken.authenticated(
                "not-an-authentication-user",
                null,
                List.of()
        );

        assertThrows(ClassCastException.class, () -> jwtService.generateToken(authentication));
    }

    private User user(UUID userId, UUID tenantId) {
        Tenant tenant = new Tenant("OpsPilot", "opspilot");
        ReflectionTestUtils.setField(tenant, "id", tenantId);
        User user = new User(tenant, "Admin", "admin@opspilot.com", "hash", UserStatus.ACTIVE);
        ReflectionTestUtils.setField(user, "id", userId);
        return user;
    }
}
