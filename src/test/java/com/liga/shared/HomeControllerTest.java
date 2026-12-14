package com.liga.shared;

import com.liga.calendario.CalendarEvent;
import com.liga.calendario.DateOption;
import com.liga.calendario.GoogleCalendarService;
import com.liga.calendario.RegistrableDatesService;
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

    private HomeController controller(SectionProperties properties) {
        Clock clock = Clock.fixed(LocalDate.of(2026, 10, 1).atStartOfDay(ZONE).toInstant(), ZONE);
        return new HomeController(new SectionAccess(properties), new RegistrableDatesService(calendarService, clock));
    }

    @Test
    void homeListsAllSectionsWhenNoneAreDisabled() {
        when(calendarService.getEvents(any(), any())).thenReturn(List.of());
        Model model = new ConcurrentModel();

        String view = controller(new SectionProperties()).home(model);

        assertThat(view).isEqualTo("home");
        assertThat(model.getAttribute("sections")).isEqualTo(Section.ALL);
    }

    @Test
    void homeOmitsDisabledSections() {
        when(calendarService.getEvents(any(), any())).thenReturn(List.of());
        SectionProperties properties = new SectionProperties();
        properties.setEnabled(Map.of("merchandising", false));
        Model model = new ConcurrentModel();

        controller(properties).home(model);

        @SuppressWarnings("unchecked")
        List<Section> sections = (List<Section>) model.getAttribute("sections");
        assertThat(sections).extracting(Section::url).doesNotContain("/merchandising");
    }

    @Test
    void homeShowsTheNearestRegistrableDateWithItsTime() {
        CalendarEvent later = new CalendarEvent("2", "Fecha Oficial", null, "El Local",
                LocalDateTime.of(2026, 10, 9, 19, 30), LocalDateTime.of(2026, 10, 9, 23, 0), false);
        CalendarEvent nearest = new CalendarEvent("1", "Fecha Oficial", null, "El Local",
                LocalDateTime.of(2026, 10, 8, 19, 30), LocalDateTime.of(2026, 10, 8, 23, 0), false);
        when(calendarService.getEvents(any(), any())).thenReturn(List.of(later, nearest));
        Model model = new ConcurrentModel();

        controller(new SectionProperties()).home(model);

        assertThat(model.getAttribute("calendarEnabled")).isEqualTo(true);
        assertThat(((DateOption) model.getAttribute("nextDate")).value()).isEqualTo(LocalDate.of(2026, 10, 8));
        assertThat(model.getAttribute("nextEvent")).isSameAs(nearest);
        assertThat(model.getAttribute("nextTime")).isEqualTo("19:30");
    }

    @Test
    void homeHasNoNextDateWhenNothingIsOpenForSignUp() {
        when(calendarService.getEvents(any(), any())).thenReturn(List.of());
        Model model = new ConcurrentModel();

        controller(new SectionProperties()).home(model);

        assertThat(model.getAttribute("calendarEnabled")).isEqualTo(true);
        assertThat(model.containsAttribute("nextDate")).isFalse();
    }

    @Test
    void homeSkipsTheCalendarEntirelyWhenItsSectionIsDisabled() {
        SectionProperties properties = new SectionProperties();
        properties.setEnabled(Map.of("calendario", false));
        Model model = new ConcurrentModel();

        controller(properties).home(model);

        assertThat(model.getAttribute("calendarEnabled")).isEqualTo(false);
        assertThat(model.containsAttribute("nextDate")).isFalse();
        verifyNoInteractions(calendarService);
    }
}
