package com.liga.mazos;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.liga.calendario.LeagueEvent;
import com.liga.shared.CedulaValidator;
import com.liga.shared.Player;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * A confirmed deck reservation, made either as a guest or with a Google
 * account (see {@link Player}). Guests have {@code cedula}, always the
 * normalized (digits-only, zero-padded) form from
 * {@link CedulaValidator#normalize}, and no {@code googleId}/{@code email};
 * Google accounts the other way around. Reservations saved before Google
 * sign-in existed load as guests. {@code eventId} is that of the sign-up it
 * goes with, null if that one has none (see
 * {@link com.liga.calendario.EventSignup}).
 */
public record DeckReservation(String cedula, String fullName, String deckId, String deckName,
                               LocalDate date, LocalDateTime createdAt, String googleId, String email,
                               String eventId) {

    /** A guest reservation. */
    public DeckReservation(String cedula, String fullName, String deckId, String deckName,
                           LocalDate date, LocalDateTime createdAt) {
        this(cedula, fullName, deckId, deckName, date, createdAt, null, null, null);
    }

    public static DeckReservation of(Player player, Deck deck, LocalDate date, LocalDateTime createdAt) {
        return new DeckReservation(player.cedula(), player.fullName(), deck.id(), deck.name(), date, createdAt,
                player.googleId(), player.email(), null);
    }

    public static DeckReservation of(Player player, Deck deck, LeagueEvent event, LocalDateTime createdAt) {
        return new DeckReservation(player.cedula(), player.fullName(), deck.id(), deck.name(), event.date(), createdAt,
                player.googleId(), player.email(), event.id());
    }

    /** Who reserved — see {@link Player#key(String, String)}. */
    @JsonIgnore
    public String playerKey() {
        return Player.key(cedula, googleId);
    }
}
