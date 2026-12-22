package com.liga.calendario;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Which official events are currently open for sign-up, shared by every
 * controller in the sign-up/deck-reservation flow ({@link CalendarController},
 * the "anotarse" form, and the deck-reservation form) so they all agree on
 * the same window and formatting instead of each recomputing it.
 */
@Component
public class RegistrableDatesService {

    private final GoogleCalendarService calendarService;
    private final Clock clock;

    public RegistrableDatesService(GoogleCalendarService calendarService, Clock clock) {
        this.calendarService = calendarService;
        this.clock = clock;
    }

    /**
     * Every official event from today on, and which of them are open for
     * sign-up, from a single calendar fetch.
     */
    public Schedule schedule() {
        List<LeagueEvent> official = officialEvents();
        return new Schedule(official, openWindow(official));
    }

    public record Schedule(List<LeagueEvent> official, List<LeagueEvent> open) {

        /**
         * The open event a request points at: by event id, or by date alone
         * when that day has a single event. Empty if it isn't open, or if
         * the date alone doesn't say which of its events is meant.
         */
        public Optional<LeagueEvent> findOpen(LocalDate fecha, String evento) {
            boolean byId = evento != null && !evento.isBlank();
            return open.stream()
                    .filter(event -> byId ? evento.equals(event.id()) : event.onlyOfDay() && event.date().equals(fecha))
                    .findFirst();
        }

        /**
         * These sign-ups by event, in date and time order. One whose event
         * is no longer in the calendar is grouped by the store it was for.
         */
        public List<SignupGroup> group(List<EventSignup> signups) {
            Map<LocalDate, List<EventSignup>> byDate = signups.stream()
                    .sorted(Comparator.comparing(EventSignup::createdAt))
                    .collect(Collectors.groupingBy(EventSignup::date, TreeMap::new, Collectors.toList()));

            List<SignupGroup> groups = new ArrayList<>();
            byDate.forEach((date, daySignups) -> {
                List<LeagueEvent> events = official.stream().filter(event -> event.date().equals(date)).toList();
                Map<String, List<EventSignup>> byPlace = new TreeMap<>(Comparator.nullsLast(Comparator.naturalOrder()));
                daySignups.forEach(signup -> {
                    String place = events.stream()
                            .filter(event -> event.matches(signup))
                            .findFirst()
                            .map(LeagueEvent::place)
                            .orElse(signup.place());
                    byPlace.computeIfAbsent(place, key -> new ArrayList<>()).add(signup);
                });
                boolean onlyOfDay = byPlace.size() == 1 && events.size() <= 1;
                byPlace.forEach((place, placeSignups) ->
                        groups.add(new SignupGroup(date, place, onlyOfDay, placeSignups)));
            });
            return groups;
        }
    }

    /**
     * The open events plus the next {@code limit} official ones overall
     * (whether already open for sign-up or not yet), from a single calendar
     * fetch — for the home page, which shows both.
     */
    public Overview overview(int limit) {
        Schedule schedule = schedule();
        LocalDateTime now = LocalDateTime.now(clock);
        List<UpcomingDate> next = schedule.official().stream()
                .filter(event -> event.isOpen(now))
                .limit(limit)
                .map(event -> new UpcomingDate(toDateOption(event.date()), event, schedule.open().contains(event)))
                .toList();
        return new Overview(schedule.open(), next);
    }

    public record Overview(List<LeagueEvent> open, List<UpcomingDate> upcoming) {
    }

    /** An upcoming official event and whether people can already sign up for it. */
    public record UpcomingDate(DateOption date, LeagueEvent event, boolean registrable) {
    }

    // Only single-day events from the main league calendar count as
    // "fechas oficiales" people can sign up for — multi-day events (like
    // the season-long "Temporada ..." entry) and anything from an extra
    // calendar (see CalendarEvent#isFromPrimaryCalendar/CalendarProperties)
    // are purely informational. So is an all-day entry on a day that also
    // has an event with a start time ("Comienzo Temporada ...").
    private List<LeagueEvent> officialEvents() {
        LocalDate today = LocalDate.now(clock);
        Map<LocalDate, List<CalendarEvent>> byDate = calendarService.getEvents(today, today.plusMonths(12)).stream()
                .filter(CalendarEvent::isFromPrimaryCalendar)
                .filter(event -> !event.isMultiDay())
                .filter(event -> event.getStartDate() != null && !event.getStartDate().isBefore(today))
                .sorted(Comparator.comparing(CalendarEvent::getStart))
                .collect(Collectors.groupingBy(CalendarEvent::getStartDate, TreeMap::new, Collectors.toList()));

        List<LeagueEvent> official = new ArrayList<>();
        byDate.values().forEach(day -> {
            List<CalendarEvent> timed = day.stream().filter(event -> !event.isAllDay()).toList();
            List<CalendarEvent> events = timed.isEmpty() ? day : timed;
            events.forEach(event -> official.add(new LeagueEvent(event, events.size() == 1,
                    events.stream().filter(other -> Objects.equals(other.getVenue(), event.getVenue())).count() == 1)));
        });
        return official;
    }

    // The window is "one week at a time": only the nearest Monday-Sunday
    // week that still has an open event in it, so this naturally rolls over
    // to the following week once every event in the current one has closed —
    // this keeps the list from overwhelming people with every date on the
    // calendar at once. The one exception is a "pinned" event (see
    // CalendarEvent#isPinned) — those stay open no matter which week it is.
    private List<LeagueEvent> openWindow(List<LeagueEvent> official) {
        LocalDateTime now = LocalDateTime.now(clock);
        List<LeagueEvent> open = official.stream().filter(event -> event.isOpen(now)).toList();
        LocalDate weekEnd = open.stream()
                .filter(event -> !event.event().isPinned())
                .map(LeagueEvent::date)
                .findFirst()
                .map(nearest -> nearest.plusDays(7 - nearest.getDayOfWeek().getValue()))
                .orElse(LocalDate.MIN);
        return open.stream()
                .filter(event -> event.event().isPinned() || !event.date().isAfter(weekEnd))
                .toList();
    }

    /**
     * Whether this sign-up can still be cancelled: until sign-ups for its
     * event close (see {@link LeagueEvent#closesAt}).
     */
    public boolean isBeforeCutoff(EventSignup signup) {
        return LocalDateTime.now(clock).isBefore(LeagueEvent.closesAt(signup.date(), signup.eventStart()));
    }

    /** The event as the sign-up form lists it, e.g. "Sábado 23 de enero · 11:00 · Mulligan Center TCG". */
    public EventOption toEventOption(LeagueEvent event) {
        return new EventOption(event.date(), event.id(), label(event.date(), event.place()));
    }

    /** The event a sign-up is for, labelled the same way. */
    public String toLabel(EventSignup signup) {
        return label(signup.date(), signup.place());
    }

    private String label(LocalDate date, String place) {
        String day = toDateOption(date).label();
        return place == null ? day : day + " · " + place;
    }

    public DateOption toDateOption(LocalDate date) {
        String weekday = date.getDayOfWeek().getDisplayName(TextStyle.FULL, new Locale("es", "UY"));
        String month = date.getMonth().getDisplayName(TextStyle.FULL, new Locale("es", "UY"));
        String label = "%s %d de %s".formatted(capitalize(weekday), date.getDayOfMonth(), month);
        return new DateOption(date, label);
    }

    private String capitalize(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
