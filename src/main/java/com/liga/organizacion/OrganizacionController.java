package com.liga.organizacion;

import com.liga.auth.Role;
import com.liga.auth.SecurityConfig;
import com.liga.calendario.EventSignup;
import com.liga.calendario.EventSignupStore;
import com.liga.calendario.RegistrableDatesService;
import com.liga.calendario.SignupGroup;
import com.liga.mazos.DeckReservation;
import com.liga.mazos.DeckReservationStore;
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
import java.util.Objects;
import java.util.Optional;

/**
 * The organizers' panel at {@value #PATH}: every sign-up from today on,
 * grouped by event, with the league deck reserved for each player, and a
 * button to cancel anyone's sign-up (which also frees their deck). This is
 * how guests' cancellations get done, since guests can't cancel themselves.
 * <p>
 * Only for {@link Role#ORGANIZADOR} and up: {@link SecurityConfig} turns
 * everyone else away before this controller runs. Organizers aren't held to
 * the cutoff players are.
 * <p>
 * Replaces the old shared-token page at /prestamo-mazos/reservas.
 */
@Controller
public class OrganizacionController {

    static final String PATH = "/organizacion";

    private final Clock clock;
    private final EventSignupStore signupStore;
    private final DeckReservationStore reservationStore;
    private final RegistrableDatesService registrableDatesService;

    public OrganizacionController(Clock clock, EventSignupStore signupStore, DeckReservationStore reservationStore,
                                  RegistrableDatesService registrableDatesService) {
        this.clock = clock;
        this.signupStore = signupStore;
        this.reservationStore = reservationStore;
        this.registrableDatesService = registrableDatesService;
    }

    /**
     * One event in the panel, its sign-ups in the order they came in, and
     * the league decks to bring to it.
     */
    public record DateGroup(LocalDate date, String dateLabel, String place, String eventTitle, List<Row> signups,
                            List<String> decksToBring) {
    }

    /**
     * One player signed up for an event: {@code contact} is the cédula for
     * guests and the email for Google accounts; {@code deckName} is null when
     * they bring their own.
     */
    public record Row(String playerKey, String fullName, String contact, boolean googleAccount, String deckName,
                      String eventId, LocalDateTime signedUpAt) {
    }

    @GetMapping(PATH)
    public String panel(Model model) {
        LocalDate today = LocalDate.now(clock);
        List<EventSignup> upcoming = signupStore.all().stream()
                .filter(signup -> !signup.date().isBefore(today))
                .toList();
        List<DateGroup> dates = upcoming.isEmpty() ? List.of()
                : registrableDatesService.schedule().group(upcoming).stream().map(this::toGroup).toList();
        model.addAttribute("dates", dates);
        return "organizacion";
    }

    @PostMapping(PATH + "/cancelar")
    public String cancel(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
                         @RequestParam(required = false) String evento,
                         @RequestParam String jugador,
                         RedirectAttributes redirectAttributes) {
        String eventId = evento == null || evento.isBlank() ? null : evento;
        Optional<EventSignup> signup = signupStore.cancel(jugador, fecha, eventId);
        if (signup.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Esa inscripcion del "
                    + registrableDatesService.toDateOption(fecha).label() + " ya no existe.");
            return "redirect:" + PATH;
        }
        Optional<DeckReservation> freedDeck = reservationStore.cancel(jugador, fecha, eventId);

        redirectAttributes.addFlashAttribute("cancelledName", signup.get().fullName());
        redirectAttributes.addFlashAttribute("cancelledDate", registrableDatesService.toLabel(signup.get()));
        freedDeck.ifPresent(reservation -> redirectAttributes.addFlashAttribute("freedDeck", reservation.deckName()));
        return "redirect:" + PATH;
    }

    private DateGroup toGroup(SignupGroup group) {
        List<Row> rows = group.signups().stream().map(this::toRow).toList();
        List<String> decksToBring = rows.stream().map(Row::deckName).filter(Objects::nonNull).sorted().toList();
        return new DateGroup(group.date(), registrableDatesService.toDateOption(group.date()).label(),
                group.placeLabel(), group.signups().get(0).eventTitle(), rows, decksToBring);
    }

    private Row toRow(EventSignup signup) {
        Optional<DeckReservation> deck = reservationStore.find(signup.playerKey(), signup.date(), signup.eventId());
        return new Row(signup.playerKey(), signup.fullName(),
                signup.cedula() != null ? signup.cedula() : signup.email(),
                signup.googleId() != null,
                deck.map(DeckReservation::deckName).orElse(null),
                signup.eventId(), signup.createdAt());
    }
}
