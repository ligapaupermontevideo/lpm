package com.liga.clasificacion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.liga.clasificacion.LeagueStandings.MetagameDeck;
import com.liga.clasificacion.LeagueStandings.Player;
import com.liga.clasificacion.LeagueStandings.Season;
import com.liga.clasificacion.LeagueStandings.StagePoints;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Builds the league's current-season standings from the LPI MetaHub API:
 * the league's most recent season ({@code /leagues/{id}/seasons}), its
 * ranking ({@code /seasons/{id}/ranking}) and metagame
 * ({@code /seasons/{id}/metagameStats}).
 *
 * <p>The result is kept for a few minutes so every page view doesn't hit
 * the API, and if the API fails the last good result keeps being served;
 * only when there has never been one is the page left without data.
 */
@Service
public class LeagueStandingsService {

    private static final Logger log = LoggerFactory.getLogger(LeagueStandingsService.class);
    private static final ZoneId MONTEVIDEO = ZoneId.of("America/Montevideo");
    private static final Duration CACHE_TTL = Duration.ofMinutes(10);

    private final LpiApiClient api;
    private final Clock clock;
    private final long leagueId;
    private final ObjectMapper mapper = new ObjectMapper();

    private final Map<Long, Cached<LeagueStandings>> standingsCache = new HashMap<>();
    private Cached<List<SeasonOption>> seasonsCache;
    private Cached<Map<String, List<String>>> archetypeColorsCache;

    private final AtomicBoolean refreshing = new AtomicBoolean();
    Executor refreshExecutor = ForkJoinPool.commonPool();

    @Value("${liga.lpi.warm-up:true}")
    boolean warmUpOnStartup = true;

    public LeagueStandingsService(LpiApiClient api, Clock clock,
                                  @Value("${liga.lpi.league-id:179}") long leagueId) {
        this.api = api;
        this.clock = clock;
        this.leagueId = leagueId;
    }

    /** A season visitors can pick: one of this league's that has already started. */
    public record SeasonOption(long id, String name, LocalDate startDate) {
    }

    private record Cached<T>(T value, Instant at) {
    }

    /**
     * This league's seasons that have already started, newest first. Seasons
     * scheduled for later are left out until they begin: the API has no
     * ranking for them yet (it answers with a null payLoad).
     */
    public synchronized List<SeasonOption> seasons() {
        Instant now = clock.instant();
        if (seasonsCache != null && fresh(seasonsCache, now)) {
            return seasonsCache.value();
        }
        try {
            LocalDate today = LocalDate.now(clock.withZone(MONTEVIDEO));
            List<SeasonOption> options = new ArrayList<>();
            for (JsonNode s : payload("/leagues/" + leagueId + "/seasons")) {
                LocalDate start = date(s, "startDate");
                if (!start.isAfter(today)) {
                    options.add(new SeasonOption(s.path("id").asLong(), s.path("name").asText().trim(), start));
                }
            }
            options.sort(Comparator.comparing(SeasonOption::startDate).reversed());
            seasonsCache = new Cached<>(List.copyOf(options), now);
        } catch (IOException | RuntimeException e) {
            log.warn("Could not load the league's seasons from the LPI API: {}", e.toString());
        }
        return seasonsCache != null ? seasonsCache.value() : List.of();
    }

    /** The most recent season that has already started. */
    public Optional<LeagueStandings> current() {
        return standings(null);
    }

    /**
     * The standings of {@code seasonId}, or of the most recent started season
     * when it's null. Empty when the season isn't one of this league's
     * started seasons, or when it could never be loaded.
     */
    /**
     * The current season's standings for the home page, without ever
     * waiting on the API: whatever is already cached (even if a bit old),
     * and a refresh in the background when it's missing or stale. So a slow
     * or down API never slows the home page; at worst its Top 3 card is
     * missing until the first load finishes.
     */
    public Optional<LeagueStandings> currentIfLoaded() {
        Optional<LeagueStandings> cached;
        boolean stale;
        synchronized (this) {
            Instant now = clock.instant();
            Cached<LeagueStandings> current = seasonsCache == null || seasonsCache.value().isEmpty()
                    ? null : standingsCache.get(seasonsCache.value().get(0).id());
            cached = Optional.ofNullable(current).map(Cached::value);
            stale = current == null || !fresh(current, now) || !fresh(seasonsCache, now);
        }
        if (stale) {
            refreshInBackground();
        }
        return cached;
    }

