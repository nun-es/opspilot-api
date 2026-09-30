package com.opspilot.security;

import com.opspilot.enums.RoleName;
import com.opspilot.enums.UserStatus;
import com.opspilot.model.Role;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import com.opspilot.model.UserRole;
import com.opspilot.repository.UserRepository;
import com.opspilot.repository.UserRoleRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CustomUserDetailsServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private UserRoleRepository userRoleRepository;
    @InjectMocks
    private CustomUserDetailsService userDetailsService;

    @Test
    void shouldNormalizeEmailAndLoadDomainUserWithRoleAuthorities() {
        User user = activeUser();
        UserRole admin = userRole(user, RoleName.ADMIN);
        UserRole agent = userRole(user, RoleName.AGENT);
        when(userRepository.findByEmailIgnoreCase("user@opspilot.com"))
                .thenReturn(Optional.of(user));
        when(userRoleRepository.findByUser(user)).thenReturn(List.of(admin, agent));

        AuthenticationUser details = userDetailsService.loadUserByUsername(" USER@OpsPilot.COM ");

        assertSame(user, details.getUser());
        assertEquals("user@opspilot.com", details.getUsername());
        assertEquals(List.of("ROLE_ADMIN", "ROLE_AGENT"), details.getAuthorities().stream()
                .map(authority -> authority.getAuthority())
                .toList());
    }

    @Test
    void shouldThrowWhenUserDoesNotExist() {
        when(userRepository.findByEmailIgnoreCase("missing@opspilot.com"))
                .thenReturn(Optional.empty());

        UsernameNotFoundException exception = assertThrows(
                UsernameNotFoundException.class,
                () -> userDetailsService.loadUserByUsername("missing@opspilot.com")
        );

        assertEquals("User not found", exception.getMessage());
        verifyNoInteractions(userRoleRepository);
    }

    private User activeUser() {
        return new User(
                new Tenant("OpsPilot", "opspilot"),
                "User",
                "user@opspilot.com",
                "password-hash",
                UserStatus.ACTIVE
        );
    }

    private UserRole userRole(User user, RoleName roleName) {
        Role role = mock(Role.class, roleName.name());
        when(role.getName()).thenReturn(roleName);
        UserRole userRole = mock(UserRole.class, roleName.name() + " assignment");
        when(userRole.getRole()).thenReturn(role);
        return userRole;
    }
}
