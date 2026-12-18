package com.liga.auth;

/**
 * What a person signed in with Google may do on the site, each role
 * including everything the ones before it can:
 * <ul>
 *   <li>{@link #JUGADOR} — everyone who signs in: sign up for dates,
 *       reserve decks, see and cancel their own sign-ups.</li>
 *   <li>{@link #ORGANIZADOR} — also the organizers' panel: every upcoming
 *       sign-up and deck reservation, and cancelling anyone's.</li>
 *   <li>{@link #ADMINISTRADOR} — also assigning roles to other people.</li>
 * </ul>
 * Visitors who aren't signed in have no role at all.
 */
public enum Role {

    JUGADOR("Jugador"),
    ORGANIZADOR("Organizador"),
    ADMINISTRADOR("Administrador");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    /** The name shown on the site. */
    public String label() {
        return label;
    }

    /** Whether this role includes everything {@code other} can do. */
    public boolean atLeast(Role other) {
        return compareTo(other) >= 0;
    }
}
