package com.liga.auth;

import java.time.LocalDateTime;

/**
 * Someone who has signed in to the site with Google, as kept in
 * {@code data/users.json}: Google's stable account id, the name and email
 * Google last reported, the role given to them on the site (see
 * {@link Role}; {@link Role#JUGADOR} until an administrator changes it) and
 * when they first and last signed in.
 */
public record Account(String googleId, String name, String email, Role role,
                      LocalDateTime firstSignIn, LocalDateTime lastSignIn) {

    Account withSignIn(String name, String email, LocalDateTime at) {
        return new Account(googleId, name, email, role, firstSignIn, at);
    }

    Account withRole(Role newRole) {
        return new Account(googleId, name, email, newRole, firstSignIn, lastSignIn);
    }
}
