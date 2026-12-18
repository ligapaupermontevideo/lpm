package com.liga.auth;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static com.liga.shared.TestGoogleUsers.googleUser;
import static org.assertj.core.api.Assertions.assertThat;

class AccountStoreTest {

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-18T15:00:00Z"), ZoneOffset.UTC);

    @Test
    void theFirstSignInAddsAPlayer() {
        AccountStore store = new AccountStore(clock);

        Account account = store.recordSignIn(googleUser("account-ana", "Ana Gomez", "ana@example.com"));

        assertThat(account.role()).isEqualTo(Role.JUGADOR);
        assertThat(account.email()).isEqualTo("ana@example.com");
        assertThat(store.all()).containsExactly(account);
    }

    @Test
    void laterSignInsRefreshTheNameButKeepTheRole() {
        AccountStore store = new AccountStore(clock);
        store.recordSignIn(googleUser("account-ana", "Ana Gomez", "ana@example.com"));
        store.setRole("account-ana", Role.ORGANIZADOR);

        Account account = store.recordSignIn(googleUser("account-ana", "Ana G.", "ana@example.com"));

        assertThat(account.role()).isEqualTo(Role.ORGANIZADOR);
        assertThat(account.name()).isEqualTo("Ana G.");
        assertThat(store.all()).hasSize(1);
    }

    @Test
    void settingTheRoleOfAnUnknownAccountDoesNothing() {
        AccountStore store = new AccountStore(clock);

        assertThat(store.setRole("nobody", Role.ADMINISTRADOR)).isFalse();
        assertThat(store.all()).isEmpty();
    }

    @Test
    void accountsAndRolesSurviveARestart(@TempDir Path dataDir) {
        AccountStore before = new AccountStore(clock);
        before.dataDir = dataDir.toString();
        before.loadFromDisk();
        before.recordSignIn(googleUser("account-ana", "Ana Gomez", "ana@example.com"));
        before.setRole("account-ana", Role.ORGANIZADOR);

        AccountStore after = new AccountStore(clock);
        after.dataDir = dataDir.toString();
        after.loadFromDisk();

        assertThat(after.find("account-ana")).hasValueSatisfying(account ->
                assertThat(account.role()).isEqualTo(Role.ORGANIZADOR));
    }
}
