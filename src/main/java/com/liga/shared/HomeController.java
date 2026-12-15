package com.liga.shared;

import com.liga.clasificacion.LeagueStandingsService;
import com.liga.calendario.CalendarEvent;
import com.liga.calendario.EventSignupStore;
import com.liga.calendario.RegistrableDatesService;
import com.liga.calendario.RegistrableDatesService.Overview;
import com.liga.mazos.Deck;
import com.liga.mazos.MoxfieldDeckService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The home page: a hero with the next date open for sign-up, followed by
 * previews of the site's content (upcoming dates, the season's Top 3, the
 * league's decks) instead of plain links — the navigation bar already
 * links every section.
 */
@Controller
public class HomeController {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    // The hero date plus this many more in the "Próximas fechas" preview.
    private static final int UPCOMING_DATES = 3;
    private static final int PREVIEW_DECKS = 4;

    private final SectionAccess sectionAccess;
    private final RegistrableDatesService registrableDatesService;
    private final EventSignupStore signupStore;
    private final MoxfieldDeckService deckService;
    private final LeagueStandingsService standingsService;

    public HomeController(SectionAccess sectionAccess, RegistrableDatesService registrableDatesService,
                          EventSignupStore signupStore, MoxfieldDeckService deckService,
                          LeagueStandingsService standingsService) {
        this.sectionAccess = sectionAccess;
        this.registrableDatesService = registrableDatesService;
        this.signupStore = signupStore;
        this.deckService = deckService;
        this.standingsService = standingsService;
    }

    /** One row of the "Próximas fechas" preview. */
    public record UpcomingDateView(String label, String title, boolean registrable, boolean noDecks, long signups) {
    }

    @GetMapping("/")
    public String home(Model model) {
        boolean calendarEnabled = sectionAccess.isFeatureEnabled("calendario");
        model.addAttribute("calendarEnabled", calendarEnabled);
        if (calendarEnabled) {
            addCalendar(model);
        }

        // Only from what's already cached: the home page never waits on the
        // standings API (see LeagueStandingsService#currentIfLoaded).
        if (sectionAccess.isFeatureEnabled("clasificacion")) {
            standingsService.currentIfLoaded()
                    .filter(standings -> !standings.ranking().isEmpty())
                    .ifPresent(standings -> model.addAttribute("standings", standings));
        }

        boolean decksEnabled = sectionAccess.isFeatureEnabled("mazos");
        model.addAttribute("decksEnabled", decksEnabled);
        if (decksEnabled) {
            addDecks(model);
        }
        return "home";
    }

    // The hero shows the nearest date people can still sign up for — the
    // same set the sign-up form offers — so its "Anotarme" button always
    // lands on a date the form accepts. The preview then lists the dates
    // after it, open for sign-up or not yet.
    private void addCalendar(Model model) {
        Overview overview = registrableDatesService.overview(UPCOMING_DATES + 1);
        Map<LocalDate, CalendarEvent> registrable = overview.registrable();

        LocalDate heroDate = registrable.keySet().stream().min(LocalDate::compareTo).orElse(null);
        if (heroDate != null) {
            CalendarEvent event = registrable.get(heroDate);
            model.addAttribute("nextDate", registrableDatesService.toDateOption(heroDate));
            model.addAttribute("nextEvent", event);
            model.addAttribute("nextSignups", signupStore.countFor(heroDate));
            if (!event.isAllDay() && event.getStart() != null) {
                model.addAttribute("nextTime", event.getStart().format(TIME_FORMAT));
            }
        }

        List<UpcomingDateView> upcoming = overview.upcoming().stream()
                .filter(date -> !date.date().value().equals(heroDate))
                .limit(UPCOMING_DATES)
                .map(date -> new UpcomingDateView(
                        date.date().label(),
                        date.event().getDisplayTitle(),
                        date.registrable(),
                        date.event().isNoDecks(),
                        signupStore.countFor(date.date().value())))
                .toList();
        model.addAttribute("upcomingDates", upcoming);
    }

    // Decks with known card art first, so the preview tiles show pictures
    // whenever there are enough of them; Moxfield already returns the list
    // most recently updated first.
    private void addDecks(Model model) {
        List<Deck> decks = deckService.getDecks();
        List<Deck> preview = Stream.concat(
                        decks.stream().filter(deck -> deck.artUrl() != null),
                        decks.stream().filter(deck -> deck.artUrl() == null))
                .limit(PREVIEW_DECKS)
                .toList();
        model.addAttribute("deckCount", decks.size());
        model.addAttribute("previewDecks", preview);
    }
}
