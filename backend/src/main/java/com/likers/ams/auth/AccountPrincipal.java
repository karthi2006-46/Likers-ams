package com.likers.ams.auth;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

public final class AccountPrincipal implements UserDetails, Serializable {
    @Serial
    private static final long serialVersionUID = 1L;
    public static final String PASSWORD_CHANGE_REQUIRED = "PASSWORD_CHANGE_REQUIRED";

    private final Long employeeId;
    private final String loginId;
    private final String displayName;
    private final EmployeeRole role;
    private final boolean mustChangePassword;

    public AccountPrincipal(
            Long employeeId,
            String loginId,
            String displayName,
            EmployeeRole role,
            boolean mustChangePassword
    ) {
        this.employeeId = employeeId;
        this.loginId = loginId;
        this.displayName = displayName;
        this.role = role;
        this.mustChangePassword = mustChangePassword;
    }

    public Long getEmployeeId() {
        return employeeId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public EmployeeRole getRole() {
        return role;
    }

    public boolean mustChangePassword() {
        return mustChangePassword;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_" + role.name()));
        if (mustChangePassword) {
            authorities.add(new SimpleGrantedAuthority(PASSWORD_CHANGE_REQUIRED));
        }
        return List.copyOf(authorities);
    }

    @Override
    public String getPassword() {
        return "";
    }

    @Override
    public String getUsername() {
        return loginId;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof AccountPrincipal principal
                && Objects.equals(employeeId, principal.employeeId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(employeeId);
    }
}
