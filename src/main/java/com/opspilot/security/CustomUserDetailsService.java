package com.opspilot.security;

import com.opspilot.model.User;
import com.opspilot.repository.UserRepository;
import com.opspilot.repository.UserRoleRepository;
import com.opspilot.util.EmailNormalizer;
import org.jspecify.annotations.NonNull;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;

    public CustomUserDetailsService(UserRepository userRepository, UserRoleRepository userRoleRepository) {
        this.userRepository = userRepository;
        this.userRoleRepository = userRoleRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public AuthenticationUser loadUserByUsername(@NonNull String email) throws UsernameNotFoundException {
        String normalizedEmail = EmailNormalizer.normalize(email);

        User user = userRepository.findByEmailIgnoreCase(normalizedEmail).orElseThrow(() -> new UsernameNotFoundException("User not found"));

        List<GrantedAuthority> authorities =
                userRoleRepository.findByUser(user)
                        .stream()
                        .<GrantedAuthority>map(userRole ->
                                new SimpleGrantedAuthority(
                                        "ROLE_" +
                                                userRole.getRole()
                                                        .getName()
                                                        .name()
                                )
                        )
                        .toList();

        return new AuthenticationUser(user, authorities);
    }
}
