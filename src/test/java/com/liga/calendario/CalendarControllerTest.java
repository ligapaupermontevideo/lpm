package com.liga.calendario;

import com.liga.mazos.Deck;
import com.liga.mazos.DeckCatalog;
import com.liga.mazos.DeckReservation;
import com.liga.mazos.DeckReservationStore;
import com.liga.mazos.MoxfieldDeckService;
import com.liga.shared.SectionAccess;
import com.liga.shared.SectionProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CalendarControllerTest {

    @Mock
    private GoogleCalendarService calendarService;

    @Test
    void indexWithoutParamsUsesCurrentMonth() {
        when(calendarService.getEvents(any(), any())).thenReturn(List.of());
        Clock clock = fixedClockAt(LocalDate.of(2026, 10, 15));
        CalendarController controller = controller(clock);
        Model model = new ConcurrentModel();

        String view = controller.index(null, null, model);

        YearMonth now = YearMonth.of(2026, 10);
        assertThat(view).isEqualTo("index");
        assertThat(((CalendarMonthView) model.getAttribute("month")).getLabel()).isEqualTo("Octubre 2026");
        assertThat(model.getAttribute("prevYear")).isEqualTo(now.minusMonths(1).getYear());
        assertThat(model.getAttribute("prevMonth")).isEqualTo(now.minusMonths(1).getMonthValue());
        assertThat(model.getAttribute("nextYear")).isEqualTo(now.plusMonths(1).getYear());
        assertThat(model.getAttribute("nextMonth")).isEqualTo(now.plusMonths(1).getMonthValue());
    }

    @Test
    void indexWithExplicitYearAndMonthUsesThatMonth() {
        when(calendarService.getEvents(any(), any())).thenReturn(List.of());
        CalendarController controller = controller();
        Model model = new ConcurrentModel();

        controller.index(2026, 10, model);

        assertThat(((CalendarMonthView) model.getAttribute("month")).getLabel()).isEqualTo("Octubre 2026");
        assertThat(model.getAttribute("prevYear")).isEqualTo(2026);
        assertThat(model.getAttribute("prevMonth")).isEqualTo(9);
        assertThat(model.getAttribute("nextYear")).isEqualTo(2026);
        assertThat(model.getAttribute("nextMonth")).isEqualTo(11);
    }

    @Test
    void indexRollsOverToNextYearInDecember() {
        when(calendarService.getEvents(any(), any())).thenReturn(List.of());
        CalendarController controller = controller();
        Model model = new ConcurrentModel();

        controller.index(2026, 12, model);

        assertThat(model.getAttribute("prevYear")).isEqualTo(2026);
        assertThat(model.getAttribute("prevMonth")).isEqualTo(11);
        assertThat(model.getAttribute("nextYear")).isEqualTo(2027);
        assertThat(model.getAttribute("nextMonth")).isEqualTo(1);
    }

    @Test
    void indexRollsOverToPreviousYearInJanuary() {
        when(calendarService.getEvents(any(), any())).thenReturn(List.of());
        CalendarController controller = controller();
        Model model = new ConcurrentModel();

        controller.index(2026, 1, model);

        assertThat(model.getAttribute("prevYear")).isEqualTo(2025);
        assertThat(model.getAttribute("prevMonth")).isEqualTo(12);
        assertThat(model.getAttribute("nextYear")).isEqualTo(2026);
        assertThat(model.getAttribute("nextMonth")).isEqualTo(2);
    }

    @Test
    void indexFetchesEventsForTheDisplayedGridRange() {
        when(calendarService.getEvents(any(), any())).thenReturn(List.of());
        CalendarController controller = controller();
        Model model = new ConcurrentModel();

        controller.index(2026, 10, model);

        ArgumentCaptor<LocalDate> fromCaptor = ArgumentCaptor.forClass(LocalDate.class);
        ArgumentCaptor<LocalDate> toCaptor = ArgumentCaptor.forClass(LocalDate.class);
        // index() fetches twice: once for the displayed grid range, and once
        // (inside buildSignupUrls/registrableEventsByDate) over a 12-month
        // horizon to find the nearest registrable week — only the first
        // call's range is this test's concern.
        verify(calendarService, org.mockito.Mockito.atLeastOnce()).getEvents(fromCaptor.capture(), toCaptor.capture());

        LocalDate[] expected = CalendarGridBuilder.gridRange(YearMonth.of(2026, 10));
        assertThat(fromCaptor.getAllValues()).contains(expected[0]);
        assertThat(toCaptor.getAllValues()).contains(expected[1]);
    }

    @Test
    void indexPlacesFetchedEventsIntoTheMonthView() {
        CalendarEvent event = new CalendarEvent("1", "Fecha", null, null,
                LocalDateTime.of(2026, 10, 15, 19, 30),
                LocalDateTime.of(2026, 10, 15, 23, 30), false);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(event));
        CalendarController controller = controller();
        Model model = new ConcurrentModel();

        controller.index(2026, 10, model);

        CalendarMonthView month = (CalendarMonthView) model.getAttribute("month");
        boolean found = month.getWeeks().stream()
                .flatMap(List::stream)
                .anyMatch(day -> day.getEvents().contains(event));
        assertThat(found).isTrue();
    }

    @Test
    void indexBuildsASignupLinkForAnUpcomingSingleDayEvent() {
        CalendarEvent event = new CalendarEvent("1", "Fecha Oficial", null, null,
                LocalDateTime.of(2026, 10, 15, 19, 30),
                LocalDateTime.of(2026, 10, 15, 23, 30), false);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(event));
        CalendarController controller = controller(fixedClockAt(LocalDate.of(2026, 10, 1)));
        Model model = new ConcurrentModel();

        controller.index(2026, 10, model);

        @SuppressWarnings("unchecked")
        Map<LocalDate, String> signupUrls = (Map<LocalDate, String>) model.getAttribute("signupUrls");
        assertThat(signupUrls).containsEntry(LocalDate.of(2026, 10, 15), "/calendario/anotarse?fecha=2026-10-15");
    }

    @Test
    void indexOmitsSignupLinksForMultiDaySeasonReferenceEvents() {
        CalendarEvent season = new CalendarEvent("1", "Temporada Primavera 26", null, null,
                LocalDateTime.of(2026, 10, 1, 0, 0),
                LocalDateTime.of(2026, 11, 1, 0, 0), true);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(season));
        CalendarController controller = controller(fixedClockAt(LocalDate.of(2026, 10, 1)));
        Model model = new ConcurrentModel();

        controller.index(2026, 10, model);

        @SuppressWarnings("unchecked")
        Map<LocalDate, String> signupUrls = (Map<LocalDate, String>) model.getAttribute("signupUrls");
        assertThat(signupUrls).isEmpty();
    }

    @Test
    void indexOmitsSignupLinksForDatesThatHaveAlreadyPassed() {
        // 2026-10-10 is a Saturday, so its Mon-Sun week is 10-05..10-11 —
        // 10-15 falls in the following week and is left out by the
        // nearest-week restriction, not just by it being "in the past".
        CalendarEvent past = new CalendarEvent("1", "Fecha Oficial", null, null,
                LocalDateTime.of(2026, 10, 5, 19, 0),
                LocalDateTime.of(2026, 10, 5, 23, 0), false);
        CalendarEvent today = new CalendarEvent("2", "Fecha Oficial", null, null,
                LocalDateTime.of(2026, 10, 10, 19, 0),
                LocalDateTime.of(2026, 10, 10, 23, 0), false);
        CalendarEvent future = new CalendarEvent("3", "Fecha Oficial", null, null,
                LocalDateTime.of(2026, 10, 15, 19, 0),
                LocalDateTime.of(2026, 10, 15, 23, 0), false);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(past, today, future));
        CalendarController controller = controller(fixedClockAt(LocalDate.of(2026, 10, 10)));
        Model model = new ConcurrentModel();

        controller.index(2026, 10, model);

        @SuppressWarnings("unchecked")
        Map<LocalDate, String> signupUrls = (Map<LocalDate, String>) model.getAttribute("signupUrls");
        assertThat(signupUrls).doesNotContainKey(LocalDate.of(2026, 10, 5));
        assertThat(signupUrls).containsKey(LocalDate.of(2026, 10, 10));
        assertThat(signupUrls).doesNotContainKey(LocalDate.of(2026, 10, 15));
    }

    @Test
    void signupUrlsOnlyIncludeTheNearestRegistrableWeek() {
        // Monday 2026-11-02 through Sunday 2026-11-08 is "this week"; the
        // 11th and 20th fall in later weeks and should be left out.
        LocalDate thisWeekDate = LocalDate.of(2026, 11, 4);
        LocalDate nextWeekDate = LocalDate.of(2026, 11, 11);
        LocalDate laterDate = LocalDate.of(2026, 11, 20);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(
                officialDate("1", thisWeekDate), officialDate("2", nextWeekDate), officialDate("3", laterDate)));
        CalendarController controller = controller(fixedClockAt(LocalDate.of(2026, 11, 2)));
        Model model = new ConcurrentModel();

        controller.index(2026, 11, model);

        @SuppressWarnings("unchecked")
        Map<LocalDate, String> signupUrls = (Map<LocalDate, String>) model.getAttribute("signupUrls");
        assertThat(signupUrls.keySet()).containsExactly(thisWeekDate);
    }

    @Test
    void signupUrlsRollOverToNextWeekOnceThisWeekHasNoneLeft() {
        LocalDate pastThisWeek = LocalDate.of(2026, 11, 4);
        LocalDate nextWeekDate = LocalDate.of(2026, 11, 11);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(
                officialDate("1", pastThisWeek), officialDate("2", nextWeekDate)));
        // A Sunday, after this week's only date has already passed.
        CalendarController controller = controller(fixedClockAt(LocalDate.of(2026, 11, 8)));
        Model model = new ConcurrentModel();

        controller.index(2026, 11, model);

        @SuppressWarnings("unchecked")
        Map<LocalDate, String> signupUrls = (Map<LocalDate, String>) model.getAttribute("signupUrls");
        assertThat(signupUrls.keySet()).containsExactly(nextWeekDate);
    }

    @Test
    void signupUrlsIncludeAPinnedDateEvenOutsideTheNearestWeek() {
        // Same setup as signupUrlsOnlyIncludeTheNearestRegistrableWeek, but
        // the "later" date now carries the [Especial] marker, so it should show
        // up alongside the nearest week instead of being filtered out.
        LocalDate thisWeekDate = LocalDate.of(2026, 11, 4);
        LocalDate nextWeekDate = LocalDate.of(2026, 11, 11);
        LocalDate pinnedDate = LocalDate.of(2026, 11, 20);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(
                officialDate("1", thisWeekDate), officialDate("2", nextWeekDate), pinnedDate("3", pinnedDate)));
        CalendarController controller = controller(fixedClockAt(LocalDate.of(2026, 11, 2)));
        Model model = new ConcurrentModel();

        controller.index(2026, 11, model);

        @SuppressWarnings("unchecked")
        Map<LocalDate, String> signupUrls = (Map<LocalDate, String>) model.getAttribute("signupUrls");
        assertThat(signupUrls.keySet()).containsExactlyInAnyOrder(thisWeekDate, pinnedDate);
    }

    @Test
    void signupUrlsExcludeASingleDayEventFromAnExtraCalendar() {
        // An event from an extra calendar (e.g. "Eventos Pauper") is purely
        // informational, even if it's single-day and upcoming.
        LocalDate thisWeekDate = LocalDate.of(2026, 11, 4);
        CalendarEvent extraCalendarEvent = officialDate("1", thisWeekDate);
        extraCalendarEvent.setFromPrimaryCalendar(false);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(extraCalendarEvent));
        CalendarController controller = controller(fixedClockAt(LocalDate.of(2026, 11, 2)));
        Model model = new ConcurrentModel();

        controller.index(2026, 11, model);

        @SuppressWarnings("unchecked")
        Map<LocalDate, String> signupUrls = (Map<LocalDate, String>) model.getAttribute("signupUrls");
        assertThat(signupUrls).isEmpty();
    }

    @Test
    void indexFlagsTheMonthAsHavingEventsOnlyWhenAnInMonthDayHasOne() {
        CalendarEvent event = new CalendarEvent("1", "Fecha Oficial", null, null,
                LocalDateTime.of(2026, 10, 15, 19, 0),
                LocalDateTime.of(2026, 10, 15, 23, 0), false);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(event));
        CalendarController controller = controller();
        Model model = new ConcurrentModel();

        controller.index(2026, 10, model);

        assertThat(model.getAttribute("hasEventsThisMonth")).isEqualTo(true);
    }

    @Test
    void indexFlagsTheMonthAsHavingNoEventsWhenNoneAreFetched() {
        when(calendarService.getEvents(any(), any())).thenReturn(List.of());
        CalendarController controller = controller();
        Model model = new ConcurrentModel();

        controller.index(2026, 10, model);

        assertThat(model.getAttribute("hasEventsThisMonth")).isEqualTo(false);
    }

    @Test
    void indexExposesSignupNamesForTodayAndFutureDates() {
        when(calendarService.getEvents(any(), any())).thenReturn(List.of());
        EventSignupStore store = new EventSignupStore();
        LocalDate today = LocalDate.of(2026, 10, 10);
        LocalDate future = LocalDate.of(2026, 10, 15);
        store.signUp(new EventSignup("12345672", "Juan Perez", today, "Fecha Oficial", LocalDateTime.now()));
        store.signUp(new EventSignup("41234563", "Ana Lopez", today, "Fecha Oficial", LocalDateTime.now()));
        store.signUp(new EventSignup("23456781", "Pedro Gomez", future, "Fecha Oficial", LocalDateTime.now()));
        CalendarController controller = controllerWithStore(store, fixedClockAt(today));
        Model model = new ConcurrentModel();

        controller.index(2026, 10, model);

        @SuppressWarnings("unchecked")
        Map<LocalDate, List<CalendarController.AttendeeInfo>> signupsByDate =
                (Map<LocalDate, List<CalendarController.AttendeeInfo>>) model.getAttribute("signupsByDate");
        assertThat(signupsByDate.get(today))
                .extracting(CalendarController.AttendeeInfo::fullName)
                .containsExactly("Juan Perez", "Ana Lopez");
        assertThat(signupsByDate.get(future))
                .extracting(CalendarController.AttendeeInfo::fullName)
                .containsExactly("Pedro Gomez");
    }

    @Test
    void indexOmitsSignupNamesForDatesThatHaveAlreadyPassed() {
        when(calendarService.getEvents(any(), any())).thenReturn(List.of());
        EventSignupStore store = new EventSignupStore();
        LocalDate past = LocalDate.of(2026, 10, 5);
        store.signUp(new EventSignup("12345672", "Juan Perez", past, "Fecha Oficial", LocalDateTime.now()));
        CalendarController controller = controllerWithStore(store, fixedClockAt(LocalDate.of(2026, 10, 10)));
        Model model = new ConcurrentModel();

        controller.index(2026, 10, model);

        @SuppressWarnings("unchecked")
        Map<LocalDate, List<CalendarController.AttendeeInfo>> signupsByDate =
                (Map<LocalDate, List<CalendarController.AttendeeInfo>>) model.getAttribute("signupsByDate");
        assertThat(signupsByDate).doesNotContainKey(past);
    }

    @Test
    void indexShowsTheReservedDeckNameForAnAttendeeWhoReservedOne() {
        when(calendarService.getEvents(any(), any())).thenReturn(List.of());
        EventSignupStore store = new EventSignupStore();
        LocalDate today = LocalDate.of(2026, 10, 10);
        store.signUp(new EventSignup("12345672", "Juan Perez", today, "Fecha Oficial", LocalDateTime.now()));
        DeckReservationStore reservationStore = new DeckReservationStore();
        Deck deck = DeckCatalog.ALL.get(0);
        reservationStore.reserve(new DeckReservation("12345672", "Juan Perez", deck.id(), deck.name(), today, LocalDateTime.now()));
        CalendarController controller = controllerWithStores(store, reservationStore, fixedClockAt(today));
        Model model = new ConcurrentModel();

        controller.index(2026, 10, model);

        @SuppressWarnings("unchecked")
        Map<LocalDate, List<CalendarController.AttendeeInfo>> signupsByDate =
                (Map<LocalDate, List<CalendarController.AttendeeInfo>>) model.getAttribute("signupsByDate");
        assertThat(signupsByDate.get(today))
                .containsExactly(new CalendarController.AttendeeInfo("Juan Perez", deck.name(), deck.colors()));
    }

    @Test
    void indexShowsOwnDeckForAnAttendeeWhoDidNotReserveOne() {
        when(calendarService.getEvents(any(), any())).thenReturn(List.of());
        EventSignupStore store = new EventSignupStore();
        LocalDate today = LocalDate.of(2026, 10, 10);
        store.signUp(new EventSignup("12345672", "Juan Perez", today, "Fecha Oficial", LocalDateTime.now()));
        CalendarController controller = controllerWithStore(store, fixedClockAt(today));
        Model model = new ConcurrentModel();

        controller.index(2026, 10, model);

        @SuppressWarnings("unchecked")
        Map<LocalDate, List<CalendarController.AttendeeInfo>> signupsByDate =
                (Map<LocalDate, List<CalendarController.AttendeeInfo>>) model.getAttribute("signupsByDate");
        assertThat(signupsByDate.get(today))
                .containsExactly(new CalendarController.AttendeeInfo("Juan Perez", "Propio Deck", List.of()));
    }

    @Test
    void indexIsNotFoundWhenTheSectionIsDisabled() {
        SectionProperties properties = new SectionProperties();
        properties.setEnabled(Map.of("calendario", false));
        CalendarController controller = new CalendarController(calendarService, new SectionAccess(properties),
                Clock.systemDefaultZone(), new EventSignupStore(), new DeckReservationStore(), stubDeckService(),
                new RegistrableDatesService(calendarService, Clock.systemDefaultZone()));
        Model model = new ConcurrentModel();

        assertThatThrownBy(() -> controller.index(null, null, model))
                .isInstanceOf(ResponseStatusException.class);
    }


    // 22:00 on Oct 31 in Montevideo is already Nov 1 in UTC (Render's
    // server time zone): the calendar must still open on October and mark
    // Oct 31 as today.
    @Test
    void indexUsesMontevideosDateNotTheServersWhenItIsAlreadyTomorrowInUtc() {
        when(calendarService.getEvents(any(), any())).thenReturn(List.of());
        ZoneId montevideo = ZoneId.of("America/Montevideo");
        Clock clock = Clock.fixed(LocalDateTime.of(2026, 10, 31, 22, 0).atZone(montevideo).toInstant(), montevideo);
        Model model = new ConcurrentModel();

        controller(clock).index(null, null, model);

        CalendarMonthView month = (CalendarMonthView) model.getAttribute("month");
        assertThat(month.getLabel()).isEqualTo("Octubre 2026");
        assertThat(month.getWeeks().stream().flatMap(List::stream).filter(CalendarDay::isToday))
                .extracting(CalendarDay::getDate)
                .containsExactly(LocalDate.of(2026, 10, 31));
    }

    private CalendarController controller() {
        return controller(Clock.systemDefaultZone());
    }

    private CalendarController controller(Clock clock) {
        return controllerWithStore(new EventSignupStore(), clock);
    }

    private CalendarController controllerWithStore(EventSignupStore store, Clock clock) {
        return controllerWithStores(store, new DeckReservationStore(), clock);
    }

    private CalendarController controllerWithStores(EventSignupStore signupStore, DeckReservationStore reservationStore, Clock clock) {
        return new CalendarController(calendarService, new SectionAccess(new SectionProperties()), clock,
                signupStore, reservationStore, stubDeckService(), new RegistrableDatesService(calendarService, clock));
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

    private CalendarEvent pinnedDate(String id, LocalDate date) {
        return new CalendarEvent(id, "Torneo Especial [Especial]", null, null,
                date.atTime(19, 0), date.atTime(23, 0), false);
    }
}
