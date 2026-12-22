package com.liga.calendario;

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
import java.util.List;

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

/**
 * The sign-up form's two modes through the whole Spring context: a guest
 * types their name and cédula, a visitor signed in with Google types
 * nothing. The calendar is stubbed with one official date two days out.
 */
@SpringBootTest(properties = {
        "liga.auth.google.client-id=test-client-id",
        "liga.auth.google.client-secret=test-client-secret"})
@AutoConfigureMockMvc
class SignupModesTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    EventSignupStore signupStore;

    @Autowired
    Clock clock;

    @MockBean
    GoogleCalendarService calendarService;

    private LocalDate fecha;

    @BeforeEach
    void oneOfficialDate() {
        fecha = LocalDate.now(clock).plusDays(2);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(new CalendarEvent("1", "Fecha Oficial",
                null, null, fecha.atTime(19, 0), fecha.atTime(23, 0), false)));
    }

    @Test
    void guestsTypeTheirNameAndCedulaAndAreOfferedToSignIn() throws Exception {
        mvc.perform(get("/calendario/anotarse").param("fecha", fecha.toString()))
                .andExpect(content().string(allOf(
                        containsString("name=\"nombre\""),
                        containsString("name=\"cedula\""),
                        containsString("class=\"signup-login-hint\""),
                        not(containsString("class=\"signup-account\"")))));
    }

    @Test
    void signedInPlayersSeeWhoTheySignUpAsInsteadOfTheFields() throws Exception {
        mvc.perform(get("/calendario/anotarse").param("fecha", fecha.toString()).with(ana()))
                .andExpect(content().string(allOf(
                        containsString("class=\"signup-account\""),
                        containsString("Ana Gomez"),
                        containsString("ana@example.com"),
                        not(containsString("name=\"nombre\"")),
                        not(containsString("name=\"cedula\"")))));
    }

    @Test
    void signedInPlayersSignUpWithJustTheDate() throws Exception {
        mvc.perform(post("/calendario/anotarse").with(ana()).with(csrf())
                        .param("fecha", fecha.toString())
                        .param("deckChoice", "propio"))
                .andExpect(redirectedUrl("/calendario/anotarse?fecha=" + fecha));

        assertThat(signupStore.all()).anySatisfy(signup -> {
            assertThat(signup.date()).isEqualTo(fecha);
            assertThat(signup.googleId()).isEqualTo("account-ana");
            assertThat(signup.cedula()).isNull();
        });
    }

    @Test
    void theDeckListCarriesNoGuestDetailsForSignedInPlayers() throws Exception {
        mvc.perform(get("/calendario/anotarse/deck/reservar").param("fecha", fecha.toString()).with(ana()))
                .andExpect(content().string(allOf(
                        containsString("name=\"deckId\""),
                        not(containsString("name=\"cedula\"")))));
    }

    @Test
    void misInscripcionesIsOnlyForSignedInPlayers() throws Exception {
        mvc.perform(get("/mis-inscripciones"))
                .andExpect(redirectedUrl("/entrar?volver=/mis-inscripciones"));
        mvc.perform(post("/mis-inscripciones/cancelar").with(csrf()).param("fecha", fecha.toString()))
                .andExpect(redirectedUrl("/entrar?volver=/mis-inscripciones"));
    }

    @Test
    void aSignedInPlayerSeesAndCancelsTheirSignup() throws Exception {
        mvc.perform(post("/calendario/anotarse").with(bruno()).with(csrf())
                .param("fecha", fecha.toString()).param("deckChoice", "propio"));

        mvc.perform(get("/mis-inscripciones").with(bruno()))
                .andExpect(content().string(allOf(
                        containsString("class=\"my-signup\""),
                        containsString("action=\"/mis-inscripciones/cancelar\""),
                        containsString("name=\"_csrf\""))));

        mvc.perform(post("/mis-inscripciones/cancelar").with(bruno()).with(csrf())
                        .param("fecha", fecha.toString()).param("evento", "1"))
                .andExpect(redirectedUrl("/mis-inscripciones"));
        assertThat(signupStore.all()).noneMatch(signup -> "account-bruno".equals(signup.googleId()));
    }

    @Test
    void theAccountMenuLinksToMisInscripcionesOnlyWhenSignedIn() throws Exception {
        mvc.perform(get("/calendario/anotarse").param("fecha", fecha.toString()).with(ana()))
                .andExpect(content().string(containsString("href=\"/mis-inscripciones\"")));
        mvc.perform(get("/calendario/anotarse").param("fecha", fecha.toString()))
                .andExpect(content().string(not(containsString("href=\"/mis-inscripciones\""))));
    }

    private static OidcLoginRequestPostProcessor bruno() {
        return oidcLogin().idToken(token -> token
                .subject("account-bruno")
                .claim("name", "Bruno Silva")
                .claim("email", "bruno@example.com"));
    }

    private static OidcLoginRequestPostProcessor ana() {
        return oidcLogin().idToken(token -> token
                .subject("account-ana")
                .claim("name", "Ana Gomez")
                .claim("email", "ana@example.com"));
    }
}
