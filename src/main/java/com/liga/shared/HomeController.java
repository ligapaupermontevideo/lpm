package com.liga.shared;

import com.liga.clasificacion.LeagueStandingsService;
import com.liga.calendario.EventSignupStore;
import com.liga.calendario.LeagueEvent;
import com.liga.calendario.RegistrableDatesService;
import com.liga.calendario.RegistrableDatesService.Overview;
import com.liga.mazos.Deck;
import com.liga.mazos.MoxfieldDeckService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.time.format.DateTimeFormatter;
import java.util.List;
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
    public record UpcomingDateView(String label, String title, String place, boolean registrable, boolean noDecks, long signups) {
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

    // The hero shows the nearest event people can still sign up for — the
    // same set the sign-up form offers — so its "Anotarme" button always
    // lands on one the form accepts. The preview then lists the ones after
    // it, open for sign-up or not yet (the same day's other store included).
    private void addCalendar(Model model) {
        Overview overview = registrableDatesService.overview(UPCOMING_DATES + 1);
        LeagueEvent hero = overview.open().stream().findFirst().orElse(null);
        if (hero != null) {
            model.addAttribute("nextDate", registrableDatesService.toDateOption(hero.date()));
            model.addAttribute("nextEvent", hero.event());
            model.addAttribute("nextSignupUrl", "/calendario/anotarse" + hero.query());
            model.addAttribute("nextSignups", signupStore.countFor(hero));
            if (hero.start() != null) {
                model.addAttribute("nextTime", hero.start().format(TIME_FORMAT));
            }
        }

        List<UpcomingDateView> upcoming = overview.upcoming().stream()
                .filter(date -> !date.event().equals(hero))
                .limit(UPCOMING_DATES)
                .map(date -> new UpcomingDateView(
                        date.date().label(),
                        date.event().event().getDisplayTitle(),
                        date.event().place(),
                        date.registrable(),
                        date.event().event().isNoDecks(),
                        signupStore.countFor(date.event())))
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
