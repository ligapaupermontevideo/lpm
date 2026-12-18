package com.liga.organizacion;

import com.liga.auth.Role;
import com.liga.auth.SecurityConfig;
import com.liga.calendario.EventSignup;
import com.liga.calendario.EventSignupStore;
import com.liga.calendario.RegistrableDatesService;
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
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * The organizers' panel at {@value #PATH}: every sign-up from today on,
 * grouped by date, with the league deck reserved for each player, and a
 * button to cancel anyone's sign-up (which also frees their deck). This is
 * how guests' cancellations get done, since guests can't cancel themselves.
 * <p>
 * Only for {@link Role#ORGANIZADOR} and up: {@link SecurityConfig} turns
 * everyone else away before this controller runs. Organizers aren't held to
 * the 18:00 cutoff players are.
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

    /** One date in the panel, its sign-ups in the order they came in. */
    public record DateGroup(LocalDate date, String dateLabel, String eventTitle, List<Row> signups, long decksReserved) {
    }

    /**
     * One player signed up for a date: {@code contact} is the cédula for
     * guests and the email for Google accounts; {@code deckName} is null when
     * they bring their own.
     */
    public record Row(String playerKey, String fullName, String contact, boolean googleAccount, String deckName,
                      LocalDateTime signedUpAt) {
    }

    @GetMapping(PATH)
    public String panel(Model model) {
        LocalDate today = LocalDate.now(clock);
        Map<LocalDate, List<EventSignup>> byDate = signupStore.all().stream()
                .filter(signup -> !signup.date().isBefore(today))
                .sorted(Comparator.comparing(EventSignup::createdAt))
                .collect(Collectors.groupingBy(EventSignup::date, TreeMap::new, Collectors.toList()));

        List<DateGroup> dates = byDate.entrySet().stream()
                .map(entry -> toGroup(entry.getKey(), entry.getValue()))
                .toList();
        model.addAttribute("dates", dates);
        return "organizacion";
    }

    @PostMapping(PATH + "/cancelar")
    public String cancel(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
                         @RequestParam String jugador,
                         RedirectAttributes redirectAttributes) {
        String dateLabel = registrableDatesService.toDateOption(fecha).label();
        Optional<EventSignup> signup = signupStore.forPlayer(jugador).stream()
                .filter(found -> found.date().equals(fecha))
                .findFirst();
        if (signup.isEmpty() || !signupStore.cancel(jugador, fecha)) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Esa inscripcion del " + dateLabel + " ya no existe.");
            return "redirect:" + PATH;
        }
        Optional<DeckReservation> freedDeck = reservationStore.cancel(jugador, fecha);

        redirectAttributes.addFlashAttribute("cancelledName", signup.get().fullName());
        redirectAttributes.addFlashAttribute("cancelledDate", dateLabel);
        freedDeck.ifPresent(reservation -> redirectAttributes.addFlashAttribute("freedDeck", reservation.deckName()));
        return "redirect:" + PATH;
    }

    private DateGroup toGroup(LocalDate date, List<EventSignup> signups) {
        List<Row> rows = signups.stream()
                .map(signup -> new Row(signup.playerKey(), signup.fullName(),
                        signup.cedula() != null ? signup.cedula() : signup.email(),
                        signup.googleId() != null,
                        reservationStore.forPlayerOn(signup.playerKey(), date)
                                .map(DeckReservation::deckName).orElse(null),
                        signup.createdAt()))
                .toList();
        long decksReserved = rows.stream().filter(row -> row.deckName() != null).count();
        return new DateGroup(date, registrableDatesService.toDateOption(date).label(),
                signups.get(0).eventTitle(), rows, decksReserved);
    }
}
