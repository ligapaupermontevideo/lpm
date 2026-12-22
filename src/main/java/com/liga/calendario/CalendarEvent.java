package com.liga.calendario;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Map;
import java.util.regex.Pattern;

public class CalendarEvent {

    // A league organizer can put this marker anywhere in an event's title,
    // directly in Google Calendar, to make that date always open for
    // sign-up instead of only during its own nearest Monday-Sunday week
    // (see RegistrableDatesService). It's stripped from
    // the title wherever it's shown — see getDisplayTitle().
    private static final Pattern PINNED_MARKER = Pattern.compile("\\[especial\\]", Pattern.CASE_INSENSITIVE);

    // Same idea as PINNED_MARKER, but for blocking league-deck reservations
    // for this date instead — e.g. a format where everyone has to bring
    // their own deck. People can still sign up, just not pick "reservar un
    // deck" (see CalendarController#signUp/deckList/reserveDeck). Also
    // stripped from the title wherever it's shown — see getDisplayTitle().
    private static final Pattern NO_DECKS_MARKER = Pattern.compile("\\[nodecks\\]", Pattern.CASE_INSENSITIVE);

    // Google Calendar's fixed per-event color palette (colorId 1-11), so the
    // hover tooltip reuses the exact colors the event has in Google Calendar
    // itself. Events without a colorId use the calendar's own default color,
    // which isn't fetchable via a plain API key, so they fall back to the
    // site's accent color instead.
    private static final Map<String, String> EVENT_COLORS = Map.ofEntries(
            Map.entry("1", "#7986cb"),  // Lavanda
            Map.entry("2", "#33b679"),  // Salvia
            Map.entry("3", "#8e24aa"),  // Uva
            Map.entry("4", "#e67c73"),  // Flamenco
            Map.entry("5", "#f6bf26"),  // Banana
            Map.entry("6", "#f4511e"),  // Mandarina
            Map.entry("7", "#039be5"),  // Pavo real
            Map.entry("8", "#616161"),  // Grafito
            Map.entry("9", "#3f51b5"),  // Arandano
            Map.entry("10", "#0b8043"), // Albahaca
            Map.entry("11", "#d50000") // Tomate
    );
    private static final String DEFAULT_COLOR = "#e94560";

    private String id;
    private String title;
    private String description;
    private String location;
    private LocalDateTime start;
    private LocalDateTime end;
    private boolean allDay;
    private String colorId;

    // True for an event from the main league calendar (google.calendar.id),
    // false for one from an additional calendar (see CalendarProperties).
    // Those extra calendars are informational only — see
    // RegistrableDatesService — so defaulting to true
    // keeps every existing caller (including tests that never touch this
    // field) behaving as a signup-eligible, primary-calendar event.
    private boolean fromPrimaryCalendar = true;

    public CalendarEvent() {}

    public CalendarEvent(String id, String title, String description, String location,
                         LocalDateTime start, LocalDateTime end, boolean allDay) {
        this.id = id;
        this.title = title;
        this.description = description;
        this.location = location;
        this.start = start;
        this.end = end;
        this.allDay = allDay;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    /** Whether this event carries the always-open-for-sign-up marker. */
    public boolean isPinned() {
        return title != null && PINNED_MARKER.matcher(title).find();
    }

    /** Whether league decks can't be reserved for this date — see NO_DECKS_MARKER. */
    public boolean isNoDecks() {
        return title != null && NO_DECKS_MARKER.matcher(title).find();
    }

    /** The title with the pinned/no-decks markers (if any) stripped out, for display. */
    public String getDisplayTitle() {
        if (title == null) return null;
        String stripped = PINNED_MARKER.matcher(title).replaceAll("");
        stripped = NO_DECKS_MARKER.matcher(stripped).replaceAll("");
        return stripped.trim().replaceAll("\\s{2,}", " ");
    }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }

    /** The store's name: the location up to its first comma, before the street address. Null if there's none. */
    public String getVenue() {
        if (location == null) return null;
        String venue = location.split(",", 2)[0].trim();
        return venue.isEmpty() ? null : venue;
    }

    public LocalDateTime getStart() { return start; }
    public void setStart(LocalDateTime start) { this.start = start; }

    public LocalDateTime getEnd() { return end; }
    public void setEnd(LocalDateTime end) { this.end = end; }

    public boolean isAllDay() { return allDay; }
    public void setAllDay(boolean allDay) { this.allDay = allDay; }

    public String getColorId() { return colorId; }
    public void setColorId(String colorId) { this.colorId = colorId; }

    public boolean isFromPrimaryCalendar() { return fromPrimaryCalendar; }
    public void setFromPrimaryCalendar(boolean fromPrimaryCalendar) { this.fromPrimaryCalendar = fromPrimaryCalendar; }

    /** The event's color as it appears in Google Calendar, or the site's accent color if none was set. */
    public String getColorHex() {
        return colorId != null ? EVENT_COLORS.getOrDefault(colorId, DEFAULT_COLOR) : DEFAULT_COLOR;
    }

    public LocalDate getStartDate() {
        return start != null ? start.toLocalDate() : null;
    }

    /**
     * The last calendar date this event should be shown on. Google represents
     * an all-day event's end as exclusive (the day after the last actual day),
     * and a multi-day timed event that ends exactly at midnight is likewise
     * "over" the day before — both are normalized back to an inclusive date here.
     */
    public LocalDate getDisplayEndDate() {
        if (end == null) return getStartDate();
        LocalDate startDate = getStartDate();
        LocalDate endDate = end.toLocalDate();
        if (startDate == null || !endDate.isAfter(startDate)) return endDate;

        if (allDay || end.toLocalTime().equals(LocalTime.MIDNIGHT)) {
            return endDate.minusDays(1);
        }
        return endDate;
    }

    public boolean isMultiDay() {
        LocalDate startDate = getStartDate();
        LocalDate endDate = getDisplayEndDate();
        return startDate != null && endDate != null && endDate.isAfter(startDate);
    }
}
