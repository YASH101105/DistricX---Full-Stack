package com.districtx.auth;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.*;
import com.nimbusds.jwt.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Instant;
import java.util.*;

@Component
public class Tokens {
    public record Identity(UUID user, UUID session) {}
    private final byte[] key;
    Tokens(@Value("${districtx.auth.key}") String encoded) {
        key = Base64.getDecoder().decode(encoded);
        if (key.length < 32) throw new IllegalArgumentException("AUTH_KEY requires 32 random bytes");
    }

    String issue(Identity who, String purpose, Instant expires) {
        var claims = new JWTClaimsSet.Builder().issuer("districtx").audience("districtx-" + purpose)
            .subject(who.user().toString()).claim("sid", who.session().toString())
            .jwtID(UUID.randomUUID().toString()).issueTime(new Date()).expirationTime(Date.from(expires)).build();
        var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        try {
            jwt.sign(new MACSigner(key));
            return jwt.serialize();
        } catch (JOSEException failure) {
            throw new IllegalStateException(failure);
        }
    }

    Optional<Identity> verify(String raw, String purpose) {
        if (raw == null || raw.length() > 4096) return Optional.empty();
        try {
            var jwt = SignedJWT.parse(raw);
            if (!JWSAlgorithm.HS256.equals(jwt.getHeader().getAlgorithm()) || !jwt.verify(new MACVerifier(key)))
                return Optional.empty();
            var claims = jwt.getJWTClaimsSet();
            if (!"districtx".equals(claims.getIssuer()) || !claims.getAudience().equals(List.of("districtx-" + purpose))
                    || !claims.getExpirationTime().after(new Date())) return Optional.empty();
            return Optional.of(new Identity(UUID.fromString(claims.getSubject()), UUID.fromString(claims.getStringClaim("sid"))));
        } catch (Exception invalid) {
            return Optional.empty();
        }
    }

    static String digest(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
