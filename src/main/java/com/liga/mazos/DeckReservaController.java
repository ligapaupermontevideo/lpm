package com.liga.mazos;

import com.liga.calendario.CalendarEvent;
import com.liga.calendario.EventSignup;
import com.liga.calendario.EventSignupStore;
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
import java.util.Set;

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
    public String deckList(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha, Model model,
                           @AuthenticationPrincipal OidcUser user) {
        sectionAccess.requireEnabled("/calendario");

        String nombre;
        String cedula;
        if (user != null) {
            nombre = Player.of(user).fullName();
            cedula = null;
        } else {
            nombre = (String) model.getAttribute("signupNombre");
            cedula = (String) model.getAttribute("signupCedula");
            if (nombre == null || cedula == null) {
                return redirectToSignupForm(fecha);
            }
        }

        CalendarEvent event = registrableDatesService.registrableEventsByDate().get(fecha);
        if (event == null || event.isNoDecks()) {
            return redirectToSignupForm(fecha);
        }

        Set<String> reservedDeckIds = reservationStore.reservedDeckIdsByDate().getOrDefault(fecha, Set.of());

        model.addAttribute("fecha", fecha);
        model.addAttribute("fechaLabel", registrableDatesService.toDateOption(fecha).label());
        model.addAttribute("nombre", nombre);
        model.addAttribute("cedula", cedula);
        model.addAttribute("decks", deckService.getDecks());
        model.addAttribute("reservedDeckIds", reservedDeckIds);
        return "anotarse-deck-reservar";
    }

    @PostMapping("/calendario/anotarse/deck/reservar")
    public String reserveDeck(@RequestParam(required = false) String nombre,
                               @RequestParam(required = false) String cedula,
                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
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
                return redirectToSignupForm(fecha);
            }
            player = Player.guest(fullName, CedulaValidator.normalize(cedula));
        }

        CalendarEvent event = registrableDatesService.registrableEventsByDate().get(fecha);
        if (event == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Esa fecha ya no esta disponible.");
            return redirectToSignupForm(fecha);
        }

        if (event.isNoDecks()) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Para esta fecha no se pueden reservar decks de la liga, tenes que llevar el tuyo.");
            return redirectToSignupForm(fecha);
        }

        if (signupStore.isSignedUp(player.key(), fecha)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Ya estas anotado para esa fecha.");
            return redirectToSignupForm(fecha);
        }

        Deck deck = deckService.getDecks().stream().filter(d -> d.id().equals(deckId)).findFirst().orElse(null);
        if (deck == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Ese deck ya no esta disponible.");
            return redirectToDeckList(player, fecha, redirectAttributes);
        }

        DeckReservation reservation = DeckReservation.of(player, deck, fecha, LocalDateTime.now(clock));

        DeckReservationStore.ReserveResult result = reservationStore.reserve(reservation);
        switch (result) {
            case PERSON_ALREADY_RESERVED -> {
                redirectAttributes.addFlashAttribute("errorMessage", "Ya tenes una reserva para esa fecha.");
                return redirectToDeckList(player, fecha, redirectAttributes);
            }
            case DECK_ALREADY_TAKEN -> {
                redirectAttributes.addFlashAttribute("errorMessage", "Ese deck ya fue reservado para esa fecha. Elegi otro.");
                return redirectToDeckList(player, fecha, redirectAttributes);
            }
            case OK -> {
                // The sign-up itself is only recorded now, once the deck is
                // actually secured — see AnotarseController#signUp for why.
                signupStore.signUp(EventSignup.of(player, fecha, event.getDisplayTitle(), LocalDateTime.now(clock)));
                redirectAttributes.addFlashAttribute("confirmedDate", registrableDatesService.toDateOption(fecha).label());
                redirectAttributes.addFlashAttribute("confirmedDeck", deck.name());
                if (whatsAppLinkBuilder.isEnabled()) {
                    redirectAttributes.addFlashAttribute("whatsappUrl",
                            whatsAppLinkBuilder.confirmationUrl(event, player, deck.name()));
                }
            }
        }
        return redirectToSignupForm(fecha);
    }

    private String redirectToSignupForm(LocalDate fecha) {
        return "redirect:/calendario/anotarse?fecha=" + fecha;
    }

    // Same as AnotarseController's: only a guest's details ride along, a
    // signed-in player's come from their session.
    private String redirectToDeckList(Player player, LocalDate fecha, RedirectAttributes redirectAttributes) {
        if (!player.isGoogleAccount()) {
            redirectAttributes.addFlashAttribute("signupNombre", player.fullName());
            redirectAttributes.addFlashAttribute("signupCedula", player.cedula());
        }
        return "redirect:/calendario/anotarse/deck/reservar?fecha=" + fecha;
    }
}
