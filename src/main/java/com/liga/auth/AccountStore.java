package com.liga.auth;

import com.liga.shared.JsonFileStore;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Everyone who has signed in with Google, with their role, persisted to
 * {@code users.json} in {@code liga.data.dir} the same way sign-ups and
 * deck reservations are (see {@link JsonFileStore}). In memory only when
 * no data dir is set, as in tests.
 * <p>
 * An account is added the first time someone signs in, as
 * {@link Role#JUGADOR}; later sign-ins only refresh the name, email and
 * last sign-in time, never the role.
 */
@Component
public class AccountStore {

    private final List<Account> accounts = new CopyOnWriteArrayList<>();
    private final Object lock = new Object();
    private final Clock clock;

    // See EventSignupStore#dataDir: null/blank keeps this in memory only.
    @Value("${liga.data.dir:}")
    String dataDir;

    private JsonFileStore<Account> fileStore;

    public AccountStore(Clock clock) {
        this.clock = clock;
    }

    @PostConstruct
    void loadFromDisk() {
        if (dataDir == null || dataDir.isBlank()) {
            return;
        }
        fileStore = new JsonFileStore<>(dataDir, "users.json", Account.class);
        accounts.addAll(fileStore.readAll());
    }

    /** Adds or refreshes the account for someone who just signed in, and returns it. */
    public Account recordSignIn(OidcUser user) {
        SiteUser who = SiteUser.from(user);
        LocalDateTime now = LocalDateTime.now(clock);
        synchronized (lock) {
            Optional<Account> existing = find(who.id());
            Account account = existing
                    .map(found -> found.withSignIn(who.name(), who.email(), now))
                    .orElseGet(() -> new Account(who.id(), who.name(), who.email(), Role.JUGADOR, now, now));
            existing.ifPresent(accounts::remove);
            accounts.add(account);
            save();
            return account;
        }
    }

    public Optional<Account> find(String googleId) {
        return accounts.stream().filter(account -> account.googleId().equals(googleId)).findFirst();
    }

    /** Gives this account a new role. Returns false if there's no such account. */
    public boolean setRole(String googleId, Role role) {
        synchronized (lock) {
            Optional<Account> existing = find(googleId);
            existing.ifPresent(found -> {
                accounts.remove(found);
                accounts.add(found.withRole(role));
                save();
            });
            return existing.isPresent();
        }
    }

    /** Every account, by name. */
    public List<Account> all() {
        return accounts.stream()
                .sorted(Comparator.comparing(Account::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private void save() {
        if (fileStore != null) {
            fileStore.writeAll(accounts);
        }
    }
}
