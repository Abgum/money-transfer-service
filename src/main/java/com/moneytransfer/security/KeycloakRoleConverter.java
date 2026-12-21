package com.moneytransfer.security;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Keycloak puts roles under "realm_access.roles", while Spring looks at "scope" by default.
 * Only the roles we know are taken; Keycloak's internal ones are ignored.
 */
class KeycloakRoleConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    private static final Set<String> KNOWN_ROLES = Set.of(CurrentUser.ROLE_CUSTOMER, CurrentUser.ROLE_OPERATION);

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        if (realmAccess == null || !(realmAccess.get("roles") instanceof Collection<?> roles)) {
            return List.of();
        }
        return roles.stream()
                .map(role -> "ROLE_" + role)
                .filter(KNOWN_ROLES::contains)
                .<GrantedAuthority>map(SimpleGrantedAuthority::new)
                .toList();
    }
}
