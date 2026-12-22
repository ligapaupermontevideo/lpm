package com.liga.mazos;

import com.liga.calendario.EventSignup;
import com.liga.calendario.EventSignupStore;
import com.liga.calendario.LeagueEvent;
import com.liga.calendario.RegistrableDatesService;
import com.liga.calendario.WhatsAppLinkBuilder;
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

/**
 * The actual "reserva de deck" page at
 * {@code /calendario/anotarse/deck/reservar}: shown only after choosing to
 * reserve on {@link com.liga.calendario.AnotarseController}'s form,
 * so it never re-asks nombre/cedula/fecha. The sign-up itself is only
 * recorded once a deck is actually secured here — see
 * AnotarseController#signUp for why.
 * <p>
 * Same two modes as the sign-up form (see {@link Player}): a guest's name
 * and cédula arrive from that form, a signed-in player's identity comes
 * from their Google session.
 */
@Controller
public class DeckReservaController {

    private final SectionAccess sectionAccess;
    private final Clock clock;
    private final EventSignupStore signupStore;
    private final DeckReservationStore reservationStore;
    private final MoxfieldDeckService deckService;
    private final RegistrableDatesService registrableDatesService;
    private final WhatsAppLinkBuilder whatsAppLinkBuilder;

    public DeckReservaController(SectionAccess sectionAccess, Clock clock, EventSignupStore signupStore,
                                  DeckReservationStore reservationStore, MoxfieldDeckService deckService,
                                  RegistrableDatesService registrableDatesService, WhatsAppLinkBuilder whatsAppLinkBuilder) {
        this.sectionAccess = sectionAccess;
        this.clock = clock;
        this.signupStore = signupStore;
        this.reservationStore = reservationStore;
        this.deckService = deckService;
        this.registrableDatesService = registrableDatesService;
        this.whatsAppLinkBuilder = whatsAppLinkBuilder;
    }

    @GetMapping("/calendario/anotarse/deck/reservar")
    public String deckList(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
                           @RequestParam(required = false) String evento, Model model,
                           @AuthenticationPrincipal OidcUser user) {
        sectionAccess.requireEnabled("/calendario");

        Player player;
        if (user != null) {
            player = Player.of(user);
        } else {
            String nombre = (String) model.getAttribute("signupNombre");
            String cedula = (String) model.getAttribute("signupCedula");
            if (nombre == null || cedula == null) {
                return redirectToSignupForm(LeagueEvent.query(fecha, evento));
            }
            player = Player.guest(nombre, cedula);
        }

        LeagueEvent event = registrableDatesService.schedule().findOpen(fecha, evento).orElse(null);
        if (event == null || event.event().isNoDecks()) {
            return redirectToSignupForm(LeagueEvent.query(fecha, evento));
        }

        model.addAttribute("fecha", event.date());
        model.addAttribute("evento", event.id());
        model.addAttribute("signupFormUrl", "/calendario/anotarse" + event.query());
        model.addAttribute("fechaLabel", registrableDatesService.toEventOption(event).label());
        model.addAttribute("nombre", player.fullName());
        model.addAttribute("cedula", player.cedula());
        model.addAttribute("decks", deckService.getDecks());
        model.addAttribute("reservedDeckIds", reservationStore.reservedDeckIds(event.date()));
        return "anotarse-deck-reservar";
    }

    @PostMapping("/calendario/anotarse/deck/reservar")
    public String reserveDeck(@RequestParam(required = false) String nombre,
                               @RequestParam(required = false) String cedula,
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
                               @RequestParam(required = false) String evento,
                               @RequestParam String deckId,
                               RedirectAttributes redirectAttributes,
                               @AuthenticationPrincipal OidcUser user) {
        sectionAccess.requireEnabled("/calendario");

        Player player;
        if (user != null) {
            player = Player.of(user);
        } else {
            String fullName = nombre == null ? "" : nombre.trim();
            if (fullName.isEmpty() || !CedulaValidator.isValid(cedula)) {
                redirectAttributes.addFlashAttribute("errorMessage", "Volve a anotarte, tus datos no son validos.");
                return redirectToSignupForm(LeagueEvent.query(fecha, evento));
            }
            player = Player.guest(fullName, CedulaValidator.normalize(cedula));
        }

        LeagueEvent event = registrableDatesService.schedule().findOpen(fecha, evento).orElse(null);
        if (event == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Esa fecha ya no esta disponible.");
            return redirectToSignupForm(LeagueEvent.query(fecha, evento));
        }

        if (event.event().isNoDecks()) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Para esta fecha no se pueden reservar mazos de la liga, tenes que llevar el tuyo.");
            return redirectToSignupForm(LeagueEvent.query(fecha, evento));
        }

        if (signupStore.isSignedUp(player.key(), event)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Ya estas anotado para esa fecha.");
            return redirectToSignupForm(LeagueEvent.query(fecha, evento));
        }

        Deck deck = deckService.getDecks().stream().filter(d -> d.id().equals(deckId)).findFirst().orElse(null);
        if (deck == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Ese mazo ya no esta disponible.");
            return redirectToDeckList(player, event, redirectAttributes);
        }

        DeckReservation reservation = DeckReservation.of(player, deck, event, LocalDateTime.now(clock));

        DeckReservationStore.ReserveResult result = reservationStore.reserve(reservation);
        switch (result) {
            case PERSON_ALREADY_RESERVED -> {
                redirectAttributes.addFlashAttribute("errorMessage", "Ya tenes una reserva para esa fecha.");
                return redirectToDeckList(player, event, redirectAttributes);
            }
            case DECK_ALREADY_TAKEN -> {
                redirectAttributes.addFlashAttribute("errorMessage", "Ese mazo ya fue reservado para esa fecha. Elegi otro.");
                return redirectToDeckList(player, event, redirectAttributes);
            }
            case OK -> {
                // The sign-up itself is only recorded now, once the deck is
                // actually secured — see AnotarseController#signUp for why.
                signupStore.signUp(EventSignup.of(player, event, LocalDateTime.now(clock)), event);
                redirectAttributes.addFlashAttribute("confirmedDate", registrableDatesService.toEventOption(event).label());
                redirectAttributes.addFlashAttribute("confirmedDeck", deck.name());
                if (whatsAppLinkBuilder.isEnabled()) {
                    redirectAttributes.addFlashAttribute("whatsappUrl",
                            whatsAppLinkBuilder.confirmationUrl(event.event(), player, deck.name()));
                }
            }
        }
        return redirectToSignupForm(LeagueEvent.query(fecha, evento));
    }

    private String redirectToSignupForm(String query) {
        return "redirect:/calendario/anotarse" + query;
    }

    // Same as AnotarseController's: only a guest's details ride along, a
    // signed-in player's come from their session.
    private String redirectToDeckList(Player player, LeagueEvent event, RedirectAttributes redirectAttributes) {
        if (!player.isGoogleAccount()) {
            redirectAttributes.addFlashAttribute("signupNombre", player.fullName());
            redirectAttributes.addFlashAttribute("signupCedula", player.cedula());
        }
        return "redirect:/calendario/anotarse/deck/reservar" + event.query();
    }
}
