package com.liga.shared;

import com.liga.clasificacion.LeagueStandings;
import com.liga.clasificacion.LeagueStandingsService;
import com.liga.calendario.CalendarEvent;
import com.liga.calendario.DateOption;
import com.liga.calendario.EventSignup;
import com.liga.calendario.EventSignupStore;
import com.liga.calendario.GoogleCalendarService;
import com.liga.calendario.RegistrableDatesService;
import com.liga.mazos.Deck;
import com.liga.mazos.MoxfieldDeckService;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class HomeControllerTest {

    private static final ZoneId ZONE = ZoneId.of("America/Montevideo");

    private final GoogleCalendarService calendarService = mock(GoogleCalendarService.class);
    private final MoxfieldDeckService deckService = mock(MoxfieldDeckService.class);
    private final EventSignupStore signupStore = new EventSignupStore();
    private final LeagueStandingsService standingsService = mock(LeagueStandingsService.class);

    private HomeController controller(SectionProperties properties) {
        Clock clock = Clock.fixed(LocalDate.of(2026, 10, 1).atStartOfDay(ZONE).toInstant(), ZONE);
        return new HomeController(new SectionAccess(properties),
                new RegistrableDatesService(calendarService, clock), signupStore, deckService, standingsService);
    }

    private static CalendarEvent event(String id, String title, LocalDate date) {
        return new CalendarEvent(id, title, null, "El Local",
                date.atTime(19, 30), date.atTime(23, 0), false);
    }

    private static Deck deck(String name, String mainCardId) {
        return new Deck(name, name, "pauper", "https://moxfield.com/decks/" + name, List.of("U"), mainCardId, false);
    }

    @Test
    void homeShowsTheNearestRegistrableDateWithItsTimeAndSignups() {
        LocalDate nearestDate = LocalDate.of(2026, 10, 8);
        CalendarEvent nearest = event("1", "Fecha Oficial", nearestDate);
        CalendarEvent later = event("2", "Fecha Oficial", LocalDate.of(2026, 10, 9));
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(later, nearest));
        signupStore.signUp(new EventSignup("12345672", "Juan Perez", nearestDate, "Fecha Oficial", LocalDateTime.now()));
        Model model = new ConcurrentModel();

        String view = controller(new SectionProperties()).home(model);

        assertThat(view).isEqualTo("home");
        assertThat(((DateOption) model.getAttribute("nextDate")).value()).isEqualTo(nearestDate);
        assertThat(model.getAttribute("nextEvent")).isSameAs(nearest);
        assertThat(model.getAttribute("nextTime")).isEqualTo("19:30");
        assertThat(model.getAttribute("nextSignups")).isEqualTo(1L);
    }

    @Test
    void upcomingDatesListTheDatesAfterTheHeroOneWithTheirStatus() {
        // Oct 5-11 is the registrable week; Oct 13 is the following week, so not open yet.
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(
                event("1", "Fecha Oficial", LocalDate.of(2026, 10, 8)),
                event("2", "Fecha Oficial [nodecks]", LocalDate.of(2026, 10, 9)),
                event("3", "Fecha Oficial", LocalDate.of(2026, 10, 13)),
                event("4", "Fecha Oficial", LocalDate.of(2026, 10, 15)),
                event("5", "Fecha Oficial", LocalDate.of(2026, 10, 20))));
        Model model = new ConcurrentModel();

        controller(new SectionProperties()).home(model);

        @SuppressWarnings("unchecked")
        List<HomeController.UpcomingDateView> upcoming =
                (List<HomeController.UpcomingDateView>) model.getAttribute("upcomingDates");
        assertThat(upcoming).hasSize(3);
        assertThat(upcoming).extracting(HomeController.UpcomingDateView::label)
                .containsExactly("Viernes 9 de octubre", "Martes 13 de octubre", "Jueves 15 de octubre");
        assertThat(upcoming).extracting(HomeController.UpcomingDateView::registrable)
                .containsExactly(true, false, false);
        assertThat(upcoming).extracting(HomeController.UpcomingDateView::noDecks)
                .containsExactly(true, false, false);
        assertThat(upcoming.get(0).title()).isEqualTo("Fecha Oficial");
    }

    @Test
    void homeHasNoNextDateWhenNothingIsOpenForSignUp() {
        when(calendarService.getEvents(any(), any())).thenReturn(List.of());
        Model model = new ConcurrentModel();

        controller(new SectionProperties()).home(model);

        assertThat(model.getAttribute("calendarEnabled")).isEqualTo(true);
        assertThat(model.containsAttribute("nextDate")).isFalse();
        assertThat((List<?>) model.getAttribute("upcomingDates")).isEmpty();
    }

    @Test
    void homeSkipsTheCalendarEntirelyWhenItsSectionIsDisabled() {
        SectionProperties properties = new SectionProperties();
        properties.setEnabled(Map.of("calendario", false));
        Model model = new ConcurrentModel();

        controller(properties).home(model);

        assertThat(model.getAttribute("calendarEnabled")).isEqualTo(false);
        assertThat(model.containsAttribute("nextDate")).isFalse();
        assertThat(model.containsAttribute("upcomingDates")).isFalse();
        verifyNoInteractions(calendarService);
    }

    @Test
    void deckPreviewShowsTheCountAndPrefersDecksWithCardArt() {
        when(calendarService.getEvents(any(), any())).thenReturn(List.of());
        when(deckService.getDecks()).thenReturn(List.of(
                deck("A", null), deck("B", "b1"), deck("C", "c1"), deck("D", null), deck("E", "e1"), deck("F", null)));
        Model model = new ConcurrentModel();

        controller(new SectionProperties()).home(model);

        assertThat(model.getAttribute("deckCount")).isEqualTo(6);
        @SuppressWarnings("unchecked")
        List<Deck> preview = (List<Deck>) model.getAttribute("previewDecks");
        assertThat(preview).extracting(Deck::name).containsExactly("B", "C", "E", "A");
    }

    @Test
    void homeSkipsTheDecksWhenTheirSectionIsDisabled() {
        when(calendarService.getEvents(any(), any())).thenReturn(List.of());
        SectionProperties properties = new SectionProperties();
        properties.setEnabled(Map.of("mazos", false));
        Model model = new ConcurrentModel();

        controller(properties).home(model);

        assertThat(model.getAttribute("decksEnabled")).isEqualTo(false);
        assertThat(model.containsAttribute("previewDecks")).isFalse();
        verifyNoInteractions(deckService);
    }

    private static LeagueStandings standings(List<LeagueStandings.Player> ranking) {
        return new LeagueStandings(
                new LeagueStandings.Season(259, "Temporada Primavera 26", LocalDate.of(2026, 10, 19),
                        LocalDate.of(2026, 11, 30), 18, 18, 5, 10.4, true),
                ranking, List.of());
    }

    @Test
    void homeShowsTheSeasonsTopThreeWhenAlreadyLoaded() {
        LeagueStandings standings = standings(List.of(
                new LeagueStandings.Player(1, "Joaquin Fuentes", 54, 11, 4, 4, List.of())));
        when(standingsService.currentIfLoaded()).thenReturn(java.util.Optional.of(standings));
        Model model = new ConcurrentModel();

        controller(new SectionProperties()).home(model);

        assertThat(model.getAttribute("standings")).isSameAs(standings);
    }

    @Test
    void homeHasNoTopThreeWithoutResultsOrWhileStillLoading() {
        when(standingsService.currentIfLoaded())
                .thenReturn(java.util.Optional.of(standings(List.of())))
                .thenReturn(java.util.Optional.empty());

        Model noResults = new ConcurrentModel();
        controller(new SectionProperties()).home(noResults);
        Model loading = new ConcurrentModel();
        controller(new SectionProperties()).home(loading);

        assertThat(noResults.containsAttribute("standings")).isFalse();
        assertThat(loading.containsAttribute("standings")).isFalse();
    }

    @Test
    void homeHasNoTopThreeWhenTheClasificacionSectionIsOff() {
        SectionProperties properties = new SectionProperties();
        properties.setEnabled(java.util.Map.of("clasificacion", false));
        Model model = new ConcurrentModel();

        controller(properties).home(model);

        assertThat(model.containsAttribute("standings")).isFalse();
        org.mockito.Mockito.verifyNoInteractions(standingsService);
    }
}
