package com.liga.auth;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Feeds the header's account corner (see {@code fragments/layout.html}) on
 * every page: whether sign-in is available at all, who is signed in, and
 * the current page, so "Entrar" can bring the visitor back to it.
 */
@ControllerAdvice
public class AccountAdvice {

    private final ObjectProvider<ClientRegistrationRepository> registrations;

    public AccountAdvice(ObjectProvider<ClientRegistrationRepository> registrations) {
        this.registrations = registrations;
    }

    @ModelAttribute("loginEnabled")
    public boolean loginEnabled() {
        return registrations.getIfAvailable() != null;
    }

    /** The signed-in visitor, or null when nobody is. */
    @ModelAttribute("currentUser")
    public SiteUser currentUser(@AuthenticationPrincipal OidcUser user) {
        return user == null ? null : SiteUser.from(user);
    }

    /** This page's path and query, e.g. /calendario?year=2026&month=12. */
    @ModelAttribute("loginReturnTo")
    public String loginReturnTo(HttpServletRequest request) {
        String query = request.getQueryString();
        return query == null ? request.getRequestURI() : request.getRequestURI() + "?" + query;
    }
}
