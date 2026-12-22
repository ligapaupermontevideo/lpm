package com.liga.calendario;

import com.liga.clasificacion.LeagueStandingsService;
import com.liga.cuenta.MisInscripcionesController;
import com.liga.mazos.Deck;
import com.liga.mazos.DeckCatalog;
import com.liga.mazos.DeckReservaController;
import com.liga.mazos.DeckReservationStore;
import com.liga.mazos.MoxfieldDeckService;
import com.liga.organizacion.OrganizacionController;
import com.liga.shared.HomeController;
import com.liga.shared.SectionAccess;
import com.liga.shared.SectionProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import java.util.Map;
import java.util.Set;

import static com.liga.shared.TestGoogleUsers.googleUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Saturdays: two events the same day, at two different stores, with the same title. */
class SeveralStoresTest {

    private static final ZoneId ZONE = ZoneId.of("America/Montevideo");
    private static final LocalDate SATURDAY = LocalDate.of(2027, 1, 23);
    private static final String GUEST = "12345672";
    private static final String OTHER_GUEST = "41234563";

    private final CalendarEvent morning = event("mulligan", 11, "Mulligan Center TCG, Eduardo Acevedo 1621, Montevideo");
    private final CalendarEvent afternoon = event("nextlevel", 15, "Next Level Collectibles, Blandengues 1513, Montevideo");

    private final GoogleCalendarService calendarService = mock(GoogleCalendarService.class);
    private final MoxfieldDeckService deckService = mock(MoxfieldDeckService.class);
    private final EventSignupStore signupStore = new EventSignupStore();
    private final DeckReservationStore reservationStore = new DeckReservationStore();
    private final SectionAccess sections = new SectionAccess(new SectionProperties());
    private final WhatsAppLinkBuilder whatsApp = new WhatsAppLinkBuilder("59800000000", false);
    private final Deck deck = DeckCatalog.ALL.get(0);
    private final Deck otherDeck = DeckCatalog.ALL.get(1);
    private final OidcUser ana = googleUser("account-ana", "Ana Gomez", "ana@example.com");

    private Clock clock = at(SATURDAY.minusDays(2), LocalTime.NOON);

