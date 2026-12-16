package com.liga.shared;

import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

import java.time.Instant;
import java.util.List;

/** A visitor signed in with Google, as controllers receive one, for unit tests. */
public final class TestGoogleUsers {

    private TestGoogleUsers() {
    }

    public static OidcUser googleUser(String accountId, String name, String email) {
        OidcIdToken token = OidcIdToken.withTokenValue("test-token")
                .subject(accountId)
                .claim("name", name)
                .claim("email", email)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
        return new DefaultOidcUser(List.of(), token);
    }
}
