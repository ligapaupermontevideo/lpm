package com.liga.clasificacion;

import com.liga.clasificacion.LeagueStandings.MetagameDeck;
import com.liga.clasificacion.LeagueStandings.Player;
import com.liga.clasificacion.LeagueStandings.StagePoints;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LeagueStandingsServiceTest {

    private static final ZoneId MONTEVIDEO = ZoneId.of("America/Montevideo");

    private static final String SEASONS = """
            {"payLoad":[
              {"id":200,"name":"Temporada Invierno 26","startDate":"2026-07-01T03:00:00Z","endDate":"2026-08-31T03:00:00Z",
               "scheduledStages":10,"bestStages":4,"stagesPlayed":10,"averagePlayersPerStage":9.0},
              {"id":259,"name":"Temporada Primavera 26 ","startDate":"2026-10-19T03:00:00Z","endDate":"2026-11-30T03:00:00Z",
               "scheduledStages":18,"bestStages":5,"stagesPlayed":18},
              {"id":367,"name":"Temporada Verano 27","startDate":"2027-01-11T03:00:00Z","endDate":"2027-03-19T03:00:00Z",
               "scheduledStages":60,"bestStages":5,"stagesPlayed":0}
            ],"returnMsg":"","errorMsg":""}""";

    // The seasons list above leaves out averagePlayersPerStage; only the
    // season's own endpoint has it.
    private static final String SEASON = """
            {"payLoad":{"id":259,"name":"Temporada Primavera 26 ","startDate":"2026-10-19T03:00:00Z","endDate":"2026-11-30T03:00:00Z",
               "scheduledStages":18,"bestStages":5,"stagesPlayed":18,"averagePlayersPerStage":10.44},
             "returnMsg":"","errorMsg":""}""";

    private static final String RANKING = """
            {"payLoad":[
              {"playerId":1,"name":"Joaquin Fuentes ","totalPoints":54,"stagesPlayed":11,"stagesWon":4,"stagesPerfect":4,
               "stagesPoints":[6,6,6,7,9,9,9,9,12,12,12]},
              {"playerId":2,"name":"Facundo Tessore ","totalPoints":43,"stagesPlayed":5,"stagesWon":1,"stagesPerfect":1,
               "stagesPoints":[6,12,10,9,6]}
            ],"returnMsg":"","errorMsg":""}""";

    private static final String METAGAME = """
            {"payLoad":[
              {"deckName":"Dimir Control","usageCount":9,"totalPoints":70,"pointsRate":1.94,"usageRate":4.79},
              {"deckName":"Mono Red Rally","usageCount":17,"totalPoints":103,"pointsRate":1.51,"usageRate":9.04},
              {"deckName":"Rogue","usageCount":9,"totalPoints":56,"pointsRate":1.56,"usageRate":4.79},
              {"deckName":"","usageCount":3,"totalPoints":15,"pointsRate":1.25,"usageRate":1.6}
            ],"returnMsg":"","errorMsg":""}""";

    private final LpiApiClient api = mock(LpiApiClient.class);

    private void apiAnswers() throws IOException {
        when(api.get("/leagues/179/seasons")).thenReturn(SEASONS);
        when(api.get("/seasons/259")).thenReturn(SEASON);
        when(api.get("/seasons/259/ranking")).thenReturn(RANKING);
        when(api.get("/seasons/259/metagameStats")).thenReturn(METAGAME);
        when(api.get("/decknames")).thenReturn("""
                {"payLoad":[
                  {"id":"1","name":"Mono Red Rally","colorIdentity":"R"},
                  {"id":"2","name":"Dimir Control","colorIdentity":"B,U"}
                ],"returnMsg":"","errorMsg":""}""");
    }

    private LeagueStandingsService serviceAt(Instant now) {
        return new LeagueStandingsService(api, Clock.fixed(now, MONTEVIDEO), 179);
    }

    private static Instant montevideoNoon(LocalDate date) {
        return date.atTime(12, 0).atZone(MONTEVIDEO).toInstant();
    }

    @Test
    void usesTheLeaguesMostRecentSeasonWithDatesInMontevideoTime() throws IOException {
        apiAnswers();

        LeagueStandings standings = serviceAt(montevideoNoon(LocalDate.of(2026, 12, 15))).current().orElseThrow();

        assertThat(standings.season().id()).isEqualTo(259);
        assertThat(standings.season().name()).isEqualTo("Temporada Primavera 26");
        assertThat(standings.season().startDate()).isEqualTo(LocalDate.of(2026, 10, 19));
        assertThat(standings.season().endDate()).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(standings.season().bestStages()).isEqualTo(5);
        assertThat(standings.season().averagePlayersPerStage()).isEqualTo(10.44);
        assertThat(standings.season().finished()).isTrue();
    }

    @Test
    void listsOnlyStartedSeasonsNewestFirst() throws IOException {
        apiAnswers();

        assertThat(serviceAt(montevideoNoon(LocalDate.of(2026, 12, 15))).seasons())
                .extracting(LeagueStandingsService.SeasonOption::id, LeagueStandingsService.SeasonOption::name)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(259L, "Temporada Primavera 26"),
                        org.assertj.core.groups.Tuple.tuple(200L, "Temporada Invierno 26"));
    }

    // Once the next season begins it becomes the default, even before it
    // has any result (the API answers its ranking with a null payLoad).
    @Test
    void aSeasonThatStartedWithoutResultsShowsAnEmptyRanking() throws IOException {
        apiAnswers();
        String empty = "{\"payLoad\":null,\"returnMsg\":\"\",\"errorMsg\":\"\"}";
        when(api.get("/seasons/367")).thenReturn("""
                {"payLoad":{"id":367,"name":"Temporada Verano 27","startDate":"2027-01-11T03:00:00Z",
                 "endDate":"2027-03-19T03:00:00Z","scheduledStages":60,"bestStages":5,"stagesPlayed":0},
                 "returnMsg":"","errorMsg":""}""");
        when(api.get("/seasons/367/ranking")).thenReturn(empty);
        when(api.get("/seasons/367/metagameStats")).thenReturn(empty);

        LeagueStandings standings = serviceAt(montevideoNoon(LocalDate.of(2027, 1, 11))).current().orElseThrow();

        assertThat(standings.season().id()).isEqualTo(367);
        assertThat(standings.ranking()).isEmpty();
        assertThat(standings.metagame()).isEmpty();
    }

    @Test
    void loadsAnOlderSeasonOnRequest() throws IOException {
        apiAnswers();
        when(api.get("/seasons/200")).thenReturn("""
                {"payLoad":{"id":200,"name":"Temporada Invierno 26","startDate":"2026-07-01T03:00:00Z",
                 "endDate":"2026-08-31T03:00:00Z","scheduledStages":10,"bestStages":4,"stagesPlayed":10,
                 "averagePlayersPerStage":9.0},"returnMsg":"","errorMsg":""}""");
        when(api.get("/seasons/200/ranking")).thenReturn(RANKING);
        when(api.get("/seasons/200/metagameStats")).thenReturn(METAGAME);

        LeagueStandings standings = serviceAt(montevideoNoon(LocalDate.of(2026, 12, 15))).standings(200L).orElseThrow();

        assertThat(standings.season().name()).isEqualTo("Temporada Invierno 26");
        assertThat(standings.ranking().get(1).stagePoints()).filteredOn(StagePoints::counted).hasSize(4);
    }

    @Test
    void doesNotLoadSeasonsOfOtherLeaguesOrNotStartedYet() throws IOException {
        apiAnswers();
        LeagueStandingsService service = serviceAt(montevideoNoon(LocalDate.of(2026, 12, 15)));

        assertThat(service.standings(999L)).isEmpty();
        assertThat(service.standings(367L)).isEmpty();
        verify(api, times(0)).get("/seasons/999");
        verify(api, times(0)).get("/seasons/367");
    }

    @Test
    void seasonIsNotFinishedOnItsLastDay() throws IOException {
        apiAnswers();

        LeagueStandings standings = serviceAt(montevideoNoon(LocalDate.of(2026, 11, 30))).current().orElseThrow();

        assertThat(standings.season().finished()).isFalse();
    }

    @Test
    void rankingKeepsTheApiOrderTrimsNamesAndMarksTheBestStagesAsCounted() throws IOException {
        apiAnswers();

        List<Player> ranking = serviceAt(montevideoNoon(LocalDate.of(2026, 12, 15))).current().orElseThrow().ranking();

        assertThat(ranking).extracting(Player::position, Player::name, Player::totalPoints)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1, "Joaquin Fuentes", 54),
                        org.assertj.core.groups.Tuple.tuple(2, "Facundo Tessore", 43));
        // Unsorted in the API; shown best first, and only the best 5 count.
        assertThat(ranking.get(1).stagePoints()).containsExactly(
                new StagePoints(12, true), new StagePoints(10, true), new StagePoints(9, true),
                new StagePoints(6, true), new StagePoints(6, true));
        List<StagePoints> first = ranking.get(0).stagePoints();
        assertThat(first).hasSize(11);
        assertThat(first.stream().filter(StagePoints::counted).mapToInt(StagePoints::points).sum()).isEqualTo(54);
        assertThat(first.get(5).counted()).isFalse();
    }

    @Test
    void metagameIsSortedByUsageThenPointsPerRound() throws IOException {
        apiAnswers();

        LeagueStandings standings = serviceAt(montevideoNoon(LocalDate.of(2026, 12, 15))).current().orElseThrow();

        assertThat(standings.metagame()).extracting(MetagameDeck::name)
                .containsExactly("Mono Red Rally", "Dimir Control", "Rogue", "Sin arquetipo registrado");
        // Colors from /decknames, in WUBRG order; unknown archetypes get none.
        assertThat(standings.metagame()).extracting(MetagameDeck::colors).containsExactly(
                List.of("R"), List.of("U", "B"), List.of(), List.of());
        assertThat(standings.topDecks(2)).hasSize(2);
        assertThat(standings.maxUsageRate()).isEqualTo(9.04);
        assertThat(standings.top(8)).hasSize(2);
    }

    @Test
    void standingsStillLoadWhenTheArchetypeColorsDoNot() throws IOException {
        apiAnswers();
        when(api.get("/decknames")).thenThrow(new IOException("down"));

        LeagueStandings standings = serviceAt(montevideoNoon(LocalDate.of(2026, 12, 15))).current().orElseThrow();

        assertThat(standings.metagame()).allSatisfy(deck -> assertThat(deck.colors()).isEmpty());
    }

    @Test
    void wubrgPutsColorsInMagicsOrder() {
        assertThat(LeagueStandingsService.wubrg("G,U")).containsExactly("U", "G");
        assertThat(LeagueStandingsService.wubrg("W,U,B,R,G")).containsExactly("W", "U", "B", "R", "G");
        assertThat(LeagueStandingsService.wubrg("")).isEmpty();
    }

    @Test
    void currentIfLoadedNeverWaitsAndRefreshesInTheBackground() throws IOException {
        apiAnswers();
        Instant start = montevideoNoon(LocalDate.of(2026, 12, 15));
        MutableClock clock = new MutableClock(start);
        LeagueStandingsService service = new LeagueStandingsService(api, clock, 179);
        List<Runnable> background = new java.util.ArrayList<>();
        service.refreshExecutor = background::add;

        // Nothing cached yet: returns at once, and queues a load.
        assertThat(service.currentIfLoaded()).isEmpty();
        assertThat(background).hasSize(1);
        verify(api, times(0)).get("/seasons/259/ranking");

        background.remove(0).run();
        assertThat(service.currentIfLoaded()).hasValueSatisfying(s -> assertThat(s.season().id()).isEqualTo(259));
        assertThat(background).isEmpty();

        // Stale: still answers with the cached result, and refreshes it.
        clock.now = start.plusSeconds(11 * 60);
        assertThat(service.currentIfLoaded()).isPresent();
        assertThat(background).hasSize(1);
    }

    @Test
    void cachesTheResultForTenMinutes() throws IOException {
        apiAnswers();
        Instant start = montevideoNoon(LocalDate.of(2026, 12, 15));
        MutableClock clock = new MutableClock(start);
        LeagueStandingsService service = new LeagueStandingsService(api, clock, 179);

        service.current();
        clock.now = start.plusSeconds(9 * 60);
        service.current();
        verify(api, times(1)).get("/seasons/259/ranking");

        clock.now = start.plusSeconds(11 * 60);
        service.current();
        verify(api, times(2)).get("/seasons/259/ranking");
    }

    @Test
    void keepsServingTheLastGoodResultWhenTheApiFails() throws IOException {
        apiAnswers();
        Instant start = montevideoNoon(LocalDate.of(2026, 12, 15));
        MutableClock clock = new MutableClock(start);
        LeagueStandingsService service = new LeagueStandingsService(api, clock, 179);
        service.current();

        when(api.get(anyString())).thenThrow(new IOException("down"));
        clock.now = start.plusSeconds(3600);

        assertThat(service.current()).hasValueSatisfying(s -> assertThat(s.season().id()).isEqualTo(259));
    }

    @Test
    void isEmptyWhenTheApiFailsAndThereIsNoPreviousResult() throws IOException {
        when(api.get(anyString())).thenThrow(new IOException("down"));

        assertThat(serviceAt(montevideoNoon(LocalDate.of(2026, 12, 15))).current()).isEmpty();
    }

    @Test
    void isEmptyWhenTheApiReportsAnError() throws IOException {
        when(api.get(anyString())).thenReturn("{\"payLoad\":null,\"returnMsg\":\"\",\"errorMsg\":\"not found\"}");

        assertThat(serviceAt(montevideoNoon(LocalDate.of(2026, 12, 15))).current()).isEmpty();
    }

    private static final class MutableClock extends Clock {
        Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
