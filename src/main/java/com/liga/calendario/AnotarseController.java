package com.liga.calendario;

import com.liga.shared.CedulaValidator;
import com.liga.shared.SectionAccess;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * The sign-up form at {@code /calendario/anotarse}: pick a date, and either
 * confirm attendance right away ("llevo mi propio deck") or move on to
 * {@link com.liga.mazos.DeckReservaController} to reserve one of
 * the league's.
 */
@Controller
public class AnotarseController {

    private final SectionAccess sectionAccess;
    private final Clock clock;
    private final EventSignupStore signupStore;
    private final RegistrableDatesService registrableDatesService;
    private final WhatsAppLinkBuilder whatsAppLinkBuilder;

    public AnotarseController(SectionAccess sectionAccess, Clock clock, EventSignupStore signupStore,
                               RegistrableDatesService registrableDatesService, WhatsAppLinkBuilder whatsAppLinkBuilder) {
        this.sectionAccess = sectionAccess;
        this.clock = clock;
        this.signupStore = signupStore;
        this.registrableDatesService = registrableDatesService;
        this.whatsAppLinkBuilder = whatsAppLinkBuilder;
    }

    @GetMapping("/calendario/anotarse")
    public String signupForm(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
                              Model model) {
        sectionAccess.requireEnabled("/calendario");

        List<DateOption> availableDates = registrableDatesService.registrableEventsByDate().keySet().stream()
                .sorted()
                .map(registrableDatesService::toDateOption)
                .toList();

        model.addAttribute("availableDates", availableDates);
        model.addAttribute("selectedDate", fecha);
        return "anotarse";
    }

    @PostMapping("/calendario/anotarse")
    public String signUp(@RequestParam String cedula,
                          @RequestParam String nombre,
                          @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
                          @RequestParam(defaultValue = "propio") String deckChoice,
                          RedirectAttributes redirectAttributes) {

        sectionAccess.requireEnabled("/calendario");

        String fullName = nombre == null ? "" : nombre.trim();
        if (fullName.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Ingresa tu nombre completo.");
            return redirectToSignupForm(fecha);
        }

        if (!CedulaValidator.isValid(cedula)) {
            redirectAttributes.addFlashAttribute("errorMessage", "La cedula ingresada no es valida.");
            return redirectToSignupForm(fecha);
        }

        CalendarEvent event = registrableDatesService.registrableEventsByDate().get(fecha);
        if (event == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Esa fecha ya no esta disponible.");
            return redirectToSignupForm(fecha);
        }

        String normalizedCedula = CedulaValidator.normalize(cedula);

        // The deck question is answered right on the signup form itself (two
        // submit buttons) since nombre/cedula/fecha are already at hand — no
        // need for a separate page just to ask it. Reserving isn't final
        // yet though: the sign-up itself is only recorded once that path
        // actually completes (see DeckReservaController), so picking
        // "reservar" and never finishing it never counts as attending.
        if ("reservar".equals(deckChoice)) {
            if (event.isNoDecks()) {
                redirectAttributes.addFlashAttribute("errorMessage",
                        "Para esta fecha no se pueden reservar decks de la liga, tenes que llevar el tuyo.");
                return redirectToSignupForm(fecha);
            }
            if (signupStore.isSignedUp(normalizedCedula, fecha)) {
                redirectAttributes.addFlashAttribute("errorMessage", "Ya estas anotado para esa fecha.");
                return redirectToSignupForm(fecha);
            }
            return redirectToDeckList(fullName, normalizedCedula, fecha, redirectAttributes);
        }

        EventSignup signup = new EventSignup(normalizedCedula, fullName, fecha, event.getDisplayTitle(), LocalDateTime.now(clock));
        EventSignupStore.SignUpResult result = signupStore.signUp(signup);
        if (result == EventSignupStore.SignUpResult.ALREADY_SIGNED_UP) {
            redirectAttributes.addFlashAttribute("errorMessage", "Ya estas anotado para esa fecha.");
            return redirectToSignupForm(fecha);
        }

        redirectAttributes.addFlashAttribute("confirmedDate", registrableDatesService.toDateOption(fecha).label());
        if (whatsAppLinkBuilder.isEnabled()) {
            redirectAttributes.addFlashAttribute("whatsappUrl", whatsAppLinkBuilder.confirmationUrl(event, fullName, normalizedCedula, null));
        }
        return redirectToSignupForm(fecha);
    }

    private String redirectToSignupForm(LocalDate fecha) {
        return "redirect:/calendario/anotarse?fecha=" + fecha;
    }

    private String redirectToDeckList(String nombre, String cedula, LocalDate fecha, RedirectAttributes redirectAttributes) {
        redirectAttributes.addFlashAttribute("signupNombre", nombre);
        redirectAttributes.addFlashAttribute("signupCedula", cedula);
        return "redirect:/calendario/anotarse/deck/reservar?fecha=" + fecha;
    }
}
