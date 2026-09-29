package com.opspilot.config.jwt;

import com.opspilot.config.AuthenticationUser;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtUserAuthenticationConverterTest {

    @Test
    void shouldUseAuthenticationUserAsAuthenticatedPrincipal() {
        User user = new User(
                new Tenant("OpsPilot", "opspilot"),
                "User",
                "user@opspilot.com",
                "password-hash"
        );
        AuthenticationUser authenticationUser = new AuthenticationUser(
                user,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
        );
        UserDetailsService userDetailsService = username -> {
            assertEquals(user.getEmail(), username);
            return authenticationUser;
        };
        JwtUserAuthenticationConverter converter =
                new JwtUserAuthenticationConverter(userDetailsService);
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject(user.getEmail())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();

        AbstractAuthenticationToken authentication = converter.convert(jwt);

        assertSame(authenticationUser, authentication.getPrincipal());
        assertSame(jwt, authentication.getCredentials());
        assertEquals(authenticationUser.getAuthorities(), authentication.getAuthorities());
        assertTrue(authentication.isAuthenticated());
    }
}
