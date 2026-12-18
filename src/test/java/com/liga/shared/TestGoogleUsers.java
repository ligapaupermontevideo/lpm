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
        return googleUser(accountId, name, email, false);
    }

    /** As {@link #googleUser(String, String, String)}, with Google vouching for the email or not. */
    public static OidcUser googleUser(String accountId, String name, String email, boolean emailVerified) {
        OidcIdToken token = OidcIdToken.withTokenValue("test-token")
                .subject(accountId)
                .claim("name", name)
                .claim("email", email)
                .claim("email_verified", emailVerified)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
        return new DefaultOidcUser(List.of(), token);
    }
}
