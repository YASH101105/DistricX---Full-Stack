package com.districtx.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class GoogleIdentity {
    private final String client;
    private final NimbusJwtDecoder decoder;
    GoogleIdentity(@Value("${districtx.auth.google-client}") String client) {
        this.client=client;
        decoder= NimbusJwtDecoder.withJwkSetUri("https://www.googleapis.com/oauth2/v3/certs").build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer("https://accounts.google.com"));
    }
    Jwt verify(String raw) {
        if(client.isBlank()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        try {
            Jwt jwt=decoder.decode(raw);
            String email=jwt.getClaimAsString("email");
            if(jwt.getExpiresAt()==null || jwt.getSubject()==null || !jwt.getAudience().contains(client)
                || !Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified")) || email==null
                || (!email.endsWith("@gmail.com") && jwt.getClaimAsString("hd")==null)) throw Accounts.denied();
            return jwt;
        } catch (JwtException ex) { throw Accounts.denied(); }
    }
}
