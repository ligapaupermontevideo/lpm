package com.liga.auth;

/**
 * The page a visitor goes back to after signing in, taken from the
 * {@code volver} parameter of {@code /entrar}. Only a path on this same
 * site is accepted, so a crafted link can't use the sign-in to bounce the
 * visitor to another website (an open redirect); anything else falls back
 * to the home page.
 */
final class ReturnTo {

    static final String SESSION_ATTRIBUTE = ReturnTo.class.getName();

    private static final int MAX_LENGTH = 500;

    private ReturnTo() {
    }

    static String safe(String requested) {
        if (requested == null
                || requested.isEmpty()
                || requested.length() > MAX_LENGTH
                // Must be a path on this site: "/x", not "//host" or "/\host"
                // (both of which browsers read as another host).
                || !requested.startsWith("/")
                || requested.startsWith("//")
                || requested.startsWith("/\\")
                || requested.chars().anyMatch(c -> c < 0x20 || c == 0x7f)
                // Coming back to the sign-in or sign-out URLs themselves
                // would only start the round trip again.
                || requested.startsWith(LoginController.LOGIN_PATH)
                || requested.startsWith("/salir")) {
            return "/";
        }
        return requested;
    }
}
