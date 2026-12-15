package com.liga.clasificacion;

import com.liga.clasificacion.LeagueStandings.Season;
import com.liga.shared.SectionAccess;
import com.liga.shared.SectionProperties;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LeagueStandingsControllerTest {

    private static final String LPI_SITE = "https://www.legapauperitalia.it";

    private static final LeagueStandingsService.SeasonOption SEASON_259 =
            new LeagueStandingsService.SeasonOption(259, "Temporada Primavera 26", LocalDate.of(2026, 10, 19));
    private static final LeagueStandingsService.SeasonOption SEASON_200 =
            new LeagueStandingsService.SeasonOption(200, "Temporada Invierno 26", LocalDate.of(2026, 7, 1));

    private final LeagueStandingsService service = mock(LeagueStandingsService.class);

    private LeagueStandingsController controller(SectionProperties properties) {
        return new LeagueStandingsController(new SectionAccess(properties), service, LPI_SITE);
    }

    @Test
    void showsTheStandingsWhenTheyLoad() {
        LeagueStandings standings = new LeagueStandings(
                new Season(259, "Temporada Primavera 26", LocalDate.of(2026, 10, 19), LocalDate.of(2026, 11, 30),
                        18, 18, 5, 10.44, true),
                List.of(), List.of());
        when(service.seasons()).thenReturn(List.of(SEASON_259));
        when(service.standings(null)).thenReturn(Optional.of(standings));
        Model model = new ConcurrentModel();

        String view = controller(new SectionProperties()).standings(null, model);

        assertThat(view).isEqualTo("clasificacion");
        assertThat(model.getAttribute("standings")).isSameAs(standings);
        assertThat(model.getAttribute("lpiUrl")).isEqualTo("https://www.legapauperitalia.it/seasons/259");
        assertThat(model.getAttribute("seasons")).isEqualTo(List.of(SEASON_259));
    }

    @Test
    void showsTheRequestedSeason() {
        when(service.seasons()).thenReturn(List.of(SEASON_259, SEASON_200));
        when(service.standings(200L)).thenReturn(Optional.empty());

        controller(new SectionProperties()).standings(200L, new ConcurrentModel());

        org.mockito.Mockito.verify(service).standings(200L);
    }

    @Test
    void anUnknownSeasonIsNotFound() {
        when(service.seasons()).thenReturn(List.of(SEASON_259));

        assertThatThrownBy(() -> controller(new SectionProperties()).standings(999L, new ConcurrentModel()))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void stillRendersWithoutStandingsWhenTheApiFails() {
        when(service.seasons()).thenReturn(List.of());
        when(service.standings(null)).thenReturn(Optional.empty());
        Model model = new ConcurrentModel();

        String view = controller(new SectionProperties()).standings(null, model);

        assertThat(view).isEqualTo("clasificacion");
        assertThat(model.containsAttribute("standings")).isFalse();
        assertThat(model.getAttribute("lpiUrl")).isEqualTo(LPI_SITE);
    }

    @Test
    void isNotFoundWhenTheClasificacionSectionIsDisabled() {
        SectionProperties properties = new SectionProperties();
        properties.setEnabled(Map.of("clasificacion", false));

        assertThatThrownBy(() -> controller(properties).standings(null, new ConcurrentModel()))
                .isInstanceOf(ResponseStatusException.class);
    }
}
