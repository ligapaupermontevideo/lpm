package com.liga.calendario;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.liga.shared.CedulaValidator;
import com.liga.shared.Player;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * A confirmed sign-up to play on one of the league's official dates, made
 * either as a guest or with a Google account (see {@link Player}).
 * Guests have {@code cedula}, always the normalized (digits-only,
 * zero-padded) form from {@link CedulaValidator#normalize}, and no
 * {@code googleId}/{@code email}; Google accounts the other way around.
 * Sign-ups saved before Google sign-in existed load as guests.
 * <p>
 * {@code eventId}, {@code eventStart} and {@code venue} say which of the
 * day's events it's for, as the calendar had them at sign-up. They're null
 * in sign-ups saved when those were only per day ({@code eventStart} and
 * {@code venue} also when the calendar doesn't say).
 */
public record EventSignup(String cedula, String fullName, LocalDate date, String eventTitle, LocalDateTime createdAt,
                          String googleId, String email,
                          String eventId, LocalDateTime eventStart, String venue) {

    /** A guest sign-up. */
    public EventSignup(String cedula, String fullName, LocalDate date, String eventTitle, LocalDateTime createdAt) {
        this(cedula, fullName, date, eventTitle, createdAt, null, null, null, null, null);
    }

    public static EventSignup of(Player player, LocalDate date, String eventTitle, LocalDateTime createdAt) {
        return new EventSignup(player.cedula(), player.fullName(), date, eventTitle, createdAt,
                player.googleId(), player.email(), null, null, null);
    }

    public static EventSignup of(Player player, LeagueEvent event, LocalDateTime createdAt) {
        return new EventSignup(player.cedula(), player.fullName(), event.date(), event.event().getDisplayTitle(),
                createdAt, player.googleId(), player.email(), event.id(), event.start(), event.event().getVenue());
    }

    /** Time and store, or null if not known — see {@link LeagueEvent#place()}. */
    public String place() {
        return LeagueEvent.place(eventStart, venue);
    }

    /** Who signed up — see {@link Player#key(String, String)}. */
    @JsonIgnore
    public String playerKey() {
        return Player.key(cedula, googleId);
    }
}
