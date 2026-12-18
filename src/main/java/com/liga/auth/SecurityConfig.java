package com.liga.auth;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.web.SecurityFilterChain;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.config.annotation.ObjectPostProcessor;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.access.ExceptionTranslationFilter;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;

/**
 * Sign-in with Google. Visitors can log in with their Google account (the
 * site never sees their password: Google handles it and only shares the
 * name, email and picture), but logging in is optional: every page stays
 * public, exactly as before.
 * <p>
 * Sign-in is only switched on when {@code liga.auth.google.client-id} is
 * set (env var {@code GOOGLE_CLIENT_ID}). Without it there's no
 * {@link ClientRegistrationRepository}, no OAuth2 login, and the header
 * hides its "Entrar" button, so the app still runs (tests, local dev, a
 * host not configured yet) without Google credentials.
 * <p>
 * The flow: the header's "Entrar" links to {@code /entrar?volver=<page>}
 * ({@link LoginController}), which remembers the page and sends the
 * browser to Google; once Google sends it back, {@link ReturnToSuccessHandler}
 * returns the visitor to that page. "Salir" is a POST to {@code /salir}.
 * Signed-in visitors stay signed in for 30 days from their last visit, even
 * across restarts ({@link GoogleRememberMeServices}).
 * <p>
 * Roles ({@link Role}, worked out by {@link Roles}): every page is public
 * except the organizers' panel ({@link #ORGANIZER_PAGES}) and the site
 * administration ({@link #ADMIN_PAGES}).
 * <p>
 * Turning on Spring Security also turns on CSRF protection for every POST
 * form. Forms written with {@code th:action} get the hidden token added by
 * Thymeleaf automatically; {@code /internal/**} is exempt because it's
 * called by a GitHub Action, not a browser, and checks its own token.
 * <p>
 * Spring Security also marks every page "no-cache, no-store" (right, now
 * that a page can show who's signed in) but leaves alone a response that
 * already has its own Cache-Control, so the static files keep the year-long
 * cache set in application.properties (checked in SignInTest).
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    static final String GOOGLE = "google";

    /** The organizers' panel: {@link Role#ORGANIZADOR} and up. */
    public static final String ORGANIZER_PAGES = "/organizacion/**";

    /** Site administration (roles): {@link Role#ADMINISTRADOR} only. */
    public static final String ADMIN_PAGES = "/admin/**";

    /** Where a failed or cancelled Google sign-in lands: back home, logged out. */
    static final String LOGIN_FAILURE_URL = "/?ingreso=fallido";

    @Bean
    @ConditionalOnExpression("!'${liga.auth.google.client-id:}'.isBlank()")
    ClientRegistrationRepository clientRegistrationRepository(
            @Value("${liga.auth.google.client-id}") String clientId,
            @Value("${liga.auth.google.client-secret:}") String clientSecret) {
        return new InMemoryClientRegistrationRepository(
                CommonOAuth2Provider.GOOGLE.getBuilder(GOOGLE)
                        .clientId(clientId)
                        .clientSecret(clientSecret)
                        .build());
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http,
                                            ObjectProvider<ClientRegistrationRepository> registrations,
                                            @Value("${liga.auth.google.client-secret:}") String clientSecret,
                                            Clock clock, Roles roles, AccountStore accounts) throws Exception {
        http.authorizeHttpRequests(requests -> requests
                        // Role-only pages (see Role). Everything else stays public.
                        .requestMatchers(ORGANIZER_PAGES).access(roles.require(Role.ORGANIZADOR))
                        .requestMatchers(ADMIN_PAGES).access(roles.require(Role.ADMINISTRADOR))
                        .anyRequest().permitAll())
                // Not signed in on a role-only page: sign in, then come back
                // to it (or home, while sign-in is off). Signed in without
                // the role: 403 (templates/error/403.html).
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, exception) -> response.sendRedirect(
                                request.getContextPath() + LoginController.LOGIN_PATH + "?volver="
                                        + URLEncoder.encode(currentPath(request), StandardCharsets.UTF_8)))
                        // Spring would treat someone signed in by the 30-day
                        // cookie like a visitor who isn't signed in at all, and
                        // send them back through Google instead of showing the
                        // 403 page. Their identity is as good as a fresh
                        // sign-in's (the cookie is signed), so don't.
                        .withObjectPostProcessor(new ObjectPostProcessor<ExceptionTranslationFilter>() {
                            @Override
                            public <O extends ExceptionTranslationFilter> O postProcess(O filter) {
                                filter.setAuthenticationTrustResolver(new AuthenticationTrustResolverImpl() {
                                    @Override
                                    public boolean isRememberMe(Authentication authentication) {
                                        return false;
                                    }
                                });
                                return filter;
                            }
                        }))
                .csrf(csrf -> csrf.ignoringRequestMatchers("/internal/**"))
                .logout(logout -> logout
                        .logoutUrl("/salir")
                        .logoutSuccessUrl("/"));

        if (registrations.getIfAvailable() != null) {
            // Stay signed in for 30 days, across restarts too (see
            // GoogleRememberMeServices). Spring hands these services to the
            // Google login, which sets the cookie on success, and to the
            // logout, which clears it. Each sign-in, by Google or by the
            // cookie, adds or refreshes the person in users.json.
            GoogleRememberMeServices rememberMe =
                    new GoogleRememberMeServices(clientSecret, clock, accounts::recordSignIn);
            http.rememberMe(remember -> remember
                    .rememberMeServices(rememberMe)
                    .key(rememberMe.tokenKey()));

            http.oauth2Login(login -> login
                    // Our own page instead of Spring's generated login form:
                    // it goes straight to Google (see LoginController).
                    .loginPage(LoginController.LOGIN_PATH)
                    .successHandler(new ReturnToSuccessHandler(accounts::recordSignIn))
                    // Explicit, or a failure would go to /entrar?error and
                    // start the Google round trip all over again.
                    .failureUrl(LOGIN_FAILURE_URL));
        }
        return http.build();
    }

    private static String currentPath(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return request.getQueryString() == null ? path : path + "?" + request.getQueryString();
    }
}
