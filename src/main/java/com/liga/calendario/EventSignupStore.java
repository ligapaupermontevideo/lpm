package com.liga.calendario;

import com.liga.shared.JsonFileStore;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

/**
 * Holds every sign-up made through the site for the league's official
 * dates.
 * <p>
 * Backed by a JSON file (see {@link JsonFileStore}) so sign-ups survive an
 * app restart or redeploy, not just in-memory while the process runs —
 * same persistence approach as {@link DeckReservationStore}. Every
 * confirmed sign-up is also sent to the league over WhatsApp, which
 * remains the authoritative record either way; the file just saves people
 * from having to re-send theirs after a restart.
 */
@Component
public class EventSignupStore {

    private static final Logger log = LoggerFactory.getLogger(EventSignupStore.class);

    public enum SignUpResult {
        OK,
        ALREADY_SIGNED_UP
    }

    private final List<EventSignup> signups = new CopyOnWriteArrayList<>();
    private final Object lock = new Object();

    // Left null when this store is built directly (as tests do, and as
    // Spring does too when liga.data.dir is unset/blank), which keeps
    // persistence off and signups in-memory only — exactly the old
    // behavior. Spring sets it from liga.data.dir when running the app.
    // Package-private so EventSignupStoreTest can set it directly and
    // call loadFromDisk() to exercise persistence without a Spring context.
    @Value("${liga.data.dir:}")
    String dataDir;

    private JsonFileStore<EventSignup> fileStore;

    @PostConstruct
    void loadFromDisk() {
        if (dataDir == null || dataDir.isBlank()) {
            return;
        }
        fileStore = new JsonFileStore<>(dataDir, "signups.json", EventSignup.class);
        signups.addAll(fileStore.readAll());
    }

    /**
     * One sign-up per person per event: a guest by cédula, a Google account
     * by account (see {@link com.liga.shared.Player#key}).
     */
    public SignUpResult signUp(EventSignup signup) {
        return signUp(signup, existing -> existing.date().equals(signup.date())
                && Objects.equals(existing.eventId(), signup.eventId()));
    }

    /** Same, also recognizing this event's sign-ups saved without its id (see {@link LeagueEvent#matches}). */
    public SignUpResult signUp(EventSignup signup, LeagueEvent event) {
        return signUp(signup, event::matches);
    }

    private SignUpResult signUp(EventSignup signup, Predicate<EventSignup> sameEvent) {
        synchronized (lock) {
            if (signups.stream().anyMatch(existing ->
                    existing.playerKey().equals(signup.playerKey()) && sameEvent.test(existing))) {
                return SignUpResult.ALREADY_SIGNED_UP;
            }
            signups.add(signup);
            if (fileStore != null) {
                fileStore.writeAll(signups);
            }
            return SignUpResult.OK;
        }
    }

    /**
     * Read-only check for whether this person ({@link com.liga.shared.Player#key})
     * is already signed up for this event, without recording anything — lets
     * a caller validate before committing to a longer flow (e.g. picking a
     * deck to reserve) without a throwaway write.
     */
    public boolean isSignedUp(String playerKey, LeagueEvent event) {
        return signups.stream().anyMatch(existing ->
                existing.playerKey().equals(playerKey) && event.matches(existing));
    }

    /**
     * This person's sign-up with exactly this date and event id (null for
     * one saved without an id), if there is one.
     */
    public Optional<EventSignup> find(String playerKey, LocalDate date, String eventId) {
        return signups.stream()
                .filter(signup -> signup.playerKey().equals(playerKey) && signup.date().equals(date)
                        && Objects.equals(signup.eventId(), eventId))
                .findFirst();
    }

    /** Removes the sign-up {@link #find} returns, and returns it. */
    public Optional<EventSignup> cancel(String playerKey, LocalDate date, String eventId) {
        synchronized (lock) {
            Optional<EventSignup> found = find(playerKey, date, eventId);
            found.ifPresent(signup -> {
                signups.remove(signup);
                if (fileStore != null) {
                    fileStore.writeAll(signups);
                }
            });
            return found;
        }
    }

    /** This person's sign-ups, in date order. */
    public List<EventSignup> forPlayer(String playerKey) {
        return all().stream().filter(signup -> signup.playerKey().equals(playerKey)).toList();
    }

    /** How many people are signed up for this event. */
    public long countFor(LeagueEvent event) {
        return signups.stream().filter(event::matches).count();
    }

    public List<EventSignup> all() {
        return signups.stream()
                .sorted(Comparator.comparing(EventSignup::date).thenComparing(EventSignup::createdAt))
                .toList();
    }
}
