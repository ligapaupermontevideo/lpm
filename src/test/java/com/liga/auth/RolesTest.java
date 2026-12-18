package com.liga.auth;

import org.junit.jupiter.api.Test;

import java.time.Clock;

import static com.liga.shared.TestGoogleUsers.googleUser;
import static org.assertj.core.api.Assertions.assertThat;

class RolesTest {

    private final AccountStore accounts = new AccountStore(Clock.systemUTC());
    private final Roles roles = new Roles(accounts, " Boss@Example.com , other-admin@example.com");

    @Test
    void nobodySignedInHasNoRole() {
        assertThat(roles.roleOf((org.springframework.security.oauth2.core.oidc.user.OidcUser) null)).isNull();
    }

    @Test
    void everyoneElseStartsAsAPlayer() {
        assertThat(roles.roleOf(googleUser("account-ana", "Ana", "ana@example.com", true))).isEqualTo(Role.JUGADOR);
    }

    @Test
    void theConfiguredEmailsAreAlwaysAdministrators() {
        accounts.recordSignIn(googleUser("account-boss", "Boss", "boss@example.com", true));

        assertThat(roles.roleOf(googleUser("account-boss", "Boss", "boss@example.com", true)))
                .isEqualTo(Role.ADMINISTRADOR);
        assertThat(roles.roleOf(accounts.find("account-boss").orElseThrow())).isEqualTo(Role.ADMINISTRADOR);
        assertThat(roles.isFixedAdmin("BOSS@example.com")).isTrue();
    }

    @Test
    void anEmailGoogleHasNotVerifiedDoesNotMakeAnAdministrator() {
        assertThat(roles.roleOf(googleUser("account-fake", "Fake", "boss@example.com", false)))
                .isEqualTo(Role.JUGADOR);
    }

    @Test
    void storedRolesApplyRightAway() {
        accounts.recordSignIn(googleUser("account-ana", "Ana", "ana@example.com", true));
        accounts.setRole("account-ana", Role.ORGANIZADOR);

        assertThat(roles.roleOf(googleUser("account-ana", "Ana", "ana@example.com", true)))
                .isEqualTo(Role.ORGANIZADOR);
    }

    @Test
    void eachRoleIncludesTheOnesBelowIt() {
        assertThat(Role.ADMINISTRADOR.atLeast(Role.ORGANIZADOR)).isTrue();
        assertThat(Role.ORGANIZADOR.atLeast(Role.JUGADOR)).isTrue();
        assertThat(Role.JUGADOR.atLeast(Role.ORGANIZADOR)).isFalse();
    }
}
