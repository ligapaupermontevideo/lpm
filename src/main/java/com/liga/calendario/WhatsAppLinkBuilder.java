package com.liga.calendario;

import com.liga.shared.Player;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;

/**
 * Builds the pre-filled WhatsApp link a sign-up confirmation sends people
 * to, shared by the "anotarse" and deck-reservation flows so both report a
 * sign-up the same way.
 * <p>
 * Gated by {@code liga.whatsapp.enabled} (see {@link #isEnabled()}),
 * separate from the shopping cart's own WhatsApp checkout
 * ({@code com.liga.cart.CartController}), which isn't affected by this
 * flag. Turned off by default so the feature can be re-enabled later with
 * just a config change, without reintroducing any code.
 */
@Component
public class WhatsAppLinkBuilder {

    private static final DateTimeFormatter WHATSAPP_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final String whatsappNumber;
    private final boolean enabled;

    public WhatsAppLinkBuilder(@Value("${liga.whatsapp.number}") String whatsappNumber,
                                @Value("${liga.whatsapp.enabled:false}") boolean enabled) {
        this.whatsappNumber = whatsappNumber;
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    // deckName is null when the person is bringing their own deck instead
    // of reserving one of the league's.
    public String confirmationUrl(CalendarEvent event, String fullName, String cedula, String deckName) {
        return confirmationUrl(event, fullName, "Cedula", cedula, deckName);
    }

    /** Same, for either mode: someone signed in with Google sends their email instead of a cédula. */
    public String confirmationUrl(CalendarEvent event, Player player, String deckName) {
        return player.isGoogleAccount()
                ? confirmationUrl(event, player.fullName(), "Email", player.email(), deckName)
                : confirmationUrl(event, player.fullName(), player.cedula(), deckName);
    }

    private String confirmationUrl(CalendarEvent event, String fullName, String idLabel, String id, String deckName) {
        String deckLine = deckName != null ? "- Mazo: " + deckName : "- Lleva su propio mazo";
        String message = """
                Hola! Me anoto para jugar esta fecha de la liga:
                - Nombre: %s
                - %s: %s
                - Fecha: %s (%s)
                %s"""
                .formatted(fullName, idLabel, id, event.getStartDate().format(WHATSAPP_DATE),
                        event.getVenue() == null ? event.getDisplayTitle() : event.getDisplayTitle() + ", " + event.getVenue(),
                        deckLine);

        String encoded = URLEncoder.encode(message, StandardCharsets.UTF_8);
        return "https://wa.me/" + whatsappNumber + "?text=" + encoded;
    }
}
