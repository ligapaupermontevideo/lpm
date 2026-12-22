package com.liga.cuenta;

import com.liga.calendario.EventSignup;
import com.liga.calendario.EventSignupStore;
import com.liga.calendario.GoogleCalendarService;
import com.liga.calendario.RegistrableDatesService;
import com.liga.mazos.Deck;
import com.liga.mazos.DeckCatalog;
import com.liga.mazos.DeckReservation;
import com.liga.mazos.DeckReservationStore;
import com.liga.shared.Player;
import com.liga.shared.SectionAccess;
import com.liga.shared.SectionProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

import static com.liga.shared.TestGoogleUsers.googleUser;
import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(MockitoExtension.class)
class MisInscripcionesControllerTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 16);
    private static final LocalDate NEXT_WEEK = LocalDate.of(2026, 12, 23);

    @Mock
    private GoogleCalendarService calendarService;

    private final OidcUser ana = googleUser("account-ana", "Ana Gomez", "ana@example.com");
    private final Player anaPlayer = new Player("Ana Gomez", null, "account-ana", "ana@example.com");
    private final EventSignupStore signupStore = new EventSignupStore();
    private final DeckReservationStore reservationStore = new DeckReservationStore();
    private final Deck deck = DeckCatalog.ALL.get(0);

    @Test
    void guestsAreSentToSignInInsteadOfSeeingAnything() {
        signupStore.signUp(new EventSignup("12345672", "Juan Perez", NEXT_WEEK, "Fecha Oficial", LocalDateTime.now()));
        Model model = new ConcurrentModel();

        String view = controllerAt(LocalTime.NOON).misInscripciones(model, null);

        assertThat(view).isEqualTo("redirect:/entrar?volver=/mis-inscripciones");
        assertThat(model.containsAttribute("signups")).isFalse();
    }

    @Test
    void guestsCannotCancelAnything() {
        signupStore.signUp(new EventSignup("12345672", "Juan Perez", NEXT_WEEK, "Fecha Oficial", LocalDateTime.now()));

        String view = controllerAt(LocalTime.NOON).cancel(NEXT_WEEK, null, new RedirectAttributesModelMap(), null);

        assertThat(view).isEqualTo("redirect:/entrar?volver=/mis-inscripciones");
        assertThat(signupStore.all()).hasSize(1);
    }

    @Test
    void listsOnlyThePlayersOwnUpcomingSignupsWithTheirDeck() {
        signUpAna(TODAY.minusDays(7));
        signUpAna(TODAY);
        signUpAna(NEXT_WEEK);
        reservationStore.reserve(DeckReservation.of(anaPlayer, deck, NEXT_WEEK, LocalDateTime.now()));
        signupStore.signUp(new EventSignup("12345672", "Juan Perez", NEXT_WEEK, "Fecha Oficial", LocalDateTime.now()));
        Model model = new ConcurrentModel();

        String view = controllerAt(LocalTime.NOON).misInscripciones(model, ana);

        assertThat(view).isEqualTo("mis-inscripciones");
        assertThat(signups(model)).containsExactly(
                new MisInscripcionesController.MySignup(TODAY, null, "Miércoles 16 de diciembre", null,
                        "Miércoles 16 de diciembre", "Fecha Oficial", null, true),
                new MisInscripcionesController.MySignup(NEXT_WEEK, null, "Miércoles 23 de diciembre", null,
                        "Miércoles 23 de diciembre", "Fecha Oficial", deck.name(), true));
    }

    @Test
    void sameDaySignupsCanNoLongerBeCancelledAfterTheCutoff() {
        signUpAna(TODAY);
        Model model = new ConcurrentModel();

        controllerAt(LocalTime.of(18, 0)).misInscripciones(model, ana);

        assertThat(signups(model)).singleElement()
                .satisfies(signup -> assertThat(signup.cancellable()).isFalse());
    }

    @Test
    void cancellingRemovesTheSignupAndFreesTheDeck() {
        signUpAna(NEXT_WEEK);
        reservationStore.reserve(DeckReservation.of(anaPlayer, deck, NEXT_WEEK, LocalDateTime.now()));
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        String view = controllerAt(LocalTime.NOON).cancel(NEXT_WEEK, null, redirectAttributes, ana);

        assertThat(view).isEqualTo("redirect:/mis-inscripciones");
        assertThat(signupStore.all()).isEmpty();
        assertThat(reservationStore.all()).isEmpty();
        assertThat(redirectAttributes.getFlashAttributes().get("cancelledDate")).isEqualTo("Miércoles 23 de diciembre");
        assertThat(redirectAttributes.getFlashAttributes().get("freedDeck")).isEqualTo(deck.name());
    }

    @Test
    void cancellingLeavesOtherPeoplesSignupsAlone() {
        signUpAna(NEXT_WEEK);
        signupStore.signUp(new EventSignup("12345672", "Juan Perez", NEXT_WEEK, "Fecha Oficial", LocalDateTime.now()));
        reservationStore.reserve(new DeckReservation("12345672", "Juan Perez", deck.id(), deck.name(), NEXT_WEEK, LocalDateTime.now()));

        controllerAt(LocalTime.NOON).cancel(NEXT_WEEK, null, new RedirectAttributesModelMap(), ana);

        assertThat(signupStore.all()).singleElement()
                .satisfies(signup -> assertThat(signup.cedula()).isEqualTo("12345672"));
        assertThat(reservationStore.all()).hasSize(1);
    }

    @Test
    void cancellingAfterTheCutoffChangesNothing() {
        signUpAna(TODAY);
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        controllerAt(LocalTime.of(18, 30)).cancel(TODAY, null, redirectAttributes, ana);

        assertThat(signupStore.all()).hasSize(1);
        assertThat((String) redirectAttributes.getFlashAttributes().get("errorMessage"))
                .contains("ya no se puede cancelar");
    }

    @Test
    void cancellingADateThePlayerIsNotSignedUpForSaysSo() {
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        controllerAt(LocalTime.NOON).cancel(NEXT_WEEK, null, redirectAttributes, ana);

        assertThat((String) redirectAttributes.getFlashAttributes().get("errorMessage"))
                .isEqualTo("No tenes una inscripcion para el Miércoles 23 de diciembre.");
    }

    private void signUpAna(LocalDate date) {
        signupStore.signUp(EventSignup.of(anaPlayer, date, "Fecha Oficial", LocalDateTime.now()));
    }

    private MisInscripcionesController controllerAt(LocalTime time) {
        ZoneId zone = ZoneId.of("America/Montevideo");
        Clock clock = Clock.fixed(LocalDateTime.of(TODAY, time).atZone(zone).toInstant(), zone);
        return new MisInscripcionesController(new SectionAccess(new SectionProperties()), clock, signupStore,
                reservationStore, new RegistrableDatesService(calendarService, clock));
    }

    @SuppressWarnings("unchecked")
    private static List<MisInscripcionesController.MySignup> signups(Model model) {
        return (List<MisInscripcionesController.MySignup>) model.getAttribute("signups");
    }
}
