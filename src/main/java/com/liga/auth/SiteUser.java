package com.liga.auth;

import org.springframework.security.oauth2.core.oidc.user.OidcUser;

/**
 * The signed-in visitor as the templates see it: what Google shared about
 * them. {@code id} is Google's stable account id (the OIDC "sub"), which
 * stays the same even if the person changes their name or email.
 * {@code pictureUrl} may be null (no Google profile picture), in which case
 * the header shows {@link #initial()} instead.
 */
public record SiteUser(String id, String name, String email, String pictureUrl) {

    public static SiteUser from(OidcUser user) {
        String name = firstNonBlank(user.getFullName(), user.getGivenName(), user.getEmail(), "Jugador");
        String picture = user.getPicture();
        return new SiteUser(user.getSubject(), name, user.getEmail(),
                picture == null || picture.isBlank() ? null : picture);
    }

    /** First letter of the name, upper-cased, for the avatar fallback. */
    public String initial() {
        return name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase();
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.strip();
            }
        }
        throw new IllegalArgumentException("no value");
    }
}
