package com.liga.calendario;

import com.liga.mazos.Deck;
import com.liga.mazos.DeckReservation;
import com.liga.mazos.DeckReservationStore;
import com.liga.mazos.MoxfieldDeckService;
import com.liga.shared.SectionAccess;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Renders the month grid at {@code /calendario}. Signing up and reserving a
 * deck are separate flows — see {@link AnotarseController} and
 * {@link com.liga.mazos.DeckReservaController}.
 */
@Controller
public class CalendarController {

    private final GoogleCalendarService calendarService;
    private final SectionAccess sectionAccess;
    private final Clock clock;
    private final EventSignupStore signupStore;
    private final DeckReservationStore reservationStore;
    private final MoxfieldDeckService deckService;
    private final RegistrableDatesService registrableDatesService;

    public CalendarController(GoogleCalendarService calendarService, SectionAccess sectionAccess, Clock clock,
                               EventSignupStore signupStore, DeckReservationStore reservationStore,
                               MoxfieldDeckService deckService, RegistrableDatesService registrableDatesService) {
        this.calendarService = calendarService;
        this.sectionAccess = sectionAccess;
        this.clock = clock;
        this.signupStore = signupStore;
        this.reservationStore = reservationStore;
        this.deckService = deckService;
        this.registrableDatesService = registrableDatesService;
    }

    @GetMapping("/calendario")
    public String index(@RequestParam(value = "year", required = false) Integer year,
                         @RequestParam(value = "month", required = false) Integer month,
                         Model model) {
        sectionAccess.requireEnabled("/calendario");

        // Montevideo's date (the clock bean), not the server's: Render runs
        // on UTC, which is already the next day from 21:00 here.
        LocalDate today = LocalDate.now(clock);
        YearMonth current = (year != null && month != null)
                ? YearMonth.of(year, month)
                : YearMonth.from(today);

        LocalDate[] range = CalendarGridBuilder.gridRange(current);
        List<CalendarEvent> events = calendarService.getEvents(range[0], range[1]);

        YearMonth previous = current.minusMonths(1);
        YearMonth next = current.plusMonths(1);

        CalendarMonthView monthView = CalendarGridBuilder.buildMonth(current, events, today);

        model.addAttribute("month", monthView);
        model.addAttribute("prevYear", previous.getYear());
        model.addAttribute("prevMonth", previous.getMonthValue());
        model.addAttribute("nextYear", next.getYear());
        model.addAttribute("nextMonth", next.getMonthValue());
        model.addAttribute("signupUrls", buildSignupUrls(monthView));
        model.addAttribute("hasEventsThisMonth", hasEventsThisMonth(monthView));
        model.addAttribute("signupsByDate", signupInfoByDate());
        return "index";
    }

    // The agenda (list) view only lists in-month days, unlike the grid which
    // also fills in adjacent-month padding days — so its "no events" check
    // needs its own pass rather than reusing the raw fetched events list.
    private boolean hasEventsThisMonth(CalendarMonthView month) {
        return month.getWeeks().stream()
                .flatMap(List::stream)
                .anyMatch(day -> day.isInMonth() && day.isHasEvents());
    }

    // One sign-up link per calendar day, keyed by date so the template can
    // show it directly on the day cell — only for dates currently open for
    // sign-up (see RegistrableDatesService). A date with an official event
    // that falls outside that window still shows on the grid as
    // informational (dot + tooltip), just without a sign-up badge.
    private Map<LocalDate, String> buildSignupUrls(CalendarMonthView month) {
        Map<LocalDate, CalendarEvent> registrable = registrableDatesService.registrableEventsByDate();
        Map<LocalDate, String> urls = new LinkedHashMap<>();
        for (List<CalendarDay> week : month.getWeeks()) {
            for (CalendarDay day : week) {
                if (registrable.containsKey(day.getDate())) {
                    urls.put(day.getDate(), "/calendario/anotarse?fecha=" + day.getDate());
                }
            }
        }
        return urls;
    }

    // Who's signed up for each date, and with which deck (colors included,
    // so the calendar can show its mana pips the same way the deck list
    // does), so the calendar can show it publicly — but only while the date
    // hasn't passed yet; once it has, the list of attendees is no longer
    // useful to show and just clutters old days.
    private Map<LocalDate, List<AttendeeInfo>> signupInfoByDate() {
        LocalDate today = LocalDate.now(clock);
        Map<String, DeckReservation> reservationByPlayerAndDate = new LinkedHashMap<>();
        reservationStore.all().forEach(reservation ->
                reservationByPlayerAndDate.put(reservation.playerKey() + "|" + reservation.date(), reservation));

        Map<LocalDate, List<AttendeeInfo>> byDate = new LinkedHashMap<>();
        signupStore.all().stream()
                .filter(signup -> !signup.date().isBefore(today))
                .forEach(signup -> {
                    DeckReservation reservation = reservationByPlayerAndDate.get(signup.playerKey() + "|" + signup.date());
                    String deck = reservation != null ? reservation.deckName() : "Propio Deck";
                    List<String> deckColors = reservation != null ? colorsOf(reservation.deckId()) : List.of();
                    byDate.computeIfAbsent(signup.date(), d -> new ArrayList<>())
                            .add(new AttendeeInfo(signup.fullName(), deck, deckColors));
                });
        return byDate;
    }

    private List<String> colorsOf(String deckId) {
        return deckService.getDecks().stream()
                .filter(deck -> deck.id().equals(deckId))
                .findFirst()
                .map(Deck::colors)
                .orElse(List.of());
    }

    public record AttendeeInfo(String fullName, String deck, List<String> deckColors) {
    }
}
