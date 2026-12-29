package com.fung.fungry.Configuration;

import com.fung.fungry.Model.User;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

public class UserPrincipal implements UserDetails {

    private final User user;

    public UserPrincipal(User user) {
        this.user = user;
    }

    public User getUser() {
        return user;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()));
    }

    @Override
    public String getPassword() {
        return user.getUserPasswordHash();
    }

    @Override
    public String getUsername() {
        return user.getUserMail();
    }

    @Override
    public boolean isAccountNonExpired() { return true; }

    @Override
    public boolean isAccountNonLocked() { return true; }

    @Override
    public boolean isCredentialsNonExpired() { return true; }

    @Override
    public boolean isEnabled() {
        return Boolean.TRUE.equals(user.getIsActive());
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof UserPrincipal that)) return false;
        if (user.getUserId() != null && that.user.getUserId() != null) {
            return Objects.equals(user.getUserId(), that.user.getUserId());
        }
        return Objects.equals(user.getUserMail(), that.user.getUserMail());
    }

    @Override
    public int hashCode() {
        return user.getUserId() != null
                ? Objects.hash(user.getUserId())
                : Objects.hash(user.getUserMail());
    }
}