package com.liga.auth;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;

import java.io.IOException;
import java.util.function.Consumer;

/**
 * After Google signs the visitor in, sends them back to the page they
 * clicked "Entrar" on, as remembered by {@link LoginController}. Without
 * one (e.g. the Google round trip was started some other way) it falls
 * back to Spring's usual behavior: the page that required login, if any,
 * otherwise the home page.
 */
class ReturnToSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {

    private final Consumer<OidcUser> onSignIn;

    /** {@code onSignIn} hears about every Google sign-in, e.g. to record it in users.json. */
    ReturnToSuccessHandler(Consumer<OidcUser> onSignIn) {
        this.onSignIn = onSignIn;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws ServletException, IOException {
        if (authentication.getPrincipal() instanceof OidcUser user) {
            onSignIn.accept(user);
        }
        HttpSession session = request.getSession(false);
        Object returnTo = session == null ? null : session.getAttribute(ReturnTo.SESSION_ATTRIBUTE);
        if (returnTo instanceof String path) {
            session.removeAttribute(ReturnTo.SESSION_ATTRIBUTE);
            clearAuthenticationAttributes(request);
            getRedirectStrategy().sendRedirect(request, response, ReturnTo.safe(path));
            return;
        }
        super.onAuthenticationSuccess(request, response, authentication);
    }
}
