package com.liga.mazos;

import com.liga.calendario.CalendarEvent;
import com.liga.calendario.EventSignup;
import com.liga.calendario.EventSignupStore;
import com.liga.calendario.GoogleCalendarService;
import com.liga.calendario.RegistrableDatesService;
import com.liga.calendario.WhatsAppLinkBuilder;
import com.liga.shared.SectionAccess;
import com.liga.shared.SectionProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import static com.liga.shared.TestGoogleUsers.googleUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeckReservaControllerTest {

    @Mock
    private GoogleCalendarService calendarService;

    @Test
    void deckListExposesDecksAndCarriesForwardTheSignupData() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", fecha)));
        DeckReservaController controller = controller(fixedClockAt(LocalDate.of(2026, 10, 1)));
        Model model = new ConcurrentModel();
        model.addAttribute("signupNombre", "Juan Perez");
        model.addAttribute("signupCedula", "12345672");

        String view = controller.deckList(fecha, null, model, null);

        assertThat(view).isEqualTo("anotarse-deck-reservar");
        assertThat(model.getAttribute("nombre")).isEqualTo("Juan Perez");
        assertThat(model.getAttribute("cedula")).isEqualTo("12345672");
        assertThat(model.getAttribute("fecha")).isEqualTo(fecha);
        assertThat(model.getAttribute("decks")).isEqualTo(DeckCatalog.ALL);
        assertThat(model.getAttribute("reservedDeckIds")).isEqualTo(Set.of());
    }

    @Test
    void deckListRedirectsToSignupFormWhenSignupDataIsMissing() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        DeckReservaController controller = controller();
        Model model = new ConcurrentModel();

        String view = controller.deckList(fecha, null, model, null);

        assertThat(view).isEqualTo("redirect:/calendario/anotarse?fecha=" + fecha);
    }

    @Test
    void deckListRedirectsWhenTheDateIsNoLongerRegistrable() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of());
        DeckReservaController controller = controller();
        Model model = new ConcurrentModel();
        model.addAttribute("signupNombre", "Juan Perez");
        model.addAttribute("signupCedula", "12345672");

        String view = controller.deckList(fecha, null, model, null);

        assertThat(view).isEqualTo("redirect:/calendario/anotarse?fecha=" + fecha);
    }

    @Test
    void deckListRedirectsWhenTheDateHasTheNoDecksMarker() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(noDecksDate("1", fecha)));
        DeckReservaController controller = controller(fixedClockAt(LocalDate.of(2026, 10, 1)));
        Model model = new ConcurrentModel();
        model.addAttribute("signupNombre", "Juan Perez");
        model.addAttribute("signupCedula", "12345672");

        String view = controller.deckList(fecha, null, model, null);

        assertThat(view).isEqualTo("redirect:/calendario/anotarse?fecha=" + fecha);
    }

    @Test
    void deckListMarksAlreadyReservedDecksForTheDate() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", fecha)));
        DeckReservationStore reservationStore = new DeckReservationStore();
        Deck deck = DeckCatalog.ALL.get(0);
        reservationStore.reserve(new DeckReservation("41234563", "Otra Persona", deck.id(), deck.name(), fecha, LocalDateTime.now()));
        DeckReservaController controller = controllerWithStores(new EventSignupStore(), reservationStore,
                fixedClockAt(LocalDate.of(2026, 10, 1)));
        Model model = new ConcurrentModel();
        model.addAttribute("signupNombre", "Juan Perez");
        model.addAttribute("signupCedula", "12345672");

        controller.deckList(fecha, null, model, null);

        @SuppressWarnings("unchecked")
        Set<String> reservedDeckIds = (Set<String>) model.getAttribute("reservedDeckIds");
        assertThat(reservedDeckIds).containsExactly(deck.id());
    }

    @Test
    void reserveDeckCreatesReservationAndRedirectsWithCombinedConfirmation() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", fecha)));
        EventSignupStore signupStore = new EventSignupStore();
        DeckReservationStore reservationStore = new DeckReservationStore();
        DeckReservaController controller = controllerWithStores(signupStore, reservationStore,
                fixedClockAt(LocalDate.of(2026, 10, 1)));
        Deck deck = DeckCatalog.ALL.get(0);
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        String view = controller.reserveDeck("Juan Perez", "1.234.567-2", fecha, null, deck.id(), redirectAttributes, null);

        assertThat(view).isEqualTo("redirect:/calendario/anotarse?fecha=" + fecha);
        assertThat(reservationStore.all()).hasSize(1);
        assertThat(reservationStore.all().get(0).cedula()).isEqualTo("12345672");
        // Completing the reservation is what actually signs them up.
        assertThat(signupStore.all()).hasSize(1);
        assertThat(signupStore.all().get(0).cedula()).isEqualTo("12345672");
        assertThat(redirectAttributes.getFlashAttributes().get("confirmedDate")).isNotNull();
        assertThat(redirectAttributes.getFlashAttributes().get("confirmedDeck")).isEqualTo(deck.name());
        assertThat((String) redirectAttributes.getFlashAttributes().get("whatsappUrl"))
                .startsWith("https://wa.me/59800000000?text=")
                .contains("Fecha+Oficial");
    }

    @Test
    void reserveDeckOmitsWhatsappUrlWhenWhatsappIsDisabled() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", fecha)));
        Clock clock = fixedClockAt(LocalDate.of(2026, 10, 1));
        DeckReservaController controller = new DeckReservaController(new SectionAccess(new SectionProperties()), clock,
                new EventSignupStore(), new DeckReservationStore(), stubDeckService(),
                new RegistrableDatesService(calendarService, clock), new WhatsAppLinkBuilder("59800000000", false));
        Deck deck = DeckCatalog.ALL.get(0);
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        controller.reserveDeck("Juan Perez", "1.234.567-2", fecha, null, deck.id(), redirectAttributes, null);

        assertThat(redirectAttributes.getFlashAttributes().get("confirmedDate")).isNotNull();
        assertThat(redirectAttributes.getFlashAttributes()).doesNotContainKey("whatsappUrl");
    }

    @Test
    void reserveDeckDoesNotSignUpWhenTheDeckIsAlreadyTaken() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", fecha)));
        EventSignupStore signupStore = new EventSignupStore();
        DeckReservationStore reservationStore = new DeckReservationStore();
        Deck deck = DeckCatalog.ALL.get(0);
        reservationStore.reserve(new DeckReservation("41234563", "Otra Persona", deck.id(), deck.name(), fecha, LocalDateTime.now()));
        DeckReservaController controller = controllerWithStores(signupStore, reservationStore,
                fixedClockAt(LocalDate.of(2026, 10, 1)));
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        controller.reserveDeck("Juan Perez", "1.234.567-2", fecha, null, deck.id(), redirectAttributes, null);

        // A failed attempt (deck taken) leaves them free to try again —
        // they must not already count as signed up.
        assertThat(signupStore.all()).isEmpty();
    }

    @Test
    void reserveDeckRejectsWhenAlreadySignedUpWithoutAReservation() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", fecha)));
        EventSignupStore signupStore = new EventSignupStore();
        signupStore.signUp(new EventSignup("12345672", "Juan Perez", fecha, "Fecha Oficial", LocalDateTime.now()));
        DeckReservationStore reservationStore = new DeckReservationStore();
        DeckReservaController controller = controllerWithStores(signupStore, reservationStore,
                fixedClockAt(LocalDate.of(2026, 10, 1)));
        Deck deck = DeckCatalog.ALL.get(0);
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        String view = controller.reserveDeck("Juan Perez", "1.234.567-2", fecha, null, deck.id(), redirectAttributes, null);

        assertThat(view).isEqualTo("redirect:/calendario/anotarse?fecha=" + fecha);
        assertThat(redirectAttributes.getFlashAttributes().get("errorMessage")).isEqualTo("Ya estas anotado para esa fecha.");
        assertThat(reservationStore.all()).isEmpty();
    }

    @Test
    void reserveDeckRejectsBlankName() {
        DeckReservaController controller = controller();
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();
        Deck deck = DeckCatalog.ALL.get(0);

        String view = controller.reserveDeck("  ", "12345672", LocalDate.of(2026, 10, 15), null, deck.id(), redirectAttributes, null);

        assertThat(view).isEqualTo("redirect:/calendario/anotarse?fecha=2026-10-15");
        assertThat(redirectAttributes.getFlashAttributes().get("errorMessage")).isNotNull();
    }

    @Test
    void reserveDeckRejectsInvalidCedula() {
        DeckReservaController controller = controller();
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();
        Deck deck = DeckCatalog.ALL.get(0);

        controller.reserveDeck("Juan Perez", "1.234.567-9", LocalDate.of(2026, 10, 15), null, deck.id(), redirectAttributes, null);

        assertThat(redirectAttributes.getFlashAttributes().get("errorMessage")).isNotNull();
    }

    @Test
    void reserveDeckRejectsDateThatIsNoLongerRegistrable() {
        when(calendarService.getEvents(any(), any())).thenReturn(List.of());
        DeckReservaController controller = controller();
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();
        Deck deck = DeckCatalog.ALL.get(0);

        controller.reserveDeck("Juan Perez", "1.234.567-2", LocalDate.of(2026, 10, 15), null, deck.id(), redirectAttributes, null);

        assertThat(redirectAttributes.getFlashAttributes().get("errorMessage")).isNotNull();
    }

    @Test
    void reserveDeckRejectsWhenTheDateHasTheNoDecksMarker() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(noDecksDate("1", fecha)));
        EventSignupStore signupStore = new EventSignupStore();
        DeckReservationStore reservationStore = new DeckReservationStore();
        DeckReservaController controller = controllerWithStores(signupStore, reservationStore,
                fixedClockAt(LocalDate.of(2026, 10, 1)));
        Deck deck = DeckCatalog.ALL.get(0);
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        String view = controller.reserveDeck("Juan Perez", "1.234.567-2", fecha, null, deck.id(), redirectAttributes, null);

        assertThat(view).isEqualTo("redirect:/calendario/anotarse?fecha=" + fecha);
        assertThat(redirectAttributes.getFlashAttributes().get("errorMessage"))
                .isEqualTo("Para esta fecha no se pueden reservar mazos de la liga, tenes que llevar el tuyo.");
        assertThat(reservationStore.all()).isEmpty();
        assertThat(signupStore.all()).isEmpty();
    }

    @Test
    void reserveDeckRejectsUnknownDeckAndReturnsToTheDeckList() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", fecha)));
        DeckReservaController controller = controller(fixedClockAt(LocalDate.of(2026, 10, 1)));
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        String view = controller.reserveDeck("Juan Perez", "1.234.567-2", fecha, null, "no-existe", redirectAttributes, null);

        assertThat(view).isEqualTo("redirect:/calendario/anotarse/deck/reservar?fecha=" + fecha);
        assertThat(redirectAttributes.getFlashAttributes().get("errorMessage")).isNotNull();
        assertThat(redirectAttributes.getFlashAttributes().get("signupNombre")).isEqualTo("Juan Perez");
        assertThat(redirectAttributes.getFlashAttributes().get("signupCedula")).isEqualTo("12345672");
    }

    @Test
    void reserveDeckRejectsSecondReservationBySamePersonOnSameDate() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", fecha)));
        DeckReservationStore reservationStore = new DeckReservationStore();
        Deck deck = DeckCatalog.ALL.get(0);
        Deck otherDeck = DeckCatalog.ALL.get(1);
        reservationStore.reserve(new DeckReservation("12345672", "Juan Perez", deck.id(), deck.name(), fecha,
                LocalDateTime.now(), null, null, "1"));
        DeckReservaController controller = controllerWithStores(new EventSignupStore(), reservationStore,
                fixedClockAt(LocalDate.of(2026, 10, 1)));
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        String view = controller.reserveDeck("Juan Perez", "1.234.567-2", fecha, null, otherDeck.id(), redirectAttributes, null);

        assertThat(view).isEqualTo("redirect:/calendario/anotarse/deck/reservar?fecha=" + fecha);
        assertThat(redirectAttributes.getFlashAttributes().get("errorMessage")).isEqualTo("Ya tenes una reserva para esa fecha.");
        assertThat(reservationStore.all()).hasSize(1);
    }

    @Test
    void reserveDeckRejectsDeckAlreadyTakenByAnotherPerson() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", fecha)));
        DeckReservationStore reservationStore = new DeckReservationStore();
        Deck deck = DeckCatalog.ALL.get(0);
        reservationStore.reserve(new DeckReservation("41234563", "Otra Persona", deck.id(), deck.name(), fecha, LocalDateTime.now()));
        DeckReservaController controller = controllerWithStores(new EventSignupStore(), reservationStore,
                fixedClockAt(LocalDate.of(2026, 10, 1)));
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        String view = controller.reserveDeck("Juan Perez", "1.234.567-2", fecha, null, deck.id(), redirectAttributes, null);

        assertThat(view).isEqualTo("redirect:/calendario/anotarse/deck/reservar?fecha=" + fecha);
        assertThat(redirectAttributes.getFlashAttributes().get("errorMessage"))
                .isEqualTo("Ese mazo ya fue reservado para esa fecha. Elegi otro.");
        assertThat(reservationStore.all()).hasSize(1);
    }


    @Test
    void deckListForASignedInPlayerNeedsNoGuestDetails() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", fecha)));
        DeckReservaController controller = controller(fixedClockAt(LocalDate.of(2026, 10, 1)));
        Model model = new ConcurrentModel();

        String view = controller.deckList(fecha, null, model, googleUser("account-1", "Ana Gomez", "ana@example.com"));

        assertThat(view).isEqualTo("anotarse-deck-reservar");
        assertThat(model.getAttribute("nombre")).isEqualTo("Ana Gomez");
        assertThat(model.getAttribute("cedula")).isNull();
    }

    @Test
    void aSignedInPlayerReservesADeckWithTheirGoogleAccount() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", fecha)));
        EventSignupStore signupStore = new EventSignupStore();
        DeckReservationStore reservationStore = new DeckReservationStore();
        DeckReservaController controller = controllerWithStores(signupStore, reservationStore,
                fixedClockAt(LocalDate.of(2026, 10, 1)));
        Deck deck = DeckCatalog.ALL.get(0);
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        String view = controller.reserveDeck(null, null, fecha, null, deck.id(), redirectAttributes,
                googleUser("account-1", "Ana Gomez", "ana@example.com"));

        assertThat(view).isEqualTo("redirect:/calendario/anotarse?fecha=" + fecha);
        assertThat(redirectAttributes.getFlashAttributes().get("confirmedDeck")).isEqualTo(deck.name());
        assertThat(reservationStore.all()).singleElement().satisfies(reservation -> {
            assertThat(reservation.fullName()).isEqualTo("Ana Gomez");
            assertThat(reservation.cedula()).isNull();
            assertThat(reservation.googleId()).isEqualTo("account-1");
            assertThat(reservation.email()).isEqualTo("ana@example.com");
        });
        assertThat(signupStore.all()).singleElement()
                .satisfies(signup -> assertThat(signup.googleId()).isEqualTo("account-1"));
    }

    @Test
    void aGoogleAccountAndAGuestWithTheSameNameCanEachReserveADeck() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", fecha)));
        DeckReservationStore reservationStore = new DeckReservationStore();
        DeckReservaController controller = controllerWithStores(new EventSignupStore(), reservationStore,
                fixedClockAt(LocalDate.of(2026, 10, 1)));

        controller.reserveDeck("Juan Perez", "1.234.567-2", fecha, null, DeckCatalog.ALL.get(0).id(),
                new RedirectAttributesModelMap(), null);
        controller.reserveDeck(null, null, fecha, null, DeckCatalog.ALL.get(1).id(),
                new RedirectAttributesModelMap(), googleUser("account-1", "Juan Perez", "juan@example.com"));

        assertThat(reservationStore.all()).hasSize(2);
    }

    @Test
    void aDeckTakenByASignedInPlayerSendsThemBackToTheListWithoutGuestDetails() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", fecha)));
        Deck deck = DeckCatalog.ALL.get(0);
        DeckReservationStore reservationStore = new DeckReservationStore();
        reservationStore.reserve(new DeckReservation("41234563", "Otra Persona", deck.id(), deck.name(), fecha, LocalDateTime.now()));
        DeckReservaController controller = controllerWithStores(new EventSignupStore(), reservationStore,
                fixedClockAt(LocalDate.of(2026, 10, 1)));
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        String view = controller.reserveDeck(null, null, fecha, null, deck.id(), redirectAttributes,
                googleUser("account-1", "Ana Gomez", "ana@example.com"));

        assertThat(view).isEqualTo("redirect:/calendario/anotarse/deck/reservar?fecha=" + fecha);
        assertThat(redirectAttributes.getFlashAttributes()).doesNotContainKeys("signupNombre", "signupCedula");
    }

    private DeckReservaController controller() {
        return controller(Clock.systemDefaultZone());
    }

    private DeckReservaController controller(Clock clock) {
        return controllerWithStores(new EventSignupStore(), new DeckReservationStore(), clock);
    }

    private DeckReservaController controllerWithStores(EventSignupStore signupStore, DeckReservationStore reservationStore, Clock clock) {
        return new DeckReservaController(new SectionAccess(new SectionProperties()), clock, signupStore,
                reservationStore, stubDeckService(), new RegistrableDatesService(calendarService, clock),
                new WhatsAppLinkBuilder("59800000000", true));
    }

    // A fixed, non-network-dependent stand-in for MoxfieldDeckService, so
    // these tests keep using DeckCatalog.ALL as deterministic fixture data
    // without actually shelling out to curl.
    private MoxfieldDeckService stubDeckService() {
        return new MoxfieldDeckService() {
            @Override
            public List<Deck> getDecks() {
                return DeckCatalog.ALL;
            }
        };
    }

    private Clock fixedClockAt(LocalDate date) {
        ZoneId zone = ZoneId.of("America/Montevideo");
        return Clock.fixed(date.atStartOfDay(zone).toInstant(), zone);
    }

    private CalendarEvent officialDate(String id, LocalDate date) {
        return new CalendarEvent(id, "Fecha Oficial", null, null,
                date.atTime(19, 0), date.atTime(23, 0), false);
    }

    private CalendarEvent noDecksDate(String id, LocalDate date) {
        return new CalendarEvent(id, "Fecha Oficial [NoDecks]", null, null,
                date.atTime(19, 0), date.atTime(23, 0), false);
    }
}
