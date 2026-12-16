package com.liga.auth;

import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * {@code /entrar?volver=<page>}: the header's "Entrar" link. Remembers which
 * page the visitor was on (see {@link ReturnTo}) and sends the browser
 * straight to Google's sign-in, with no login page of our own in between.
 * With sign-in turned off (no Google client id) it just goes home.
 */
@Controller
public class LoginController {

    static final String LOGIN_PATH = "/entrar";

    private final ObjectProvider<ClientRegistrationRepository> registrations;

    public LoginController(ObjectProvider<ClientRegistrationRepository> registrations) {
        this.registrations = registrations;
    }

    @GetMapping(LOGIN_PATH)
    public String entrar(@RequestParam(required = false) String volver, HttpSession session) {
        if (registrations.getIfAvailable() == null) {
            return "redirect:/";
        }
        session.setAttribute(ReturnTo.SESSION_ATTRIBUTE, ReturnTo.safe(volver));
        return "redirect:/oauth2/authorization/" + SecurityConfig.GOOGLE;
    }
}