    /** Loads the current season in the background, once at a time. */
    public void refreshInBackground() {
        if (refreshing.compareAndSet(false, true)) {
            refreshExecutor.execute(() -> {
                try {
                    current();
                } finally {
                    refreshing.set(false);
                }
            });
        }
    }

    // Loads the standings as soon as the app is up, so the home page's Top 3
    // is there for the first visitors after a deploy. Off in tests.
    @EventListener(ApplicationReadyEvent.class)
    public void warmUp() {
        if (warmUpOnStartup) {
            refreshInBackground();
        }
    }

    public synchronized Optional<LeagueStandings> standings(Long seasonId) {
        List<SeasonOption> seasons = seasons();
        Optional<SeasonOption> season = seasonId == null
                ? seasons.stream().findFirst()
                : seasons.stream().filter(s -> s.id() == seasonId).findFirst();
        if (season.isEmpty()) {
            return Optional.empty();
        }
        long id = season.get().id();
        Instant now = clock.instant();
        Cached<LeagueStandings> cached = standingsCache.get(id);
        if (cached != null && fresh(cached, now)) {
            return Optional.of(cached.value());
        }
        try {
            cached = new Cached<>(fetch(id), now);
            standingsCache.put(id, cached);
        } catch (IOException | RuntimeException e) {
            log.warn("Could not load season {} from the LPI API, {}: {}", id,
                    cached != null ? "showing the last good result" : "no result to show", e.toString());
        }
        return Optional.ofNullable(cached).map(Cached::value);
    }

    private static boolean fresh(Cached<?> cached, Instant now) {
        return cached.at().plus(CACHE_TTL).isAfter(now);
    }

    private LeagueStandings fetch(long seasonId) throws IOException {
        // The seasons list leaves out some fields (the average players per
        // date), so the season itself is read from its own endpoint.
        Season season = season(payload("/seasons/" + seasonId));
        // A season that has started but has no results yet answers with a
        // null payLoad: shown as an empty ranking, not as an error.
        return new LeagueStandings(season,
                ranking(payloadOrEmpty("/seasons/" + seasonId + "/ranking"), season.bestStages()),
                metagame(payloadOrEmpty("/seasons/" + seasonId + "/metagameStats"), archetypeColors()));
    }

    /**
     * Each archetype's Magic colors, by lower-cased name, from the API's
     * list of archetype names ({@code /decknames}, e.g. "Grixis Affinity" ->
     * U, B, R). Kept for a day, since it rarely changes. If it can't be
     * loaded the standings still show, just with gray slices.
     */
    private Map<String, List<String>> archetypeColors() {
        Instant now = clock.instant();
        if (archetypeColorsCache != null && archetypeColorsCache.at().plus(Duration.ofDays(1)).isAfter(now)) {
            return archetypeColorsCache.value();
        }
        try {
            Map<String, List<String>> colors = new HashMap<>();
            for (JsonNode archetype : payloadOrEmpty("/decknames")) {
                colors.put(archetype.path("name").asText().trim().toLowerCase(Locale.ROOT),
                        wubrg(archetype.path("colorIdentity").asText("")));
            }
            archetypeColorsCache = new Cached<>(Map.copyOf(colors), now);
        } catch (IOException | RuntimeException e) {
            log.warn("Could not load the archetypes' colors from the LPI API: {}", e.toString());
        }
        return archetypeColorsCache != null ? archetypeColorsCache.value() : Map.of();
    }

