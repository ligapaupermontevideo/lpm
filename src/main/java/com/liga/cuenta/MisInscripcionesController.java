package com.liga.cuenta;

import com.liga.calendario.EventSignup;
import com.liga.calendario.EventSignupStore;
import com.liga.calendario.RegistrableDatesService;
import com.liga.mazos.DeckReservation;
import com.liga.mazos.DeckReservationStore;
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
import java.util.List;
import java.util.Optional;

/**
 * "Mis inscripciones" at {@value #PATH}: a player signed in with Google sees
 * their upcoming sign-ups (and the league deck reserved for each, if any)
 * and can cancel them.
 * <p>
 * Only for Google accounts. A guest's sign-up is tied to a cédula, which
 * isn't secret, so the site can't tell a guest from anyone else who knows
 * it: guests aren't offered this at all and cancel through the organizers.
 * Without a signed-in player, both the page and the cancel action send the
 * visitor to sign in (or home, if sign-in is off) and change nothing.
 * <p>
 * Cancelling has the same time limit as signing up (18:00 on the day, see
 * {@link RegistrableDatesService#isBeforeCutoff}) and also cancels that
 * date's deck reservation, which frees the deck for someone else.
 */
@Controller
public class MisInscripcionesController {

    static final String PATH = "/mis-inscripciones";

    private final SectionAccess sectionAccess;
    private final Clock clock;
    private final EventSignupStore signupStore;
    private final DeckReservationStore reservationStore;
    private final RegistrableDatesService registrableDatesService;

    public MisInscripcionesController(SectionAccess sectionAccess, Clock clock, EventSignupStore signupStore,
                                      DeckReservationStore reservationStore,
                                      RegistrableDatesService registrableDatesService) {
        this.sectionAccess = sectionAccess;
        this.clock = clock;
        this.signupStore = signupStore;
        this.reservationStore = reservationStore;
        this.registrableDatesService = registrableDatesService;
    }

    /** One upcoming sign-up as the page shows it; {@code deckName} is null when bringing their own. */
    public record MySignup(LocalDate date, String dateLabel, String eventTitle, String deckName, boolean cancellable) {
    }

    @GetMapping(PATH)
    public String misInscripciones(Model model, @AuthenticationPrincipal OidcUser user) {
        sectionAccess.requireEnabled("/calendario");
        if (user == null) {
            return redirectToSignIn();
        }

        String playerKey = Player.of(user).key();
        LocalDate today = LocalDate.now(clock);
        List<MySignup> upcoming = signupStore.forPlayer(playerKey).stream()
                .filter(signup -> !signup.date().isBefore(today))
                .map(signup -> toView(playerKey, signup))
                .toList();

        model.addAttribute("signups", upcoming);
        return "mis-inscripciones";
    }

    @PostMapping(PATH + "/cancelar")
    public String cancel(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
                         RedirectAttributes redirectAttributes,
                         @AuthenticationPrincipal OidcUser user) {
        sectionAccess.requireEnabled("/calendario");
        if (user == null) {
            return redirectToSignIn();
        }

        String dateLabel = registrableDatesService.toDateOption(fecha).label();
        if (!registrableDatesService.isBeforeCutoff(fecha)) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "La inscripcion del " + dateLabel + " ya no se puede cancelar desde el sitio. "
                            + "Avisale a los organizadores.");
            return "redirect:" + PATH;
        }

        String playerKey = Player.of(user).key();
        if (!signupStore.cancel(playerKey, fecha)) {
            redirectAttributes.addFlashAttribute("errorMessage", "No tenes una inscripcion para el " + dateLabel + ".");
            return "redirect:" + PATH;
        }
        Optional<DeckReservation> freedDeck = reservationStore.cancel(playerKey, fecha);

        redirectAttributes.addFlashAttribute("cancelledDate", dateLabel);
        freedDeck.ifPresent(reservation -> redirectAttributes.addFlashAttribute("freedDeck", reservation.deckName()));
        return "redirect:" + PATH;
    }

    private MySignup toView(String playerKey, EventSignup signup) {
        String deckName = reservationStore.forPlayerOn(playerKey, signup.date())
                .map(DeckReservation::deckName)
                .orElse(null);
        return new MySignup(signup.date(), registrableDatesService.toDateOption(signup.date()).label(),
                signup.eventTitle(), deckName, registrableDatesService.isBeforeCutoff(signup.date()));
    }

    // LoginController sends the visitor to Google and back here, or home
    // when sign-in is off.
    private static String redirectToSignIn() {
        return "redirect:/entrar?volver=" + PATH;
    }
}
