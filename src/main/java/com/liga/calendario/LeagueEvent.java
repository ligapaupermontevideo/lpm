package com.liga.calendario;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * One official date people can sign up for. A day can have more than one,
 * at different stores (Saturdays), so a sign-up belongs to an event, not
 * just to a day.
 *
 * @param onlyOfDay   whether it's the only official event that day
 * @param onlyAtVenue whether it's the only one that day at its store
 */
public record LeagueEvent(CalendarEvent event, boolean onlyOfDay, boolean onlyAtVenue) {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    // Sign-ups (and cancellations) close this long before the event starts,
    // so the league has time to prepare: 18:00 for the usual 19:30 dates.
    private static final int CLOSES_MINUTES_BEFORE = 90;
    private static final LocalTime CLOSES_WITHOUT_START_TIME = LocalTime.of(18, 0);

    public String id() {
        return event.getId();
    }

    public LocalDate date() {
        return event.getStartDate();
    }

    /** When it starts, or null for an all-day event. */
    public LocalDateTime start() {
        return event.isAllDay() ? null : event.getStart();
    }

    /** Time and store, e.g. "11:00 · Mulligan Center TCG", or null if neither is known. */
    public String place() {
        return place(start(), event.getVenue());
    }

    static String place(LocalDateTime start, String venue) {
        String place = Stream.of(start == null ? "" : start.format(TIME), venue == null ? "" : venue)
                .filter(part -> !part.isEmpty())
                .collect(Collectors.joining(" · "));
        return place.isEmpty() ? null : place;
    }

    /**
     * Whether this sign-up is for this event: same event id, or else same
     * store that day, since an event re-created in Google Calendar gets a
     * new id. A sign-up saved without an id only says the day, so it's for
     * this event only if there's no other that day.
     */
    public boolean matches(EventSignup signup) {
        if (!date().equals(signup.date())) return false;
        if (signup.eventId() == null) return onlyOfDay;
        return signup.eventId().equals(id()) || (onlyAtVenue && Objects.equals(event.getVenue(), signup.venue()));
    }

    public boolean isOpen(LocalDateTime now) {
        return now.isBefore(closesAt(date(), start()));
    }

    static LocalDateTime closesAt(LocalDate date, LocalDateTime start) {
        return start == null ? date.atTime(CLOSES_WITHOUT_START_TIME) : start.minusMinutes(CLOSES_MINUTES_BEFORE);
    }

    /** The query string that points the sign-up pages at this event. */
    public String query() {
        return query(date(), onlyOfDay ? null : id());
    }

    /** Same, from what a request sent; either can be null. */
    public static String query(LocalDate fecha, String evento) {
        String query = Stream.of(
                        fecha == null ? "" : "fecha=" + fecha,
                        evento == null || evento.isBlank() ? ""
                                : "evento=" + URLEncoder.encode(evento, StandardCharsets.UTF_8))
                .filter(part -> !part.isEmpty())
                .collect(Collectors.joining("&"));
        return query.isEmpty() ? "" : "?" + query;
    }
}
