package com.liga.calendario;

import com.liga.shared.CedulaValidator;
import com.liga.shared.Player;
import com.liga.shared.SectionAccess;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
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
 * The sign-up form at {@code /calendario/anotarse}: pick a date (and
 * store, on days with more than one), and either
 * confirm attendance right away ("llevo mi propio mazo") or move on to
 * {@link com.liga.mazos.DeckReservaController} to reserve one of
 * the league's.
 * <p>
 * Two modes (see {@link Player}): a guest types their name and cédula; a
 * visitor signed in with Google types nothing, their name and account come
 * from Google. The template hides the two fields while someone is signed
 * in, and whatever they might still send is ignored then.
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
                              @RequestParam(required = false) String evento, Model model) {
        sectionAccess.requireEnabled("/calendario");

        List<EventOption> options = registrableDatesService.schedule().open().stream()
                .map(registrableDatesService::toEventOption)
                .toList();
        List<EventOption> requested = options.stream()
                .filter(option -> evento != null ? option.eventId().equals(evento) : option.value().equals(fecha))
                .toList();

        model.addAttribute("availableEvents", options);
        model.addAttribute("selectedEvent", requested.size() == 1 ? requested.get(0).eventId() : null);
        // A link to a day played at more than one store (the calendar's)
        // doesn't pick one for them: the form asks.
        model.addAttribute("chooseStore", requested.size() > 1);
        return "anotarse";
    }

    @PostMapping("/calendario/anotarse")
    public String signUp(@RequestParam(required = false) String cedula,
                          @RequestParam(required = false) String nombre,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
                          @RequestParam(required = false) String evento,
                          @RequestParam(defaultValue = "propio") String deckChoice,
                          RedirectAttributes redirectAttributes,
                          @AuthenticationPrincipal OidcUser user) {

        sectionAccess.requireEnabled("/calendario");

        Player player;
        if (user != null) {
            player = Player.of(user);
        } else {
            String fullName = nombre == null ? "" : nombre.trim();
            if (fullName.isEmpty()) {
                redirectAttributes.addFlashAttribute("errorMessage", "Ingresa tu nombre completo.");
                return redirectToSignupForm(LeagueEvent.query(fecha, evento));
            }

            if (!CedulaValidator.isValid(cedula)) {
                redirectAttributes.addFlashAttribute("errorMessage", "La cedula ingresada no es valida.");
                return redirectToSignupForm(LeagueEvent.query(fecha, evento));
            }
            player = Player.guest(fullName, CedulaValidator.normalize(cedula));
        }

        LeagueEvent event = registrableDatesService.schedule().findOpen(fecha, evento).orElse(null);
        if (event == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Esa fecha ya no esta disponible.");
            return redirectToSignupForm(LeagueEvent.query(fecha, evento));
        }

        // The deck question is answered right on the signup form itself (two
        // submit buttons) since nombre/cedula/fecha are already at hand — no
        // need for a separate page just to ask it. Reserving isn't final
        // yet though: the sign-up itself is only recorded once that path
        // actually completes (see DeckReservaController), so picking
        // "reservar" and never finishing it never counts as attending.
        if ("reservar".equals(deckChoice)) {
            if (event.event().isNoDecks()) {
                redirectAttributes.addFlashAttribute("errorMessage",
                        "Para esta fecha no se pueden reservar mazos de la liga, tenes que llevar el tuyo.");
                return redirectToSignupForm(LeagueEvent.query(fecha, evento));
            }
            if (signupStore.isSignedUp(player.key(), event)) {
                redirectAttributes.addFlashAttribute("errorMessage", "Ya estas anotado para esa fecha.");
                return redirectToSignupForm(LeagueEvent.query(fecha, evento));
            }
            return redirectToDeckList(player, event, redirectAttributes);
        }

        EventSignup signup = EventSignup.of(player, event, LocalDateTime.now(clock));
        EventSignupStore.SignUpResult result = signupStore.signUp(signup, event);
        if (result == EventSignupStore.SignUpResult.ALREADY_SIGNED_UP) {
            redirectAttributes.addFlashAttribute("errorMessage", "Ya estas anotado para esa fecha.");
            return redirectToSignupForm(LeagueEvent.query(fecha, evento));
        }

        redirectAttributes.addFlashAttribute("confirmedDate", registrableDatesService.toEventOption(event).label());
        if (whatsAppLinkBuilder.isEnabled()) {
            redirectAttributes.addFlashAttribute("whatsappUrl", whatsAppLinkBuilder.confirmationUrl(event.event(), player, null));
        }
        return redirectToSignupForm(LeagueEvent.query(fecha, evento));
    }

    private String redirectToSignupForm(String query) {
        return "redirect:/calendario/anotarse" + query;
    }

    // A guest's name and cédula ride along as flash attributes so the deck
    // list never asks for them again; a signed-in player's come from their
    // session there instead.
    private String redirectToDeckList(Player player, LeagueEvent event, RedirectAttributes redirectAttributes) {
        if (!player.isGoogleAccount()) {
            redirectAttributes.addFlashAttribute("signupNombre", player.fullName());
            redirectAttributes.addFlashAttribute("signupCedula", player.cedula());
        }
        return "redirect:/calendario/anotarse/deck/reservar" + event.query();
    }
}
