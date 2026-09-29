package com.opspilot.config;

import com.opspilot.enums.UserStatus;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthenticationUserTest {

    @Test
    void shouldAuthenticateByEmailAndUseAuthenticationUserAsPrincipal() {
        SecurityConfig securityConfig = new SecurityConfig();
        PasswordEncoder passwordEncoder = securityConfig.passwordEncoder();
        User user = new User(
                new Tenant("OpsPilot", "opspilot"),
                "User",
                "user@opspilot.com",
                passwordEncoder.encode("password")
        );
        AuthenticationUser authenticationUser = new AuthenticationUser(
                user,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
        );
        AuthenticationManager authenticationManager = securityConfig.authenticationManager(
                username -> authenticationUser,
                passwordEncoder
        );

        Authentication authentication = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(
                        user.getEmail(),
                        "password"
                )
        );

        assertSame(authenticationUser, authentication.getPrincipal());
        assertTrue(authentication.getAuthorities().containsAll(authenticationUser.getAuthorities()));
        assertTrue(authentication.isAuthenticated());
    }

    @Test
    void shouldExposeDomainUserAndAuthorities() {
        User user = activeUser();
        List<SimpleGrantedAuthority> authorities =
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"));

        AuthenticationUser authenticationUser = new AuthenticationUser(
                user,
                List.copyOf(authorities)
        );

        assertSame(user, authenticationUser.getUser());
        assertEquals(user.getEmail(), authenticationUser.getUsername());
        assertEquals(user.getPasswordHash(), authenticationUser.getPassword());
        assertTrue(authenticationUser.getAuthorities().containsAll(authorities));
        assertTrue(authenticationUser.isAccountNonExpired());
        assertTrue(authenticationUser.isAccountNonLocked());
        assertTrue(authenticationUser.isCredentialsNonExpired());
        assertTrue(authenticationUser.isEnabled());
    }

    @Test
    void shouldLockBlockedUser() {
        User user = activeUser();
        user.block();

        AuthenticationUser authenticationUser = new AuthenticationUser(user, List.of());

        assertFalse(authenticationUser.isAccountNonLocked());
        assertTrue(authenticationUser.isEnabled());
    }

    @Test
    void shouldDisableInactiveUser() {
        User user = activeUser();
        ReflectionTestUtils.setField(user, "status", UserStatus.INACTIVE);

        AuthenticationUser authenticationUser = new AuthenticationUser(user, List.of());

        assertTrue(authenticationUser.isAccountNonLocked());
        assertFalse(authenticationUser.isEnabled());
    }

    private User activeUser() {
        return new User(
                new Tenant("OpsPilot", "opspilot"),
                "User",
                "user@opspilot.com",
                "password-hash"
        );
    }
}