    @BeforeEach
    void calendar() {
        // Not in time order, as calendars merged from several sources may come.
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(afternoon, morning));
        when(deckService.getDecks()).thenReturn(DeckCatalog.ALL);
    }

    @Test
    void theFormListsBothStoresWithTheirTimes() {
        assertThat(options(form(null, null))).extracting(EventOption::label).containsExactly(
                "Sábado 23 de enero · 11:00 · Mulligan Center TCG",
                "Sábado 23 de enero · 15:00 · Next Level Collectibles");
    }

    @Test
    void aLinkToTheDayAsksForTheStoreAndALinkToAnEventPreselectsIt() {
        Model byDay = form(SATURDAY, null);
        assertThat(byDay.getAttribute("chooseStore")).isEqualTo(true);
        assertThat(byDay.getAttribute("selectedEvent")).isNull();

        Model byEvent = form(null, "nextlevel");
        assertThat(byEvent.getAttribute("chooseStore")).isEqualTo(false);
        assertThat(byEvent.getAttribute("selectedEvent")).isEqualTo("nextlevel");
    }

    @Test
    void eachEventClosesAnHourAndAHalfBeforeItStarts() {
        clock = at(SATURDAY, LocalTime.of(9, 29));
        assertThat(options(form(null, null))).extracting(EventOption::eventId).containsExactly("mulligan", "nextlevel");

        clock = at(SATURDAY, LocalTime.of(9, 30));
        Model afternoonOnly = form(SATURDAY, null);
        assertThat(options(afternoonOnly)).extracting(EventOption::eventId).containsExactly("nextlevel");
        assertThat(afternoonOnly.getAttribute("selectedEvent")).isEqualTo("nextlevel");
        assertThat(signUp(GUEST, "mulligan").get("errorMessage")).isEqualTo("Esa fecha ya no esta disponible.");

        clock = at(SATURDAY, LocalTime.of(13, 30));
        assertThat(options(form(null, null))).isEmpty();
    }

    @Test
    void theSamePersonCanSignUpForBothStoresButOnlyOnceForEach() {
        assertThat(signUp(GUEST, "mulligan").get("confirmedDate"))
                .isEqualTo("Sábado 23 de enero · 11:00 · Mulligan Center TCG");
        assertThat(signUp(GUEST, "nextlevel").get("confirmedDate"))
                .isEqualTo("Sábado 23 de enero · 15:00 · Next Level Collectibles");
        assertThat(signUp(GUEST, "nextlevel").get("errorMessage")).isEqualTo("Ya estas anotado para esa fecha.");

        assertThat(signupStore.all()).extracting(EventSignup::venue)
                .containsExactly("Mulligan Center TCG", "Next Level Collectibles");
    }

    @Test
    void aDateAloneIsNotEnoughToSignUpOnADayWithTwoStores() {
        RedirectAttributesModelMap flash = new RedirectAttributesModelMap();

        signupController().signUp(GUEST, "Juan Perez", SATURDAY, null, "propio", flash, null);

        assertThat(flash.getFlashAttributes()).containsKey("errorMessage");
        assertThat(signupStore.all()).isEmpty();
    }

    @Test
    void aDeckCanBeReservedOnlyOncePerDayEvenByTheSamePerson() {
        reserve(GUEST, "mulligan", deck);

        for (String cedula : List.of(OTHER_GUEST, GUEST)) {
            assertThat(takenDecks(cedula, "nextlevel")).containsExactly(deck.id());
            assertThat(reserve(cedula, "nextlevel", deck).get("errorMessage"))
                    .isEqualTo("Ese mazo ya fue reservado para esa fecha. Elegi otro.");
        }
        assertThat(signupStore.all()).hasSize(1);

        assertThat(reserve(GUEST, "nextlevel", otherDeck).get("confirmedDeck")).isEqualTo(otherDeck.name());
        assertThat(reservationStore.all()).hasSize(2);
    }

    @Test
    void cancellingOneStoreKeepsTheOtherAndItsDeck() {
        reserveAs(ana, "mulligan", deck);
        reserveAs(ana, "nextlevel", otherDeck);

        Map<String, ?> first = cancel("mulligan");
        assertThat(first.get("cancelledDate")).isEqualTo("Sábado 23 de enero · 11:00 · Mulligan Center TCG");
        assertThat(first.get("freedDeck")).isEqualTo(deck.name());
        assertThat(signupStore.all()).extracting(EventSignup::eventId).containsExactly("nextlevel");
        assertThat(takenDecks(OTHER_GUEST, "mulligan")).containsExactly(otherDeck.id());

        assertThat(cancel("nextlevel").get("freedDeck")).isEqualTo(otherDeck.name());
        assertThat(reservationStore.all()).isEmpty();
    }

    @Test
    void cancellingAlsoClosesAnHourAndAHalfBeforeEachEvent() {
        reserveAs(ana, "mulligan", deck);
        reserveAs(ana, "nextlevel", otherDeck);
        clock = at(SATURDAY, LocalTime.of(9, 30));

        assertThat((String) cancel("mulligan").get("errorMessage")).contains("ya no se puede cancelar");
        assertThat(cancel("nextlevel").get("cancelledDate")).isNotNull();
        assertThat(signupStore.all()).extracting(EventSignup::eventId).containsExactly("mulligan");
    }

    @Test
    void theCalendarAndTheOrganizersPanelSeparateTheStores() {
        signUp(GUEST, "mulligan");
        signUp(OTHER_GUEST, "nextlevel");
        // Saved before the form asked for the store.
        signupStore.signUp(new EventSignup("23456781", "Pedro Viejo", SATURDAY, "Fecha Oficial", LocalDateTime.now()));

        Model calendar = new ConcurrentModel();
        new CalendarController(calendarService, sections, clock, signupStore, reservationStore, dates())
                .index(2027, 1, calendar);
        @SuppressWarnings("unchecked")
        var byDate = (Map<LocalDate, List<CalendarController.AttendeeGroup>>) calendar.getAttribute("signupsByDate");
        assertThat(byDate.get(SATURDAY)).extracting(CalendarController.AttendeeGroup::place).containsExactly(
                "11:00 · Mulligan Center TCG", "15:00 · Next Level Collectibles", "Sin tienda elegida");
        assertThat(byDate.get(SATURDAY)).allSatisfy(group -> assertThat(group.attendees()).hasSize(1));

        Model panel = new ConcurrentModel();
        new OrganizacionController(clock, signupStore, reservationStore, dates()).panel(panel);
        @SuppressWarnings("unchecked")
        var groups = (List<OrganizacionController.DateGroup>) panel.getAttribute("dates");
        assertThat(groups).extracting(OrganizacionController.DateGroup::place).containsExactly(
                "11:00 · Mulligan Center TCG", "15:00 · Next Level Collectibles", "Sin tienda elegida");
    }

    @Test
    void theHomePageShowsTheOtherStoreAmongTheUpcomingDates() {
        signUp(GUEST, "nextlevel");
        Model model = new ConcurrentModel();

        new HomeController(sections, dates(), signupStore, deckService, mock(LeagueStandingsService.class)).home(model);

        assertThat(model.getAttribute("nextEvent")).isSameAs(morning);
        assertThat(model.getAttribute("nextSignups")).isEqualTo(0L);
        assertThat(model.getAttribute("nextSignupUrl"))
                .isEqualTo("/calendario/anotarse?fecha=2027-01-23&evento=mulligan");
        @SuppressWarnings("unchecked")
        var upcoming = (List<HomeController.UpcomingDateView>) model.getAttribute("upcomingDates");
        assertThat(upcoming).singleElement().satisfies(date -> {
            assertThat(date.place()).isEqualTo("15:00 · Next Level Collectibles");
            assertThat(date.registrable()).isTrue();
            assertThat(date.signups()).isEqualTo(1);
        });
    }

    @Test
    void signupsFollowTheStoreWhenItsEventIsRecreatedInTheCalendar() {
        signUp(GUEST, "mulligan");
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(
                event("mulligan-again", 11, morning.getLocation()), afternoon));

        assertThat(signUp(GUEST, "mulligan-again").get("errorMessage")).isEqualTo("Ya estas anotado para esa fecha.");
        assertThat(signUp(GUEST, "nextlevel").get("confirmedDate")).isNotNull();
    }

    @Test
    void signupsForAStoreThatDroppedOutAreNotCountedForTheOther() {
        signUp(GUEST, "mulligan");
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(afternoon));

        assertThat(signupStore.countFor(dates().schedule().open().get(0))).isZero();
        assertThat(dates().schedule().group(signupStore.all())).singleElement()
                .satisfies(group -> assertThat(group.placeLabel()).isEqualTo("11:00 · Mulligan Center TCG"));
    }

    @Test
    void anAllDayEntryIsNotAnEventToSignUpForWhenTheDayHasOneWithATime() {
        CalendarEvent seasonStart = new CalendarEvent("start", "Comienzo Temporada Verano 27", null, null,
                SATURDAY.atStartOfDay(), SATURDAY.plusDays(1).atStartOfDay(), true);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(seasonStart, morning));
        assertThat(options(form(null, null))).extracting(EventOption::eventId).containsExactly("mulligan");

        when(calendarService.getEvents(any(), any())).thenReturn(List.of(seasonStart));
        clock = at(SATURDAY, LocalTime.of(17, 59));
        assertThat(options(form(null, null))).extracting(EventOption::label).containsExactly("Sábado 23 de enero");
        clock = at(SATURDAY, LocalTime.of(18, 0));
        assertThat(options(form(null, null))).isEmpty();
    }

    private Model form(LocalDate fecha, String evento) {
        Model model = new ConcurrentModel();
        signupController().signupForm(fecha, evento, model);
        return model;
    }

    @SuppressWarnings("unchecked")
    private static List<EventOption> options(Model model) {
        return (List<EventOption>) model.getAttribute("availableEvents");
    }

    private Map<String, ?> signUp(String cedula, String evento) {
        RedirectAttributesModelMap flash = new RedirectAttributesModelMap();
        signupController().signUp(cedula, "Juan Perez", null, evento, "propio", flash, null);
        return flash.getFlashAttributes();
    }

    private Map<String, ?> reserve(String cedula, String evento, Deck deck) {
        RedirectAttributesModelMap flash = new RedirectAttributesModelMap();
        deckController().reserveDeck("Juan Perez", cedula, null, evento, deck.id(), flash, null);
        return flash.getFlashAttributes();
    }

    private void reserveAs(OidcUser user, String evento, Deck deck) {
        deckController().reserveDeck(null, null, null, evento, deck.id(), new RedirectAttributesModelMap(), user);
    }

    @SuppressWarnings("unchecked")
    private Set<String> takenDecks(String cedula, String evento) {
        Model model = new ConcurrentModel();
        model.addAttribute("signupNombre", "Juan Perez");
        model.addAttribute("signupCedula", cedula);
        deckController().deckList(null, evento, model, null);
        return (Set<String>) model.getAttribute("reservedDeckIds");
    }

    private Map<String, ?> cancel(String evento) {
        RedirectAttributesModelMap flash = new RedirectAttributesModelMap();
        new MisInscripcionesController(sections, clock, signupStore, reservationStore, dates())
                .cancel(SATURDAY, evento, flash, ana);
        return flash.getFlashAttributes();
    }

    private AnotarseController signupController() {
        return new AnotarseController(sections, clock, signupStore, dates(), whatsApp);
    }

    private DeckReservaController deckController() {
        return new DeckReservaController(sections, clock, signupStore, reservationStore, deckService, dates(), whatsApp);
    }

    private RegistrableDatesService dates() {
        return new RegistrableDatesService(calendarService, clock);
    }

    private static Clock at(LocalDate date, LocalTime time) {
        return Clock.fixed(LocalDateTime.of(date, time).atZone(ZONE).toInstant(), ZONE);
    }

    private static CalendarEvent event(String id, int hour, String location) {
        return new CalendarEvent(id, "Fecha Oficial", null, location,
                SATURDAY.atTime(hour, 0), SATURDAY.atTime(hour + 4, 0), false);
    }
}
