package com.moneytransfer.support;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

/**
 * Stands in for Keycloak: issues properly signed tokens in the same format. The application fetches the public key
 * from the JWKS endpoint in WireMock, so signature, expiry, issuer and audience checks are real in the tests.
 */
public final class TestTokens {

    public static final String ISSUER = "http://issuer.test/realms/bank";

    private static final RSAKey KEY = newKey();

    private TestTokens() {
    }

    static String jwks() {
        return new JWKSet(KEY.toPublicJWK()).toString();
    }

    public static String customer(String subject) {
        return token(subject, "CUSTOMER", claims -> { });
    }

    public static String operation() {
        return token("operator", "OPERATION", claims -> { });
    }

    public static String token(String subject, String role, Consumer<JWTClaimsSet.Builder> customizer) {
        return sign(subject, role, customizer, KEY);
    }

    /** A token that looks right but is signed with another key. */
    public static String forged(String subject) {
        return sign(subject, "CUSTOMER", claims -> { }, newKey());
    }

    private static String sign(String subject, String role, Consumer<JWTClaimsSet.Builder> customizer, RSAKey key) {
        Instant now = Instant.now();
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .audience("transfer-api")
                .subject(subject)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(300)))
                .claim("realm_access", Map.of("roles", List.of(role)));
        customizer.accept(claims);
        try {
            SignedJWT jwt = new SignedJWT(
                    new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test-key").build(), claims.build());
            jwt.sign(new RSASSASigner(key));
            return jwt.serialize();
        } catch (JOSEException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static RSAKey newKey() {
        try {
            return new RSAKeyGenerator(2048).keyID("test-key").generate();
        } catch (JOSEException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
