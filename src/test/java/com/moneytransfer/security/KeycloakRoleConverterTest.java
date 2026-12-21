package com.moneytransfer.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

class KeycloakRoleConverterTest {

    private final KeycloakRoleConverter converter = new KeycloakRoleConverter();

    @Test
    void takesOnlyKnownRealmRoles() {
        Jwt jwt = jwt().claim("realm_access", Map.of("roles", List.of("CUSTOMER", "offline_access"))).build();

        assertThat(converter.convert(jwt)).extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_CUSTOMER");
    }

    @Test
    void tokenWithoutRolesHasNoAuthority() {
        assertThat(converter.convert(jwt().build())).isEmpty();
    }

    private static Jwt.Builder jwt() {
        return Jwt.withTokenValue("token").header("alg", "RS256").subject("subject");
    }
}
