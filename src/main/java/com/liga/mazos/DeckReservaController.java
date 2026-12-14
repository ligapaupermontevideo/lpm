package com.liga.mazos;

import com.liga.calendario.CalendarEvent;
import com.liga.calendario.EventSignup;
import com.liga.calendario.EventSignupStore;
import com.liga.calendario.RegistrableDatesService;
import com.liga.calendario.WhatsAppLinkBuilder;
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
import java.util.Set;

/**
 * The actual "reserva de deck" page at
 * {@code /calendario/anotarse/deck/reservar}: shown only after choosing to
 * reserve on {@link com.liga.calendario.AnotarseController}'s form,
 * so it never re-asks nombre/cedula/fecha. The sign-up itself is only
 * recorded once a deck is actually secured here — see
 * AnotarseController#signUp for why.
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
    public String deckList(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha, Model model) {
        sectionAccess.requireEnabled("/calendario");

        String nombre = (String) model.getAttribute("signupNombre");
        String cedula = (String) model.getAttribute("signupCedula");
        if (nombre == null || cedula == null) {
            return redirectToSignupForm(fecha);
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
    public String reserveDeck(@RequestParam String nombre,
                               @RequestParam String cedula,
                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
                               @RequestParam String deckId,
                               RedirectAttributes redirectAttributes) {
        sectionAccess.requireEnabled("/calendario");

        String fullName = nombre == null ? "" : nombre.trim();
        if (fullName.isEmpty() || !CedulaValidator.isValid(cedula)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Volve a anotarte, tus datos no son validos.");
            return redirectToSignupForm(fecha);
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

        String normalizedCedula = CedulaValidator.normalize(cedula);
        if (signupStore.isSignedUp(normalizedCedula, fecha)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Ya estas anotado para esa fecha.");
            return redirectToSignupForm(fecha);
        }

        Deck deck = deckService.getDecks().stream().filter(d -> d.id().equals(deckId)).findFirst().orElse(null);
        if (deck == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Ese deck ya no esta disponible.");
            return redirectToDeckList(fullName, normalizedCedula, fecha, redirectAttributes);
        }

        DeckReservation reservation = new DeckReservation(
                normalizedCedula, fullName, deck.id(), deck.name(), fecha, LocalDateTime.now(clock));

        DeckReservationStore.ReserveResult result = reservationStore.reserve(reservation);
        switch (result) {
            case PERSON_ALREADY_RESERVED -> {
                redirectAttributes.addFlashAttribute("errorMessage", "Ya tenes una reserva para esa fecha.");
                return redirectToDeckList(fullName, normalizedCedula, fecha, redirectAttributes);
            }
            case DECK_ALREADY_TAKEN -> {
                redirectAttributes.addFlashAttribute("errorMessage", "Ese deck ya fue reservado para esa fecha. Elegi otro.");
                return redirectToDeckList(fullName, normalizedCedula, fecha, redirectAttributes);
            }
            case OK -> {
                // The sign-up itself is only recorded now, once the deck is
                // actually secured — see AnotarseController#signUp for why.
                signupStore.signUp(new EventSignup(normalizedCedula, fullName, fecha, event.getDisplayTitle(), LocalDateTime.now(clock)));
                redirectAttributes.addFlashAttribute("confirmedDate", registrableDatesService.toDateOption(fecha).label());
                redirectAttributes.addFlashAttribute("confirmedDeck", deck.name());
                if (whatsAppLinkBuilder.isEnabled()) {
                    redirectAttributes.addFlashAttribute("whatsappUrl",
                            whatsAppLinkBuilder.confirmationUrl(event, fullName, normalizedCedula, deck.name()));
                }
            }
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
