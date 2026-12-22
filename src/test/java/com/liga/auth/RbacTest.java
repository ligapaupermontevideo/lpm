package com.liga.auth;

import com.liga.calendario.CalendarEvent;
import com.liga.calendario.EventSignup;
import com.liga.calendario.EventSignupStore;
import com.liga.calendario.GoogleCalendarService;
import com.liga.mazos.Deck;
import com.liga.mazos.DeckCatalog;
import com.liga.mazos.DeckReservation;
import com.liga.mazos.DeckReservationStore;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static com.liga.shared.TestGoogleUsers.googleUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Roles through the whole Spring context: who gets into the organizers'
 * panel and the role administration, and what they can do there.
 * boss@example.com is the fixed administrator; Olga is made an organizer
 * and Pablo stays a player.
 */
@SpringBootTest(properties = {
        "liga.auth.google.client-id=test-client-id",
        "liga.auth.google.client-secret=test-client-secret",
        "liga.auth.admin-emails=boss@example.com"})
@AutoConfigureMockMvc
class RbacTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    AccountStore accounts;

    @Autowired
    EventSignupStore signupStore;

    @Autowired
    DeckReservationStore reservationStore;

    @Autowired
    Clock clock;

    @MockBean
    GoogleCalendarService calendarService;

    private LocalDate fecha;

    @BeforeEach
    void accountsAndOneOfficialDate() {
        accounts.recordSignIn(googleUser("account-boss", "Bea Boss", "boss@example.com", true));
        accounts.recordSignIn(googleUser("account-olga", "Olga Org", "olga@example.com", true));
        accounts.recordSignIn(googleUser("account-pablo", "Pablo Player", "pablo@example.com", true));
        accounts.setRole("account-olga", Role.ORGANIZADOR);
        accounts.setRole("account-pablo", Role.JUGADOR);

        fecha = LocalDate.now(clock).plusDays(3);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(new CalendarEvent("1", "Fecha Oficial",
                null, null, fecha.atTime(19, 0), fecha.atTime(23, 0), false)));
    }

    @Test
    void visitorsWhoAreNotSignedInAreSentToSignIn() throws Exception {
        mvc.perform(get("/organizacion")).andExpect(redirectedUrl("/entrar?volver=%2Forganizacion"));
        mvc.perform(get("/admin/usuarios")).andExpect(redirectedUrl("/entrar?volver=%2Fadmin%2Fusuarios"));
    }

    @Test
    void playersCannotOpenTheOrganizersPanelOrCancelOthersSignups() throws Exception {
        String cedula = guestSignsUp("Gaston Guest");

        mvc.perform(get("/organizacion").with(pablo())).andExpect(status().isForbidden());
        mvc.perform(post("/organizacion/cancelar").with(pablo()).with(csrf())
                        .param("fecha", fecha.toString()).param("jugador", cedula))
                .andExpect(status().isForbidden());

        assertThat(signupStore.find(cedula, fecha, null)).isPresent();
    }

    @Test
    void playersSignedInByTheRememberMeCookieGetForbiddenNotSentBackToGoogle() throws Exception {
        GoogleRememberMeServices services = new GoogleRememberMeServices("test-client-secret", Clock.systemUTC());
        Cookie cookie = new Cookie(GoogleRememberMeServices.COOKIE_NAME,
                services.encode(googleUser("account-pablo", "Pablo Player", "pablo@example.com", true)));

        mvc.perform(get("/organizacion").cookie(cookie)).andExpect(status().isForbidden());
    }

    @Test
    void organizersSignedInByTheRememberMeCookieGetIn() throws Exception {
        GoogleRememberMeServices services = new GoogleRememberMeServices("test-client-secret", Clock.systemUTC());
        Cookie cookie = new Cookie(GoogleRememberMeServices.COOKIE_NAME,
                services.encode(googleUser("account-olga", "Olga Org", "olga@example.com", true)));

        mvc.perform(get("/organizacion").cookie(cookie)).andExpect(status().isOk());
    }

    @Test
    void organizersSeeEverySignupWithItsDeck() throws Exception {
        String cedula = guestSignsUp("Gaston Guest");
        Deck deck = DeckCatalog.ALL.get(0);
        reservationStore.reserve(new DeckReservation(cedula, "Gaston Guest", deck.id(), deck.name(), fecha,
                LocalDateTime.now()));

        mvc.perform(get("/organizacion").with(olga()))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("Gaston Guest"),
                        containsString(cedula),
                        containsString(deck.name()),
                        containsString("action=\"/organizacion/cancelar\""))));
    }

    @Test
    void thePublicCalendarSaysADeckIsReservedButNeverWhich() throws Exception {
        String cedula = guestSignsUp("Greta Guest");
        Deck deck = DeckCatalog.ALL.get(2);
        reservationStore.reserve(new DeckReservation(cedula, "Greta Guest", deck.id(), deck.name(), fecha,
                LocalDateTime.now()));

        mvc.perform(get("/calendario").param("year", "" + fecha.getYear()).param("month", "" + fecha.getMonthValue()))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("Greta Guest - Mazo reservado"),
                        not(containsString(deck.name())))));
        mvc.perform(get("/organizacion").with(olga()))
                .andExpect(content().string(allOf(containsString("Mazos para llevar:"), containsString(deck.name()))));
    }

    @Test
    void organizersCanCancelAGuestsSignupAndFreeTheDeck() throws Exception {
        String cedula = guestSignsUp("Gina Guest");
        Deck deck = DeckCatalog.ALL.get(1);
        reservationStore.reserve(new DeckReservation(cedula, "Gina Guest", deck.id(), deck.name(), fecha,
                LocalDateTime.now()));

        mvc.perform(post("/organizacion/cancelar").with(olga()).with(csrf())
                        .param("fecha", fecha.toString()).param("jugador", cedula))
                .andExpect(redirectedUrl("/organizacion"));

        assertThat(signupStore.find(cedula, fecha, null)).isEmpty();
        assertThat(reservationStore.find(cedula, fecha, null)).isEmpty();
    }

    @Test
    void organizersCannotManageRoles() throws Exception {
        mvc.perform(get("/admin/usuarios").with(olga())).andExpect(status().isForbidden());
        mvc.perform(post("/admin/usuarios/rol").with(olga()).with(csrf())
                        .param("cuenta", "account-pablo").param("rol", "ADMINISTRADOR"))
                .andExpect(status().isForbidden());

        assertThat(accounts.find("account-pablo").orElseThrow().role()).isEqualTo(Role.JUGADOR);
    }

    @Test
    void theFixedAdministratorAssignsRoles() throws Exception {
        mvc.perform(get("/admin/usuarios").with(boss()))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("Pablo Player"),
                        containsString("action=\"/admin/usuarios/rol\""))));

        mvc.perform(post("/admin/usuarios/rol").with(boss()).with(csrf())
                        .param("cuenta", "account-pablo").param("rol", "ORGANIZADOR"))
                .andExpect(redirectedUrl("/admin/usuarios"));

        assertThat(accounts.find("account-pablo").orElseThrow().role()).isEqualTo(Role.ORGANIZADOR);
        mvc.perform(get("/organizacion").with(pablo())).andExpect(status().isOk());
    }

    @Test
    void nobodyCanChangeAFixedAdministratorOrTheirOwnRole() throws Exception {
        accounts.setRole("account-olga", Role.ADMINISTRADOR);

        mvc.perform(post("/admin/usuarios/rol").with(olga()).with(csrf())
                .param("cuenta", "account-boss").param("rol", "JUGADOR"));
        mvc.perform(post("/admin/usuarios/rol").with(olga()).with(csrf())
                .param("cuenta", "account-olga").param("rol", "JUGADOR"));

        mvc.perform(get("/admin/usuarios").with(boss())).andExpect(status().isOk());
        assertThat(accounts.find("account-olga").orElseThrow().role()).isEqualTo(Role.ADMINISTRADOR);
    }

    @Test
    void theAccountMenuOffersOnlyWhatTheRoleAllows() throws Exception {
        mvc.perform(get("/privacidad").with(pablo()))
                .andExpect(content().string(allOf(
                        containsString("Jugador"),
                        not(containsString("href=\"/organizacion\"")),
                        not(containsString("href=\"/admin/usuarios\"")))));
        mvc.perform(get("/privacidad").with(olga()))
                .andExpect(content().string(allOf(
                        containsString("href=\"/organizacion\""),
                        not(containsString("href=\"/admin/usuarios\"")))));
        mvc.perform(get("/privacidad").with(boss()))
                .andExpect(content().string(allOf(
                        containsString("href=\"/organizacion\""),
                        containsString("href=\"/admin/usuarios\""))));
    }

    @Test
    void theOldSharedTokenPageIsGone() throws Exception {
        mvc.perform(get("/prestamo-mazos/reservas").param("token", "anything"))
                .andExpect(status().isNotFound());
    }

    /** Signs a new guest up for {@link #fecha} and returns their (unique) cédula. */
    private String guestSignsUp(String name) {
        String cedula = String.valueOf(10_000_000 + (long) (Math.random() * 89_999_999));
        signupStore.signUp(new EventSignup(cedula, name, fecha, "Fecha Oficial", LocalDateTime.now()));
        return cedula;
    }

    private static OidcLoginRequestPostProcessor boss() {
        return as("account-boss", "Bea Boss", "boss@example.com");
    }

    private static OidcLoginRequestPostProcessor olga() {
        return as("account-olga", "Olga Org", "olga@example.com");
    }

    private static OidcLoginRequestPostProcessor pablo() {
        return as("account-pablo", "Pablo Player", "pablo@example.com");
    }

    private static OidcLoginRequestPostProcessor as(String id, String name, String email) {
        return oidcLogin().idToken(token -> token
                .subject(id)
                .claim("name", name)
                .claim("email", email)
                .claim("email_verified", true));
    }
}
