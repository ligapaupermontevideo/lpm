package com.liga.shared;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * The privacy policy and terms of service. Google's OAuth consent screen
 * asks for both before the sign-in app can be published, and they're
 * linked from every page's footer. Always on — not sections, so no
 * {@link SectionAccess} switch — and not in the navigation bar.
 * <p>
 * Both pages tell visitors how to reach the organizers: the league's
 * WhatsApp number, plus an email address when {@code liga.contact.email}
 * is set.
 */
@Controller
public class LegalController {

    private final String whatsappUrl;
    private final String contactEmail;

    public LegalController(@Value("${liga.whatsapp.number}") String whatsappNumber,
                           @Value("${liga.contact.email:}") String contactEmail) {
        this.whatsappUrl = "https://wa.me/" + whatsappNumber;
        this.contactEmail = contactEmail.isBlank() ? null : contactEmail.strip();
    }

    @GetMapping("/privacidad")
    public String privacidad(Model model) {
        addContact(model);
        return "privacidad";
    }

    @GetMapping("/condiciones")
    public String condiciones(Model model) {
        addContact(model);
        return "condiciones";
    }

    private void addContact(Model model) {
        model.addAttribute("contactWhatsappUrl", whatsappUrl);
        model.addAttribute("contactEmail", contactEmail);
    }
}
