package com.liga.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Works out a signed-in person's {@link Role}, fresh on every request, so a
 * role an administrator changes applies on that person's very next page,
 * with no need to sign out and back in.
 * <p>
 * The emails in {@code liga.auth.admin-emails} (env var
 * {@code LIGA_ADMIN_EMAILS}, comma-separated) are always
 * {@link Role#ADMINISTRADOR} — as long as Google has verified that the
 * account owns that email — whatever {@code users.json} says, and their
 * role can't be changed from the site. That's how the first administrator
 * exists, and why the league can never lock itself out. Everyone else has
 * the role stored in {@link AccountStore}, {@link Role#JUGADOR} by default.
 */
@Component
public class Roles {

    private final AccountStore accounts;
    private final Set<String> adminEmails;

    public Roles(AccountStore accounts, @Value("${liga.auth.admin-emails:}") String adminEmails) {
        this.accounts = accounts;
        this.adminEmails = Arrays.stream(adminEmails.split(","))
                .map(Roles::normalize)
                .filter(email -> !email.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    /** This person's role, or null when nobody is signed in. */
    public Role roleOf(OidcUser user) {
        if (user == null) {
            return null;
        }
        if (Boolean.TRUE.equals(user.getEmailVerified()) && isFixedAdmin(user.getEmail())) {
            return Role.ADMINISTRADOR;
        }
        return accounts.find(user.getSubject()).map(Account::role).orElse(Role.JUGADOR);
    }

    /** This account's role, as {@link #roleOf(OidcUser)} would give it. */
    public Role roleOf(Account account) {
        return isFixedAdmin(account.email()) ? Role.ADMINISTRADOR : account.role();
    }

    /** Whether this email is one of {@code liga.auth.admin-emails}: always administrator, not changeable here. */
    public boolean isFixedAdmin(String email) {
        return email != null && adminEmails.contains(normalize(email));
    }

    /** Lets a request through only for someone signed in with at least this role. */
    public AuthorizationManager<RequestAuthorizationContext> require(Role role) {
        return (authentication, context) -> new AuthorizationDecision(has(authentication.get(), role));
    }

    private boolean has(Authentication authentication, Role role) {
        if (authentication == null || !(authentication.getPrincipal() instanceof OidcUser user)) {
            return false;
        }
        Role actual = roleOf(user);
        return actual != null && actual.atLeast(role);
    }

    private static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }
}
