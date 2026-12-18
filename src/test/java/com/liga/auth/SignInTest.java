package com.liga.auth;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.client.web.OAuth2LoginAuthenticationFilter;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;

import static com.liga.shared.TestGoogleUsers.googleUser;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sign-in with Google, through the whole Spring context. The pages are
 * checked on /tokens, a placeholder section (switched on here) whose
 * rendering needs no network, so the header can be inspected in isolation.
 */
class SignInTest {

    @Nested
    @SpringBootTest(properties = {
            "liga.sections.enabled.tokens=true",
            "liga.auth.google.client-id=test-client-id",
            "liga.auth.google.client-secret=test-client-secret"})
    @AutoConfigureMockMvc
    class WhenEnabled {

        @Autowired
        MockMvc mvc;

        @Autowired
        AccountStore accounts;

        @Test
        void everyPageStaysPublic() throws Exception {
            mvc.perform(get("/tokens")).andExpect(status().isOk());
        }

        @Test
        void headerOffersSignInBackToTheCurrentPage() throws Exception {
            mvc.perform(get("/tokens"))
                    .andExpect(content().string(allOf(
                            containsString("class=\"account-login\""),
                            containsString("href=\"/entrar?volver=/tokens\""),
                            not(containsString("class=\"account-menu\"")))));
        }

        @Test
        void entrarRemembersThePageAndGoesToGoogle() throws Exception {
            MockHttpSession session = new MockHttpSession();
            mvc.perform(get("/entrar").param("volver", "/mazos").session(session))
                    .andExpect(redirectedUrl("/oauth2/authorization/google"));
            assertThat(session.getAttribute(ReturnTo.SESSION_ATTRIBUTE)).isEqualTo("/mazos");

            mvc.perform(get("/oauth2/authorization/google").session(session))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(header().string("Location", startsWith("https://accounts.google.com/o/oauth2/v2/auth")));
        }

        @Test
        void entrarIgnoresALinkToAnotherSite() throws Exception {
            MockHttpSession session = new MockHttpSession();
            mvc.perform(get("/entrar").param("volver", "https://evil.example").session(session));
            assertThat(session.getAttribute(ReturnTo.SESSION_ATTRIBUTE)).isEqualTo("/");
        }

        @Test
        void signedInVisitorSeesTheirNameAndCanSignOut() throws Exception {
            mvc.perform(get("/tokens").with(oidcLogin().idToken(token -> token
                            .claim("name", "Juana Pérez")
                            .claim("email", "juana@example.com"))))
                    .andExpect(content().string(allOf(
                            containsString("class=\"account-menu\""),
                            containsString("Juana Pérez"),
                            containsString("juana@example.com"),
                            containsString("action=\"/salir\""),
                            containsString("name=\"_csrf\""),
                            not(containsString("class=\"account-login\"")))));
        }

        @Test
        void salirSignsOutAndGoesHome() throws Exception {
            mvc.perform(post("/salir").with(csrf()).with(oidcLogin()))
                    .andExpect(redirectedUrl("/"));
        }

        @Test
        void theRememberMeCookieSignsAVisitorBackInWithoutASession() throws Exception {
            GoogleRememberMeServices services = new GoogleRememberMeServices("test-client-secret", Clock.systemUTC());
            Cookie cookie = new Cookie(GoogleRememberMeServices.COOKIE_NAME,
                    services.encode(googleUser("account-juana", "Juana Pérez", "juana@example.com")));

            mvc.perform(get("/tokens").cookie(cookie))
                    .andExpect(content().string(allOf(
                            containsString("class=\"account-menu\""),
                            containsString("Juana Pérez"))));
            assertThat(accounts.find("account-juana")).hasValueSatisfying(account ->
                    assertThat(account.role()).isEqualTo(Role.JUGADOR));
        }

        @Test
        void aForgedRememberMeCookieIsIgnoredAndRemoved() throws Exception {
            GoogleRememberMeServices otherApp = new GoogleRememberMeServices("another-secret", Clock.systemUTC());
            Cookie cookie = new Cookie(GoogleRememberMeServices.COOKIE_NAME,
                    otherApp.encode(googleUser("account-juana", "Juana Pérez", "juana@example.com")));

            mvc.perform(get("/tokens").cookie(cookie))
                    .andExpect(content().string(containsString("class=\"account-login\"")))
                    .andExpect(header().string("Set-Cookie", containsString(GoogleRememberMeServices.COOKIE_NAME + "=;")));
        }

        @Test
        void salirAlsoForgetsTheRememberMeCookie() throws Exception {
            mvc.perform(post("/salir").with(csrf()).with(oidcLogin()))
                    .andExpect(header().string("Set-Cookie", allOf(
                            containsString(GoogleRememberMeServices.COOKIE_NAME + "=;"),
                            containsString("Max-Age=0"))));
        }

        @Test
        void theGoogleSignInSetsTheRememberMeCookieOnSuccess() {
            OAuth2LoginAuthenticationFilter googleLogin = filterChain.getFilterChains().stream()
                    .flatMap(chain -> chain.getFilters().stream())
                    .filter(OAuth2LoginAuthenticationFilter.class::isInstance)
                    .map(OAuth2LoginAuthenticationFilter.class::cast)
                    .findFirst().orElseThrow();

            assertThat(ReflectionTestUtils.getField(googleLogin, "rememberMeServices"))
                    .isInstanceOf(GoogleRememberMeServices.class);
        }

        @Autowired
        FilterChainProxy filterChain;
    }

    @Nested
    @SpringBootTest(properties = {
            "liga.sections.enabled.tokens=true",
            // The main application.properties' static-file cache (the test
            // one replaces it), to check Spring Security leaves it alone.
            "spring.web.resources.cache.cachecontrol.max-age=365d",
            "spring.web.resources.cache.cachecontrol.cache-public=true"})
    @AutoConfigureMockMvc
    class WhenDisabled {

        @Autowired
        MockMvc mvc;

        @Test
        void headerHasNoSignIn() throws Exception {
            mvc.perform(get("/tokens"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(allOf(
                            not(containsString("class=\"account-login\"")),
                            not(containsString("class=\"account-menu\"")))));
        }

        @Test
        void entrarJustGoesHome() throws Exception {
            mvc.perform(get("/entrar").param("volver", "/mazos"))
                    .andExpect(redirectedUrl("/"));
        }

        @Test
        void formsNeedTheirCsrfToken() throws Exception {
            mvc.perform(post("/calendario/anotarse").param("nombre", "x"))
                    .andExpect(status().isForbidden());
        }

        @Test
        void moxfieldSyncIsNotBlockedByCsrf() throws Exception {
            // No sync token configured in tests, so the controller itself
            // answers 404; the point is that it's reached at all (not 403).
            mvc.perform(post("/internal/moxfield-decks-sync").content("{}"))
                    .andExpect(status().isNotFound());
        }

        @Test
        void staticFilesKeepTheirLongCache() throws Exception {
            mvc.perform(get("/fonts/Beleren2016-Bold.woff2"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Cache-Control", "max-age=31536000, public"));
        }

        @Test
        void pagesAreNeverCached() throws Exception {
            mvc.perform(get("/tokens"))
                    .andExpect(header().string("Cache-Control", containsString("no-store")));
        }
    }
}
