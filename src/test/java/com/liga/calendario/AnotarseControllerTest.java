package com.liga.calendario;

import com.liga.shared.SectionAccess;
import com.liga.shared.SectionProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static com.liga.shared.TestGoogleUsers.googleUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AnotarseControllerTest {

    @Mock
    private GoogleCalendarService calendarService;

    @Test
    void signUpSucceedsForAPinnedDateOutsideTheNearestWeek() {
        LocalDate thisWeekDate = LocalDate.of(2026, 11, 4);
        LocalDate pinnedDate = LocalDate.of(2026, 11, 20);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(
                officialDate("1", thisWeekDate), pinnedDate("2", pinnedDate)));
        EventSignupStore store = new EventSignupStore();
        AnotarseController controller = controllerWithStore(store, fixedClockAt(LocalDate.of(2026, 11, 2)));
        var redirectAttributes = new RedirectAttributesModelMap();

        controller.signUp("12345672", "Juan Perez", pinnedDate, null, "propio", redirectAttributes, null);

        assertThat(store.all()).hasSize(1);
        assertThat(store.all().get(0).eventTitle()).isEqualTo("Torneo Especial");
    }

    @Test
    void signupFormExposesEveryUpcomingSingleDayOfficialDate() {
        CalendarEvent event = new CalendarEvent("1", "Fecha Oficial", null, null,
                LocalDateTime.of(2026, 10, 15, 19, 30),
                LocalDateTime.of(2026, 10, 15, 23, 30), false);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(event));
        AnotarseController controller = controller(fixedClockAt(LocalDate.of(2026, 10, 1)));
        Model model = new ConcurrentModel();

        String view = controller.signupForm(null, null, model);

        assertThat(view).isEqualTo("anotarse");
        @SuppressWarnings("unchecked")
        List<EventOption> dates =
                (List<EventOption>) model.getAttribute("availableEvents");
        assertThat(dates).extracting(EventOption::value).containsExactly(LocalDate.of(2026, 10, 15));
    }

    @Test
    void signupFormOnlyIncludesTheNearestRegistrableWeek() {
        LocalDate thisWeekDate = LocalDate.of(2026, 11, 4);
        LocalDate nextWeekDate = LocalDate.of(2026, 11, 11);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(
                officialDate("1", thisWeekDate), officialDate("2", nextWeekDate)));
        AnotarseController controller = controller(fixedClockAt(LocalDate.of(2026, 11, 2)));
        Model model = new ConcurrentModel();

        controller.signupForm(null, null, model);

        assertThat(signupDateValues(model)).containsExactly(thisWeekDate);
    }

    @Test
    void sameDayDateIsRegistrableBeforeTheCutoff() {
        LocalDate sameDay = LocalDate.of(2026, 11, 14);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", sameDay)));
        AnotarseController controller = controller(fixedClockAt(sameDay, LocalTime.of(17, 59)));
        Model model = new ConcurrentModel();

        controller.signupForm(null, null, model);

        assertThat(signupDateValues(model)).containsExactly(sameDay);
    }

    @Test
    void sameDayDateIsNotRegistrableAfterTheCutoff() {
        LocalDate sameDay = LocalDate.of(2026, 11, 14);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", sameDay)));
        AnotarseController controller = controller(fixedClockAt(sameDay, LocalTime.of(18, 0)));
        Model model = new ConcurrentModel();

        controller.signupForm(null, null, model);

        assertThat(signupDateValues(model)).isEmpty();
    }

    @Test
    void signupFormExposesTheRequestedDateForPreselection() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", fecha)));
        AnotarseController controller = controller(fixedClockAt(LocalDate.of(2026, 10, 1)));
        Model model = new ConcurrentModel();

        controller.signupForm(fecha, null, model);

        assertThat(model.getAttribute("selectedEvent")).isEqualTo("1");
    }

    @Test
    void signupFormIsNotFoundWhenTheSectionIsDisabled() {
        SectionProperties properties = new SectionProperties();
        properties.setEnabled(Map.of("calendario", false));
        AnotarseController controller = new AnotarseController(new SectionAccess(properties), Clock.systemDefaultZone(),
                new EventSignupStore(), new RegistrableDatesService(calendarService, Clock.systemDefaultZone()),
                new WhatsAppLinkBuilder("59800000000", true));

        assertThatThrownBy(() -> controller.signupForm(null, null, new ConcurrentModel()))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void signUpWithOwnDeckChoiceConfirmsImmediatelyWithoutADeck() {
        CalendarEvent event = new CalendarEvent("1", "Fecha Oficial", null, null,
                LocalDateTime.of(2026, 10, 15, 19, 30),
                LocalDateTime.of(2026, 10, 15, 23, 30), false);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(event));
        EventSignupStore store = new EventSignupStore();
        AnotarseController controller = controllerWithStore(store, fixedClockAt(LocalDate.of(2026, 10, 1)));
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();
        LocalDate fecha = LocalDate.of(2026, 10, 15);

        String view = controller.signUp("1.234.567-2", "Juan Perez", fecha, null, "propio", redirectAttributes, null);

        assertThat(view).isEqualTo("redirect:/calendario/anotarse?fecha=" + fecha);
        assertThat(store.all()).hasSize(1);
        assertThat(store.all().get(0).cedula()).isEqualTo("12345672");
        assertThat(redirectAttributes.getFlashAttributes().get("confirmedDate")).isNotNull();
        assertThat(redirectAttributes.getFlashAttributes()).doesNotContainKey("confirmedDeck");
        assertThat((String) redirectAttributes.getFlashAttributes().get("whatsappUrl"))
                .startsWith("https://wa.me/59800000000?text=")
                .contains("Lleva+su+propio+mazo");
        assertThat(redirectAttributes.getFlashAttributes()).doesNotContainKey("errorMessage");
    }

    @Test
    void signUpOmitsWhatsappUrlWhenWhatsappIsDisabled() {
        CalendarEvent event = new CalendarEvent("1", "Fecha Oficial", null, null,
                LocalDateTime.of(2026, 10, 15, 19, 30),
                LocalDateTime.of(2026, 10, 15, 23, 30), false);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(event));
        Clock clock = fixedClockAt(LocalDate.of(2026, 10, 1));
        AnotarseController controller = new AnotarseController(new SectionAccess(new SectionProperties()), clock,
                new EventSignupStore(), new RegistrableDatesService(calendarService, clock),
                new WhatsAppLinkBuilder("59800000000", false));
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();
        LocalDate fecha = LocalDate.of(2026, 10, 15);

        controller.signUp("1.234.567-2", "Juan Perez", fecha, null, "propio", redirectAttributes, null);

        assertThat(redirectAttributes.getFlashAttributes().get("confirmedDate")).isNotNull();
        assertThat(redirectAttributes.getFlashAttributes()).doesNotContainKey("whatsappUrl");
    }

    @Test
    void signUpWithReservarChoiceRedirectsToTheDeckListWithoutSigningUpYet() {
        CalendarEvent event = new CalendarEvent("1", "Fecha Oficial", null, null,
                LocalDateTime.of(2026, 10, 15, 19, 30),
                LocalDateTime.of(2026, 10, 15, 23, 30), false);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(event));
        EventSignupStore store = new EventSignupStore();
        AnotarseController controller = controllerWithStore(store, fixedClockAt(LocalDate.of(2026, 10, 1)));
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();
        LocalDate fecha = LocalDate.of(2026, 10, 15);

        String view = controller.signUp("1.234.567-2", "Juan Perez", fecha, null, "reservar", redirectAttributes, null);

        assertThat(view).isEqualTo("redirect:/calendario/anotarse/deck/reservar?fecha=" + fecha);
        // Choosing "reservar" doesn't count as attending yet — only
        // finishing the deck pick (reserveDeck) does.
        assertThat(store.all()).isEmpty();
        assertThat(redirectAttributes.getFlashAttributes().get("signupNombre")).isEqualTo("Juan Perez");
        assertThat(redirectAttributes.getFlashAttributes().get("signupCedula")).isEqualTo("12345672");
        assertThat(redirectAttributes.getFlashAttributes()).doesNotContainKey("errorMessage");
    }

    @Test
    void signUpRejectsReservarChoiceWhenAlreadySignedUp() {
        CalendarEvent event = new CalendarEvent("1", "Fecha Oficial", null, null,
                LocalDateTime.of(2026, 10, 15, 19, 30),
                LocalDateTime.of(2026, 10, 15, 23, 30), false);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(event));
        EventSignupStore store = new EventSignupStore();
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        store.signUp(new EventSignup("12345672", "Juan Perez", fecha, "Fecha Oficial", LocalDateTime.now()));
        AnotarseController controller = controllerWithStore(store, fixedClockAt(LocalDate.of(2026, 10, 1)));
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        String view = controller.signUp("1.234.567-2", "Juan Perez", fecha, null, "reservar", redirectAttributes, null);

        assertThat(view).isEqualTo("redirect:/calendario/anotarse?fecha=" + fecha);
        assertThat(redirectAttributes.getFlashAttributes().get("errorMessage")).isEqualTo("Ya estas anotado para esa fecha.");
    }

    @Test
    void signUpWithReservarChoiceIsRejectedForANoDecksDate() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(noDecksDate("1", fecha)));
        EventSignupStore store = new EventSignupStore();
        AnotarseController controller = controllerWithStore(store, fixedClockAt(LocalDate.of(2026, 10, 1)));
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        String view = controller.signUp("1.234.567-2", "Juan Perez", fecha, null, "reservar", redirectAttributes, null);

        assertThat(view).isEqualTo("redirect:/calendario/anotarse?fecha=" + fecha);
        assertThat(redirectAttributes.getFlashAttributes().get("errorMessage"))
                .isEqualTo("Para esta fecha no se pueden reservar mazos de la liga, tenes que llevar el tuyo.");
        assertThat(store.all()).isEmpty();
    }

    @Test
    void signUpWithOwnDeckChoiceStillWorksForANoDecksDate() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(noDecksDate("1", fecha)));
        EventSignupStore store = new EventSignupStore();
        AnotarseController controller = controllerWithStore(store, fixedClockAt(LocalDate.of(2026, 10, 1)));
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        controller.signUp("1.234.567-2", "Juan Perez", fecha, null, "propio", redirectAttributes, null);

        assertThat(store.all()).hasSize(1);
        assertThat(redirectAttributes.getFlashAttributes()).doesNotContainKey("errorMessage");
    }

    @Test
    void signUpRejectsBlankName() {
        EventSignupStore store = new EventSignupStore();
        AnotarseController controller = controllerWithStore(store, Clock.systemDefaultZone());
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        controller.signUp("1.234.567-2", "  ", LocalDate.of(2026, 10, 15), null, "propio", redirectAttributes, null);

        assertThat(redirectAttributes.getFlashAttributes().get("errorMessage")).isNotNull();
        assertThat(store.all()).isEmpty();
    }

    @Test
    void signUpRejectsInvalidCedula() {
        EventSignupStore store = new EventSignupStore();
        AnotarseController controller = controllerWithStore(store, Clock.systemDefaultZone());
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        controller.signUp("1.234.567-9", "Juan Perez", LocalDate.of(2026, 10, 15), null, "propio", redirectAttributes, null);

        assertThat(redirectAttributes.getFlashAttributes().get("errorMessage")).isNotNull();
        assertThat(store.all()).isEmpty();
    }

    @Test
    void signUpRejectsDateThatIsNoLongerRegistrable() {
        when(calendarService.getEvents(any(), any())).thenReturn(List.of());
        EventSignupStore store = new EventSignupStore();
        AnotarseController controller = controllerWithStore(store, Clock.systemDefaultZone());
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        controller.signUp("1.234.567-2", "Juan Perez", LocalDate.of(2026, 10, 15), null, "propio", redirectAttributes, null);

        assertThat(redirectAttributes.getFlashAttributes().get("errorMessage")).isNotNull();
        assertThat(store.all()).isEmpty();
    }

    @Test
    void signUpAllowsSameDayBeforeTheCutoff() {
        LocalDate sameDay = LocalDate.of(2026, 11, 14);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", sameDay)));
        EventSignupStore store = new EventSignupStore();
        AnotarseController controller = controllerWithStore(store, fixedClockAt(sameDay, LocalTime.of(17, 59)));
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        String view = controller.signUp("1.234.567-2", "Juan Perez", sameDay, null, "propio", redirectAttributes, null);

        assertThat(view).isEqualTo("redirect:/calendario/anotarse?fecha=" + sameDay);
        assertThat(store.all()).hasSize(1);
        assertThat(redirectAttributes.getFlashAttributes()).doesNotContainKey("errorMessage");
    }

    @Test
    void signUpRejectsSameDayAtOrAfterTheCutoff() {
        LocalDate sameDay = LocalDate.of(2026, 11, 14);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", sameDay)));
        EventSignupStore store = new EventSignupStore();
        AnotarseController controller = controllerWithStore(store, fixedClockAt(sameDay, LocalTime.of(18, 0)));
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        controller.signUp("1.234.567-2", "Juan Perez", sameDay, null, "propio", redirectAttributes, null);

        assertThat(redirectAttributes.getFlashAttributes().get("errorMessage")).isNotNull();
        assertThat(store.all()).isEmpty();
    }

    @Test
    void signUpRejectsDateOutsideTheNearestWeek() {
        LocalDate thisWeekDate = LocalDate.of(2026, 11, 4);
        LocalDate nextWeekDate = LocalDate.of(2026, 11, 11);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(
                officialDate("1", thisWeekDate), officialDate("2", nextWeekDate)));
        EventSignupStore store = new EventSignupStore();
        AnotarseController controller = controllerWithStore(store, fixedClockAt(LocalDate.of(2026, 11, 2)));
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        controller.signUp("1.234.567-2", "Juan Perez", nextWeekDate, null, "propio", redirectAttributes, null);

        assertThat(redirectAttributes.getFlashAttributes().get("errorMessage")).isNotNull();
        assertThat(store.all()).isEmpty();
    }

    @Test
    void signUpRejectsSecondSignupBySamePersonOnSameDate() {
        CalendarEvent event = new CalendarEvent("1", "Fecha Oficial", null, null,
                LocalDateTime.of(2026, 10, 15, 19, 30),
                LocalDateTime.of(2026, 10, 15, 23, 30), false);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(event));
        EventSignupStore store = new EventSignupStore();
        AnotarseController controller = controllerWithStore(store, fixedClockAt(LocalDate.of(2026, 10, 1)));
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        controller.signUp("1.234.567-2", "Juan Perez", fecha, null, "propio", new RedirectAttributesModelMap(), null);
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        controller.signUp("1.234.567-2", "Juan Perez", fecha, null, "propio", redirectAttributes, null);

        assertThat(redirectAttributes.getFlashAttributes().get("errorMessage")).isEqualTo("Ya estas anotado para esa fecha.");
        assertThat(store.all()).hasSize(1);
    }

    @Test
    void signUpIsRejectedWhenTheSectionIsDisabled() {
        SectionProperties properties = new SectionProperties();
        properties.setEnabled(Map.of("calendario", false));
        EventSignupStore store = new EventSignupStore();
        AnotarseController controller = new AnotarseController(new SectionAccess(properties), Clock.systemDefaultZone(),
                store, new RegistrableDatesService(calendarService, Clock.systemDefaultZone()),
                new WhatsAppLinkBuilder("59800000000", true));
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        assertThatThrownBy(() -> controller.signUp("1.234.567-2", "Juan Perez", LocalDate.of(2026, 10, 15), null, "propio", redirectAttributes, null))
                .isInstanceOf(ResponseStatusException.class);
        assertThat(store.all()).isEmpty();
    }


    @Test
    void aSignedInPlayerSignsUpWithTheirGoogleAccountWithoutTypingAnything() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", fecha)));
        EventSignupStore store = new EventSignupStore();
        AnotarseController controller = controllerWithStore(store, fixedClockAt(LocalDate.of(2026, 10, 1)));
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        String view = controller.signUp(null, null, fecha, null, "propio", redirectAttributes,
                googleUser("account-1", "Ana Gomez", "ana@example.com"));

        assertThat(view).isEqualTo("redirect:/calendario/anotarse?fecha=" + fecha);
        assertThat(redirectAttributes.getFlashAttributes()).containsKey("confirmedDate");
        assertThat(store.all()).singleElement().satisfies(signup -> {
            assertThat(signup.fullName()).isEqualTo("Ana Gomez");
            assertThat(signup.cedula()).isNull();
            assertThat(signup.googleId()).isEqualTo("account-1");
            assertThat(signup.email()).isEqualTo("ana@example.com");
        });
    }

    @Test
    void aSignedInPlayerIgnoresAnyNameOrCedulaSentAlong() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", fecha)));
        EventSignupStore store = new EventSignupStore();
        AnotarseController controller = controllerWithStore(store, fixedClockAt(LocalDate.of(2026, 10, 1)));

        controller.signUp("no es una cedula", "Otro Nombre", fecha, null, "propio", new RedirectAttributesModelMap(),
                googleUser("account-1", "Ana Gomez", "ana@example.com"));

        assertThat(store.all()).singleElement().satisfies(signup -> {
            assertThat(signup.fullName()).isEqualTo("Ana Gomez");
            assertThat(signup.cedula()).isNull();
        });
    }

    @Test
    void aGoogleAccountCannotSignUpTwiceButIsNotMatchedWithGuestSignups() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", fecha)));
        EventSignupStore store = new EventSignupStore();
        AnotarseController controller = controllerWithStore(store, fixedClockAt(LocalDate.of(2026, 10, 1)));
        var account = googleUser("account-1", "Juan Perez", "juan@example.com");
        controller.signUp("1.234.567-2", "Juan Perez", fecha, null, "propio", new RedirectAttributesModelMap(), null);
        controller.signUp(null, null, fecha, null, "propio", new RedirectAttributesModelMap(), account);
        RedirectAttributesModelMap again = new RedirectAttributesModelMap();

        controller.signUp(null, null, fecha, null, "propio", again, account);

        assertThat(again.getFlashAttributes().get("errorMessage")).isEqualTo("Ya estas anotado para esa fecha.");
        assertThat(store.all()).hasSize(2);
    }

    @Test
    void aSignedInPlayerChoosingToReserveGoesToTheDeckListWithoutCarryingGuestDetails() {
        LocalDate fecha = LocalDate.of(2026, 10, 15);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(officialDate("1", fecha)));
        EventSignupStore store = new EventSignupStore();
        AnotarseController controller = controllerWithStore(store, fixedClockAt(LocalDate.of(2026, 10, 1)));
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        String view = controller.signUp(null, null, fecha, null, "reservar", redirectAttributes,
                googleUser("account-1", "Ana Gomez", "ana@example.com"));

        assertThat(view).isEqualTo("redirect:/calendario/anotarse/deck/reservar?fecha=" + fecha);
        assertThat(redirectAttributes.getFlashAttributes()).doesNotContainKeys("signupNombre", "signupCedula");
        assertThat(store.all()).isEmpty();
    }

    private AnotarseController controller() {
        return controller(Clock.systemDefaultZone());
    }

    private AnotarseController controller(Clock clock) {
        return controllerWithStore(new EventSignupStore(), clock);
    }

    private AnotarseController controllerWithStore(EventSignupStore store, Clock clock) {
        return new AnotarseController(new SectionAccess(new SectionProperties()), clock, store,
                new RegistrableDatesService(calendarService, clock), new WhatsAppLinkBuilder("59800000000", true));
    }

    private Clock fixedClockAt(LocalDate date) {
        ZoneId zone = ZoneId.of("America/Montevideo");
        return Clock.fixed(date.atStartOfDay(zone).toInstant(), zone);
    }

    private Clock fixedClockAt(LocalDate date, LocalTime time) {
        ZoneId zone = ZoneId.of("America/Montevideo");
        return Clock.fixed(LocalDateTime.of(date, time).atZone(zone).toInstant(), zone);
    }

    private CalendarEvent officialDate(String id, LocalDate date) {
        return new CalendarEvent(id, "Fecha Oficial", null, null,
                date.atTime(19, 30), date.atTime(23, 0), false);
    }

    private CalendarEvent pinnedDate(String id, LocalDate date) {
        return new CalendarEvent(id, "Torneo Especial [Especial]", null, null,
                date.atTime(19, 30), date.atTime(23, 0), false);
    }

    private CalendarEvent noDecksDate(String id, LocalDate date) {
        return new CalendarEvent(id, "Fecha Oficial [NoDecks]", null, null,
                date.atTime(19, 30), date.atTime(23, 0), false);
    }

    private List<LocalDate> signupDateValues(Model model) {
        @SuppressWarnings("unchecked")
        List<EventOption> dates = (List<EventOption>) model.getAttribute("availableEvents");
        return dates.stream().map(EventOption::value).toList();
    }
}
