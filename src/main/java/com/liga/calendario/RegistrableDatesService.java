package com.liga.calendario;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.TextStyle;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Which calendar dates are currently open for sign-up, shared by every
 * controller in the sign-up/deck-reservation flow ({@link CalendarController},
 * the "anotarse" form, and the deck-reservation form) so they all agree on
 * the same window and formatting instead of each recomputing it.
 */
@Component
public class RegistrableDatesService {

    // Same-day sign-ups close at 18:00, same cutoff and reasoning as deck
    // reservations — the league needs time to prepare before that day's
    // event.
    private static final LocalTime SAME_DAY_CUTOFF = LocalTime.of(18, 0);

    private final GoogleCalendarService calendarService;
    private final Clock clock;

    public RegistrableDatesService(GoogleCalendarService calendarService, Clock clock) {
        this.calendarService = calendarService;
        this.clock = clock;
    }

    // Only single-day events from the main league calendar count as
    // "fechas oficiales" people can sign up for — multi-day events (like
    // the season-long "Temporada ..." entry) and anything from an extra
    // calendar (see CalendarEvent#isFromPrimaryCalendar/CalendarProperties)
    // are purely informational. The window itself is "one week at a time":
    // only the nearest Monday-Sunday week that still has a registrable date
    // in it, so this naturally rolls over to the following week once every
    // date in the current one has passed or hit the same-day cutoff — this
    // keeps the list from overwhelming people with every date on the
    // calendar at once. The one exception is a "pinned" event (see
    // CalendarEvent#isPinned) — those stay registrable no matter which week
    // it is.
    public Map<LocalDate, CalendarEvent> registrableEventsByDate() {
        return registrableWindow(upcomingOfficialDates());
    }

    /**
     * The registrable dates plus the next {@code limit} official dates
     * overall (whether already open for sign-up or not yet), from a single
     * calendar fetch — for the home page, which shows both.
     */
    public Overview overview(int limit) {
        Map<LocalDate, CalendarEvent> upcoming = upcomingOfficialDates();
        Map<LocalDate, CalendarEvent> registrable = registrableWindow(upcoming);
        List<UpcomingDate> next = upcoming.entrySet().stream()
                .limit(limit)
                .map(entry -> new UpcomingDate(toDateOption(entry.getKey()), entry.getValue(),
                        registrable.containsKey(entry.getKey())))
                .toList();
        return new Overview(registrable, next);
    }

    public record Overview(Map<LocalDate, CalendarEvent> registrable, List<UpcomingDate> upcoming) {
    }

    /** An upcoming official date and whether people can already sign up for it. */
    public record UpcomingDate(DateOption date, CalendarEvent event, boolean registrable) {
    }

    // Every official date from now on (see the comment above
    // registrableEventsByDate for what counts as official), sorted by date.
    private Map<LocalDate, CalendarEvent> upcomingOfficialDates() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        LocalDate horizon = today.plusMonths(12);

        Map<LocalDate, CalendarEvent> byDate = new LinkedHashMap<>();
        calendarService.getEvents(today, horizon).stream()
                .filter(CalendarEvent::isFromPrimaryCalendar)
                .filter(event -> !event.isMultiDay())
                .filter(event -> event.getStartDate() != null && isRegistrable(event.getStartDate(), now))
                .sorted(Comparator.comparing(CalendarEvent::getStartDate))
                .forEach(event -> byDate.putIfAbsent(event.getStartDate(), event));
        return byDate;
    }

    private Map<LocalDate, CalendarEvent> registrableWindow(Map<LocalDate, CalendarEvent> byDate) {
        if (byDate.isEmpty()) {
            return byDate;
        }

        Map<LocalDate, CalendarEvent> pinned = new LinkedHashMap<>();
        Map<LocalDate, CalendarEvent> rest = new LinkedHashMap<>();
        byDate.forEach((date, event) -> (event.isPinned() ? pinned : rest).put(date, event));

        if (rest.isEmpty()) {
            return pinned;
        }

        LocalDate nearest = rest.keySet().iterator().next();
        LocalDate weekStart = nearest.minusDays(nearest.getDayOfWeek().getValue() - 1);
        LocalDate weekEnd = weekStart.plusDays(6);

        Map<LocalDate, CalendarEvent> result = new LinkedHashMap<>(pinned);
        rest.forEach((date, event) -> {
            if (!date.isBefore(weekStart) && !date.isAfter(weekEnd)) {
                result.put(date, event);
            }
        });
        return result;
    }

    /**
     * Whether it's still before this date's cutoff (18:00 that same day):
     * the time limit to sign up, and also to cancel a sign-up.
     */
    public boolean isBeforeCutoff(LocalDate date) {
        return isRegistrable(date, LocalDateTime.now(clock));
    }

    private boolean isRegistrable(LocalDate date, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        if (date.isBefore(today)) {
            return false;
        }
        if (date.isEqual(today)) {
            return now.toLocalTime().isBefore(SAME_DAY_CUTOFF);
        }
        return true;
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
