package com.liga.shared;

import com.liga.calendario.CalendarEvent;
import com.liga.calendario.RegistrableDatesService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;

@Controller
public class HomeController {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    private final SectionAccess sectionAccess;
    private final RegistrableDatesService registrableDatesService;

    public HomeController(SectionAccess sectionAccess, RegistrableDatesService registrableDatesService) {
        this.sectionAccess = sectionAccess;
        this.registrableDatesService = registrableDatesService;
    }

    @GetMapping("/")
    public String home(Model model) {
        model.addAttribute("sections", sectionAccess.enabledSections());

        boolean calendarEnabled = sectionAccess.isFeatureEnabled("calendario");
        model.addAttribute("calendarEnabled", calendarEnabled);
        if (calendarEnabled) {
            addNextDate(model);
        }
        return "home";
    }

    // The hero shows the nearest date people can still sign up for — the
    // same set the sign-up form offers (RegistrableDatesService), so its
    // "Anotarme" button always lands on a date the form accepts.
    private void addNextDate(Model model) {
        Map<LocalDate, CalendarEvent> registrable = registrableDatesService.registrableEventsByDate();
        registrable.keySet().stream().min(LocalDate::compareTo).ifPresent(date -> {
            CalendarEvent event = registrable.get(date);
            model.addAttribute("nextDate", registrableDatesService.toDateOption(date));
            model.addAttribute("nextEvent", event);
            if (!event.isAllDay() && event.getStart() != null) {
                model.addAttribute("nextTime", event.getStart().format(TIME_FORMAT));
            }
        });
    }
}
