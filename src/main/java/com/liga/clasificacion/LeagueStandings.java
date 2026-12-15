package com.liga.clasificacion;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The league's current season as shown on /clasificacion, built from
 * the LPI MetaHub API (see {@link LeagueStandingsService}).
 */
public record LeagueStandings(Season season, List<Player> ranking, List<MetagameDeck> metagame) {

    /** The first {@code n} of the ranking (the home page's Top 8). */
    public List<Player> top(int n) {
        return ranking.subList(0, Math.min(n, ranking.size()));
    }

    /** The most played decks, with the share of the most played one as the 100% bar. */
    public List<MetagameDeck> topDecks(int limit) {
        return metagame.subList(0, Math.min(limit, metagame.size()));
    }

    public double maxUsageRate() {
        return metagame.stream().mapToDouble(MetagameDeck::usageRate).max().orElse(0);
    }

    /** How many times decks were registered over the season (the pie's whole). */
    public int totalDeckUsage() {
        return metagame.stream().mapToInt(MetagameDeck::usageCount).sum();
    }

    /**
     * Slice colors for Magic's five colors (W, U, B, R, G), plus gray for an
     * archetype with no known colors. Stronger than the pale mana pips so
     * they read on a chart, but the same hues.
     */
    static final Map<String, String> MANA_COLORS = Map.of(
            "W", "#e6d58a",
            "U", "#3f86cf",
            "B", "#4b4347",
            "R", "#d9502f",
            "G", "#3c9a5b");
    static final String NO_COLOR = "#b9bcc4";

    /**
     * The pie chart of archetypes: one slice per archetype, most played
     * first, painted with the archetype's own Magic colors. A multicolor
     * archetype is split into concentric bands, one per color in WUBRG order
     * from the outside in; one with no known colors is gray. The legend
     * names every slice, so color is never the only way to tell them apart.
     * Slices are SVG donut segments in a 200x200 viewBox, starting at 12
     * o'clock and going clockwise.
     */
    public List<PieSlice> metagamePie() {
        int total = totalDeckUsage();
        List<PieSlice> slices = new ArrayList<>();
        if (total == 0) {
            return slices;
        }
        double start = 0;
        for (int i = 0; i < metagame.size(); i++) {
            MetagameDeck deck = metagame.get(i);
            double end = i == metagame.size() - 1 ? 360 : start + 360.0 * deck.usageCount() / total;
            slices.add(new PieSlice(i, deck, 100.0 * deck.usageCount() / total, bands(deck.colors(), start, end)));
            start = end;
        }
        return slices;
    }

    static List<Band> bands(List<String> colors, double start, double end) {
        if (colors.isEmpty()) {
            return List.of(new Band(NO_COLOR, donutSegment(start, end, OUTER_RADIUS, INNER_RADIUS)));
        }
        List<Band> bands = new ArrayList<>();
        double width = (OUTER_RADIUS - INNER_RADIUS) / colors.size();
        for (int i = 0; i < colors.size(); i++) {
            double outer = OUTER_RADIUS - i * width;
            bands.add(new Band(MANA_COLORS.getOrDefault(colors.get(i), NO_COLOR),
                    donutSegment(start, end, outer, outer - width)));
        }
        return bands;
    }

    private static final double CENTER = 100;
    private static final double OUTER_RADIUS = 96;
    private static final double INNER_RADIUS = 60;

    // An annular sector from startDeg to endDeg (0 = 12 o'clock, clockwise).
    static String donutSegment(double startDeg, double endDeg) {
        return donutSegment(startDeg, endDeg, OUTER_RADIUS, INNER_RADIUS);
    }

    static String donutSegment(double startDeg, double endDeg, double outer, double inner) {
        // A single slice covering the whole ring can't be one SVG arc (its
        // start and end points coincide), so it stops just short of 360.
        double end = Math.min(endDeg, startDeg + 359.99);
        int largeArc = end - startDeg > 180 ? 1 : 0;
        return String.format(Locale.ROOT,
                "M%.2f %.2f A%s %s 0 %d 1 %.2f %.2f L%.2f %.2f A%s %s 0 %d 0 %.2f %.2f Z",
                x(outer, startDeg), y(outer, startDeg),
                radius(outer), radius(outer), largeArc, x(outer, end), y(outer, end),
                x(inner, end), y(inner, end),
                radius(inner), radius(inner), largeArc, x(inner, startDeg), y(inner, startDeg));
    }

    private static String radius(double r) {
        return r == Math.rint(r) ? String.valueOf((long) r) : String.format(Locale.ROOT, "%.2f", r);
    }

    private static double x(double r, double deg) {
        return CENTER + r * Math.sin(Math.toRadians(deg));
    }

    private static double y(double r, double deg) {
        return CENTER - r * Math.cos(Math.toRadians(deg));
    }

    /** One slice of the archetype pie: one band per color of the archetype. */
    public record PieSlice(int index, MetagameDeck deck, double percent, List<Band> bands) {
    }

    /** A colored ring segment of a slice, as an SVG path. */
    public record Band(String color, String path) {
    }

    public record Season(long id, String name, LocalDate startDate, LocalDate endDate,
                         int scheduledStages, int stagesPlayed, int bestStages,
                         double averagePlayersPerStage, boolean finished) {
    }

    /**
     * One row of the ranking. {@code stagePoints} is sorted from best to
     * worst, with {@code counted} marking the ones that add up to the total
     * (only the season's best N dates count).
     */
    public record Player(int position, String name, int totalPoints, int stagesPlayed,
                         int stagesWon, int stagesPerfect, List<StagePoints> stagePoints) {
    }

    public record StagePoints(int points, boolean counted) {
    }

    /**
     * A deck's usage over the season: how many times it was registered, its
     * share of all registrations (percent), the average points it made per
     * round, and its Magic colors in WUBRG order (empty when unknown).
     */
    public record MetagameDeck(String name, int usageCount, double usageRate, double pointsPerRound,
                               List<String> colors) {
        public MetagameDeck(String name, int usageCount, double usageRate, double pointsPerRound) {
            this(name, usageCount, usageRate, pointsPerRound, List.of());
        }
    }
}