    // "G,U" -> [U, G]: Magic's color order, whatever order the API lists them in.
    static List<String> wubrg(String colorIdentity) {
        List<String> colors = new ArrayList<>();
        for (String color : List.of("W", "U", "B", "R", "G")) {
            for (String part : colorIdentity.split(",")) {
                if (part.trim().equalsIgnoreCase(color)) {
                    colors.add(color);
                    break;
                }
            }
        }
        return List.copyOf(colors);
    }

    private Season season(JsonNode s) {
        LocalDate end = date(s, "endDate");
        return new Season(s.path("id").asLong(), s.path("name").asText().trim(),
                date(s, "startDate"), end,
                s.path("scheduledStages").asInt(), s.path("stagesPlayed").asInt(), s.path("bestStages").asInt(),
                s.path("averagePlayersPerStage").asDouble(),
                LocalDate.now(clock.withZone(MONTEVIDEO)).isAfter(end));
    }

    // The API already sorts the ranking (points, then its own tiebreaker).
    static List<Player> ranking(JsonNode rows, int bestStages) {
        List<Player> players = new ArrayList<>();
        int position = 1;
        for (JsonNode row : rows) {
            List<Integer> points = new ArrayList<>();
            row.path("stagesPoints").forEach(p -> points.add(p.asInt()));
            points.sort(Comparator.reverseOrder());
            List<StagePoints> stagePoints = new ArrayList<>();
            for (int i = 0; i < points.size(); i++) {
                stagePoints.add(new StagePoints(points.get(i), bestStages <= 0 || i < bestStages));
            }
            players.add(new Player(position++, row.path("name").asText().trim(),
                    row.path("totalPoints").asInt(), row.path("stagesPlayed").asInt(),
                    row.path("stagesWon").asInt(), row.path("stagesPerfect").asInt(), stagePoints));
        }
        return players;
    }

    // The API groups the entries whose deck wasn't recorded under a blank name.
    static final String NO_ARCHETYPE = "Sin arquetipo registrado";

    static List<MetagameDeck> metagame(JsonNode rows, Map<String, List<String>> archetypeColors) {
        List<MetagameDeck> decks = new ArrayList<>();
        for (JsonNode row : rows) {
            String name = row.path("deckName").asText().trim();
            decks.add(new MetagameDeck(name.isEmpty() ? NO_ARCHETYPE : name, row.path("usageCount").asInt(),
                    row.path("usageRate").asDouble(), row.path("pointsRate").asDouble(),
                    archetypeColors.getOrDefault(name.toLowerCase(Locale.ROOT), List.of())));
        }
        decks.sort(Comparator.comparingInt(MetagameDeck::usageCount).reversed()
                .thenComparing(Comparator.comparingDouble(MetagameDeck::pointsPerRound).reversed()));
        return decks;
    }

    private JsonNode payload(String path) throws IOException {
        JsonNode payload = readPayload(path);
        if (payload == null) {
            throw new IOException("LPI API " + path + " returned no payLoad");
        }
        return payload;
    }

    // The payLoad, or an empty array when the API answers with a null one.
    private JsonNode payloadOrEmpty(String path) throws IOException {
        JsonNode payload = readPayload(path);
        return payload != null ? payload : mapper.createArrayNode();
    }

    private JsonNode readPayload(String path) throws IOException {
        JsonNode root = mapper.readTree(api.get(path));
        String error = root.path("errorMsg").asText("");
        if (!error.isBlank()) {
            throw new IOException("LPI API " + path + " error: " + error);
        }
        JsonNode payload = root.path("payLoad");
        return payload.isMissingNode() || payload.isNull() ? null : payload;
    }

    // Dates come as UTC instants ("2026-10-19T03:00:00Z" is midnight in
    // Montevideo), so they're read in Montevideo's zone.
    private static LocalDate date(JsonNode node, String field) {
        return OffsetDateTime.parse(node.path(field).asText()).atZoneSameInstant(MONTEVIDEO).toLocalDate();
    }
}
