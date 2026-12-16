package com.liga.shared;

import com.liga.auth.SiteUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

/**
 * Who is signing up for a date or reserving a deck, in one of two modes:
 * <ul>
 *   <li><b>Guest</b> — not signed in: typed their full name and cédula
 *       (already normalized here, see {@link CedulaValidator#normalize}).
 *       {@code googleId} and {@code email} are null.</li>
 *   <li><b>Google account</b> — signed in: name, email and account id come
 *       from Google and nothing is typed. {@code cedula} is null.</li>
 * </ul>
 * The two modes are kept apart on purpose: a guest is one person per
 * cédula and an account is one person per Google account, and the two are
 * never matched up with each other (see {@link #key}).
 */
public record Player(String fullName, String cedula, String googleId, String email) {

    private static final String GOOGLE_KEY_PREFIX = "google:";

    public static Player guest(String fullName, String normalizedCedula) {
        return new Player(fullName, normalizedCedula, null, null);
    }

    public static Player of(OidcUser user) {
        SiteUser account = SiteUser.from(user);
        return new Player(account.name(), null, account.id(), account.email());
    }

    public boolean isGoogleAccount() {
        return googleId != null;
    }

    /** See {@link #key(String, String)}. */
    public String key() {
        return key(cedula, googleId);
    }

    /**
     * What makes two sign-ups (or two reservations) the same person: the
     * Google account id for signed-in players, the cédula for guests. The
     * account key is prefixed so it can never collide with a cédula.
     */
    public static String key(String cedula, String googleId) {
        return googleId != null ? GOOGLE_KEY_PREFIX + googleId : cedula;
    }
}
