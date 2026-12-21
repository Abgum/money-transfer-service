package com.moneytransfer.security;

import java.util.Set;
import java.util.TreeSet;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

/** The user making the request. Services depend on this, not on Spring Security, which keeps them easy to test. */
public record CurrentUser(String subject, Set<String> roles) {

    public static final String ROLE_CUSTOMER = "ROLE_CUSTOMER";
    public static final String ROLE_OPERATION = "ROLE_OPERATION";

    public static CurrentUser from(Authentication authentication) {
        Set<String> roles = new TreeSet<>();
        for (GrantedAuthority authority : authentication.getAuthorities()) {
            roles.add(authority.getAuthority());
        }
        // For a JwtAuthenticationToken, getName() is the token's "sub" claim.
        return new CurrentUser(authentication.getName(), roles);
    }

    public boolean isOperation() {
        return roles.contains(ROLE_OPERATION);
    }
}
