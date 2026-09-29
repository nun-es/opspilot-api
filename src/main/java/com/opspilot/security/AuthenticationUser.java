package com.opspilot.security;

import com.opspilot.enums.UserStatus;
import com.opspilot.model.User;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

public class AuthenticationUser implements UserDetails {

    private final User user;
    private final List<GrantedAuthority> authorities;

    public AuthenticationUser(
            User user,
            Collection<? extends GrantedAuthority> authorities
    ) {
        this.user = user;
        this.authorities = List.copyOf(authorities);
    }

    public User getUser() {
        return user;
    }

    @Override
    public String getUsername() {
        return user.getEmail();
    }

    @Override
    public String getPassword() {
        return user.getPasswordHash();
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return user.getStatus() != UserStatus.BLOCKED;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return user.getStatus() != UserStatus.INACTIVE;
    }
}
