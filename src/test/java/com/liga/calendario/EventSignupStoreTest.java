package com.liga.calendario;

import com.liga.calendario.EventSignupStore.SignUpResult;
import com.liga.shared.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class EventSignupStoreTest {

    @Test
    void countForCountsOnlyThatDatesSignups() {
        EventSignupStore store = new EventSignupStore();
        LocalDate date = LocalDate.of(2026, 10, 15);
        store.signUp(new EventSignup("12345672", "Juan Perez", date, "Fecha Oficial", LocalDateTime.now()));
        store.signUp(new EventSignup("23456781", "Ana Gomez", date, "Fecha Oficial", LocalDateTime.now()));
        store.signUp(new EventSignup("12345672", "Juan Perez", date.plusDays(1), "Fecha Oficial", LocalDateTime.now()));

        assertThat(store.countFor(on(date))).isEqualTo(2);
        assertThat(store.countFor(on(date.plusDays(2)))).isZero();
    }

    private final EventSignupStore store = new EventSignupStore();
    private final LocalDate date = LocalDate.of(2026, 11, 14);
    private final LocalDate otherDate = LocalDate.of(2026, 11, 21);

    private static LeagueEvent on(LocalDate date) {
        return new LeagueEvent(new CalendarEvent("1", "Fecha Oficial", null, null,
                date.atTime(19, 30), date.atTime(23, 0), false), true, true);
    }

    private EventSignup signup(String cedula, LocalDate date) {
        return new EventSignup(cedula, "Juan Perez", date, "Fecha Oficial", LocalDateTime.now());
    }

    @Test
    void firstSignupForAPersonAndDateSucceeds() {
        assertThat(store.signUp(signup("12345672", date))).isEqualTo(EventSignupStore.SignUpResult.OK);
        assertThat(store.all()).hasSize(1);
    }

    @Test
    void samePersonCannotSignUpTwiceOnTheSameDate() {
        store.signUp(signup("12345672", date));

        EventSignupStore.SignUpResult result = store.signUp(signup("12345672", date));

        assertThat(result).isEqualTo(EventSignupStore.SignUpResult.ALREADY_SIGNED_UP);
        assertThat(store.all()).hasSize(1);
    }

    @Test
    void samePersonCanSignUpAgainOnADifferentDate() {
        store.signUp(signup("12345672", date));

        EventSignupStore.SignUpResult result = store.signUp(signup("12345672", otherDate));

        assertThat(result).isEqualTo(EventSignupStore.SignUpResult.OK);
        assertThat(store.all()).hasSize(2);
    }

    @Test
    void differentPeopleCanSignUpForTheSameDate() {
        store.signUp(signup("12345672", date));

        EventSignupStore.SignUpResult result = store.signUp(signup("41234563", date));

        assertThat(result).isEqualTo(EventSignupStore.SignUpResult.OK);
        assertThat(store.all()).hasSize(2);
    }

    @Test
    void allIsSortedByDateThenByCreationTime() {
        EventSignup first = new EventSignup("12345672", "Juan Perez", otherDate, "Fecha Oficial",
                LocalDateTime.of(2026, 1, 1, 10, 0));
        EventSignup second = new EventSignup("41234563", "Ana Diaz", date, "Fecha Oficial",
                LocalDateTime.of(2026, 1, 1, 9, 0));
        EventSignup third = new EventSignup("33534165", "Pedro Gomez", date, "Fecha Oficial",
                LocalDateTime.of(2026, 1, 1, 11, 0));
        store.signUp(first);
        store.signUp(second);
        store.signUp(third);

        assertThat(store.all()).containsExactly(second, third, first);
    }

    @Test
    void isSignedUpIsFalseWithNoMatchingSignup() {
        store.signUp(signup("12345672", date));

        assertThat(store.isSignedUp("12345672", on(otherDate))).isFalse();
        assertThat(store.isSignedUp("41234563", on(date))).isFalse();
    }

    @Test
    void isSignedUpIsTrueForAMatchingPersonAndDateWithoutRecordingAnything() {
        store.signUp(signup("12345672", date));

        assertThat(store.isSignedUp("12345672", on(date))).isTrue();
        assertThat(store.all()).hasSize(1);
    }

    @Test
    void withoutADataDirNothingIsWrittenToDisk(@TempDir Path tempDir) {
        store.signUp(signup("12345672", date));

        assertThat(tempDir.resolve("signups.json")).doesNotExist();
    }

    @Test
    void signupsSurviveBeingReloadedFromTheDataDir(@TempDir Path tempDir) {
        EventSignupStore persisted = new EventSignupStore();
        persisted.dataDir = tempDir.toString();
        persisted.loadFromDisk();
        persisted.signUp(signup("12345672", date));
        persisted.signUp(signup("41234563", otherDate));

        EventSignupStore reloaded = new EventSignupStore();
        reloaded.dataDir = tempDir.toString();
        reloaded.loadFromDisk();

        assertThat(reloaded.all()).containsExactlyElementsOf(persisted.all());
    }

    @Test
    void aGoogleAccountIsOnePersonAndNeverMatchesAGuestCedula() {
        Player guest = Player.guest("Juan Perez", "12345672");
        Player account = new Player("Juan Perez", null, "12345672", "juan@example.com");

        assertThat(store.signUp(EventSignup.of(guest, date, "Fecha Oficial", LocalDateTime.now()))).isEqualTo(SignUpResult.OK);
        assertThat(store.signUp(EventSignup.of(account, date, "Fecha Oficial", LocalDateTime.now()))).isEqualTo(SignUpResult.OK);
        assertThat(store.signUp(EventSignup.of(account, date, "Fecha Oficial", LocalDateTime.now())))
                .isEqualTo(SignUpResult.ALREADY_SIGNED_UP);
        assertThat(store.isSignedUp(account.key(), on(date))).isTrue();
        assertThat(store.countFor(on(date))).isEqualTo(2);
    }

    @Test
    void googleAccountSignupsSurviveBeingReloadedFromTheDataDir(@TempDir Path tempDir) throws IOException {
        EventSignupStore persisted = new EventSignupStore();
        persisted.dataDir = tempDir.toString();
        persisted.loadFromDisk();
        Player account = new Player("Juan Perez", null, "google-account-1", "juan@example.com");
        persisted.signUp(EventSignup.of(account, date, "Fecha Oficial", LocalDateTime.of(2026, 10, 1, 10, 0)));

        EventSignupStore reloaded = new EventSignupStore();
        reloaded.dataDir = tempDir.toString();
        reloaded.loadFromDisk();

        assertThat(reloaded.all()).containsExactlyElementsOf(persisted.all());
        assertThat(reloaded.isSignedUp(account.key(), on(date))).isTrue();
        assertThat(Files.readString(tempDir.resolve("signups.json"))).doesNotContain("playerKey");
    }

    @Test
    void signupsSavedBeforeGoogleSignInLoadAsGuests(@TempDir Path tempDir) throws IOException {
        Files.writeString(tempDir.resolve("signups.json"), """
                [{"cedula":"12345672","fullName":"Juan Perez","date":"2026-10-15",
                  "eventTitle":"Fecha Oficial","createdAt":"2026-10-01T10:00:00"}]""");
        EventSignupStore reloaded = new EventSignupStore();
        reloaded.dataDir = tempDir.toString();
        reloaded.loadFromDisk();

        assertThat(reloaded.all()).containsExactly(
                new EventSignup("12345672", "Juan Perez", LocalDate.of(2026, 10, 15), "Fecha Oficial",
                        LocalDateTime.of(2026, 10, 1, 10, 0)));
        assertThat(reloaded.isSignedUp("12345672", on(LocalDate.of(2026, 10, 15)))).isTrue();
    }
}
