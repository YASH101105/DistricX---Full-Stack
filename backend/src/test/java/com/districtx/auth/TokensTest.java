package com.districtx.auth;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TokensTest {
    private Tokens issuer() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return new Tokens(Base64.getEncoder().encodeToString(bytes));
    }

    @Test void accessAndRefreshHaveDistinctAudiences() {
        var issuer = issuer();
        var owner = new Tokens.Identity(UUID.randomUUID(), UUID.randomUUID());
        var access = issuer.issue(owner, "access", Instant.now().plusSeconds(60));
        assertEquals(owner, issuer.verify(access,"access").orElseThrow());
        assertTrue(issuer.verify(access,"refresh").isEmpty());
        assertTrue(issuer().verify(access,"access").isEmpty());
    }

    @Test void expiredAndMalformedTokensFailClosed() {
        var issuer = issuer();
        var owner = new Tokens.Identity(UUID.randomUUID(), UUID.randomUUID());
        var expired = issuer.issue(owner,"access",Instant.now().minusSeconds(5));
        assertTrue(issuer.verify(expired,"access").isEmpty());
        assertTrue(issuer.verify("invalid","access").isEmpty());
        assertTrue(issuer.verify(null,"access").isEmpty());
    }
}
