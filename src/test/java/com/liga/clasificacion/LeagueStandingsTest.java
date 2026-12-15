package com.liga.clasificacion;

import com.liga.clasificacion.LeagueStandings.Band;
import com.liga.clasificacion.LeagueStandings.MetagameDeck;
import com.liga.clasificacion.LeagueStandings.PieSlice;
import com.liga.clasificacion.LeagueStandings.Season;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class LeagueStandingsTest {

    private static LeagueStandings withMetagame(List<MetagameDeck> decks) {
        return new LeagueStandings(
                new Season(259, "T", LocalDate.of(2026, 10, 19), LocalDate.of(2026, 11, 30), 18, 18, 5, 10, true),
                List.of(), decks);
    }

    private static MetagameDeck deck(String name, int count) {
        return new MetagameDeck(name, count, 0, 0);
    }

    @Test
    void pieHasASliceForEveryArchetype() {
        LeagueStandings standings = withMetagame(List.of(
                deck("A", 10), deck("B", 6), deck("C", 2), deck("D", 1), deck("E", 1)));

        List<PieSlice> pie = standings.metagamePie();

        assertThat(standings.totalDeckUsage()).isEqualTo(20);
        assertThat(pie).extracting(slice -> slice.deck().name()).containsExactly("A", "B", "C", "D", "E");
        assertThat(pie).extracting(PieSlice::index).containsExactly(0, 1, 2, 3, 4);
        assertThat(pie.get(0).percent()).isCloseTo(50, within(0.001));
        assertThat(pie.stream().mapToDouble(PieSlice::percent).sum()).isCloseTo(100, within(0.001));
    }

    @Test
    void sliceIsPaintedWithTheArchetypesColorsAsBandsFromTheOutsideIn() {
        MetagameDeck grixis = new MetagameDeck("Grixis Affinity", 1, 0, 0, List.of("U", "B", "R"));

        List<Band> bands = withMetagame(List.of(grixis)).metagamePie().get(0).bands();

        assertThat(bands).extracting(Band::color).containsExactly(
                LeagueStandings.MANA_COLORS.get("U"), LeagueStandings.MANA_COLORS.get("B"),
                LeagueStandings.MANA_COLORS.get("R"));
        // Radii 96 -> 84 -> 72 -> 60: three equal bands filling the ring.
        assertThat(bands.get(0).path()).isEqualTo(LeagueStandings.donutSegment(0, 360, 96, 84));
        assertThat(bands.get(2).path()).isEqualTo(LeagueStandings.donutSegment(0, 360, 72, 60));
    }

    @Test
    void archetypeWithUnknownColorsIsGray() {
        List<Band> bands = withMetagame(List.of(deck("Rogue", 1))).metagamePie().get(0).bands();

        assertThat(bands).extracting(Band::color).containsExactly(LeagueStandings.NO_COLOR);
        assertThat(bands.get(0).path()).isEqualTo(LeagueStandings.donutSegment(0, 360));
    }

    // The last slice always closes the ring at 12 o'clock, whatever the
    // rounding of the ones before it.
    @Test
    void lastSliceEndsAtTwelveOClock() {
        List<PieSlice> pie = withMetagame(List.of(deck("A", 1), deck("B", 1), deck("C", 1))).metagamePie();

        assertThat(pie.get(2).bands().get(0).path()).isEqualTo(LeagueStandings.donutSegment(240, 360));
    }

    @Test
    void topListsTheFirstNOfTheRanking() {
        List<LeagueStandings.Player> ranking = java.util.stream.IntStream.rangeClosed(1, 10)
                .mapToObj(i -> new LeagueStandings.Player(i, "P" + i, 100 - i, 1, 0, 0, List.of()))
                .toList();
        LeagueStandings standings = new LeagueStandings(withMetagame(List.of()).season(), ranking, List.of());

        assertThat(standings.top(8)).extracting(LeagueStandings.Player::position).containsExactly(1, 2, 3, 4, 5, 6, 7, 8);

        LeagueStandings small = new LeagueStandings(standings.season(), ranking.subList(0, 2), List.of());
        assertThat(small.top(8)).extracting(LeagueStandings.Player::position).containsExactly(1, 2);
    }

    @Test
    void pieIsEmptyWithoutData() {
        assertThat(withMetagame(List.of()).metagamePie()).isEmpty();
    }

    @Test
    void halfRingSegmentGoesFromTwelveToSixOClock() {
        // Starts at the top of the outer ring (100, 4), ends at its bottom
        // (100, 196), back along the inner ring (radius 60).
        assertThat(LeagueStandings.donutSegment(0, 180))
                .isEqualTo("M100.00 4.00 A96 96 0 0 1 100.00 196.00 L100.00 160.00 A60 60 0 0 0 100.00 40.00 Z");
    }

    @Test
    void segmentsLargerThanHalfTheRingUseTheLargeArc() {
        assertThat(LeagueStandings.donutSegment(0, 270)).contains(" 0 1 1 ").contains(" 0 1 0 ");
    }
}
