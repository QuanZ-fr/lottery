package com.lottery.interfaces.web;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Map;

/** HS256 bearer tokens signed with the test secret, as an identity provider would issue them. */
public final class TestTokens {

    public static final String SECRET = "test-secret-test-secret-test-secret!";

    private TestTokens() {}

    public static String user(String subject) {
        return sign(new JWTClaimsSet.Builder().subject(subject));
    }

    /** Roles in a top-level {@code roles} claim. */
    public static String withRoles(String subject, String... roles) {
        return sign(new JWTClaimsSet.Builder().subject(subject).claim("roles", List.of(roles)));
    }

    /** Roles where Keycloak puts them. */
    public static String keycloak(String subject, String... roles) {
        return sign(new JWTClaimsSet.Builder().subject(subject).claim("realm_access", Map.of("roles", List.of(roles))));
    }

    private static String sign(JWTClaimsSet.Builder claims) {
        try {
            SignedJWT jwt = new SignedJWT(
                    new JWSHeader(JWSAlgorithm.HS256),
                    claims.expirationTime(new Date(System.currentTimeMillis() + 60_000))
                            .build());
            jwt.sign(new MACSigner(SECRET.getBytes(StandardCharsets.UTF_8)));
            return "Bearer " + jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }
}
