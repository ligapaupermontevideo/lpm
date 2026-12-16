package com.liga.auth;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.RememberMeAuthenticationToken;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static com.liga.shared.TestGoogleUsers.googleUser;
import static org.assertj.core.api.Assertions.assertThat;

class GoogleRememberMeServicesTest {

    private static final Instant NOW = Instant.parse("2026-12-16T12:00:00Z");

    private final GoogleRememberMeServices services = servicesAt(NOW, "client-secret");
    private final OidcUser ana = googleUser("account-ana", "Ana Gomez", "ana@example.com");

    @Test
    void aCookieBringsBackTheSameGoogleAccount() {
        OidcUser back = services.decode(services.encode(ana));

        assertThat(back.getSubject()).isEqualTo("account-ana");
        assertThat(back.getFullName()).isEqualTo("Ana Gomez");
        assertThat(back.getEmail()).isEqualTo("ana@example.com");
    }

    @Test
    void aCookieSurvivesARestartWithTheSameClientSecret() {
        String cookie = services.encode(ana);

        assertThat(servicesAt(NOW, "client-secret").decode(cookie)).isNotNull();
        assertThat(servicesAt(NOW, "another-secret").decode(cookie)).isNull();
    }

    @Test
    void aCookieLastsThirtyDays() {
        String cookie = services.encode(ana);

        assertThat(servicesAt(NOW.plus(GoogleRememberMeServices.VALIDITY).minusSeconds(1), "client-secret")
                .decode(cookie)).isNotNull();
        assertThat(servicesAt(NOW.plus(GoogleRememberMeServices.VALIDITY), "client-secret")
                .decode(cookie)).isNull();
    }

    @Test
    void aChangedCookieIsRejected() {
        String cookie = services.encode(ana);
        String body = cookie.substring(0, cookie.indexOf('.'));
        String signature = cookie.substring(cookie.indexOf('.') + 1);
        String otherBody = services.encode(googleUser("account-eve", "Eve", "eve@example.com"));

        assertThat(services.decode(otherBody.substring(0, otherBody.indexOf('.')) + "." + signature)).isNull();
        assertThat(services.decode(body + ".x" + signature)).isNull();
        assertThat(services.decode(body)).isNull();
        assertThat(services.decode("basura")).isNull();
    }

    @Test
    void signingInSetsASecureHttpOnlyCookie() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSecure(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        services.loginSuccess(request, response, new TestingAuthenticationToken(ana, null));

        String header = response.getHeader("Set-Cookie");
        assertThat(header).startsWith(GoogleRememberMeServices.COOKIE_NAME + "=")
                .contains("Max-Age=2592000", "HttpOnly", "Secure", "SameSite=Lax", "Path=/");
    }

    @Test
    void autoLoginSignsBackInAndRenewsTheCookie() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie(GoogleRememberMeServices.COOKIE_NAME, services.encode(ana)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        Authentication authentication = services.autoLogin(request, response);

        assertThat(authentication).isInstanceOf(RememberMeAuthenticationToken.class);
        assertThat(((OidcUser) authentication.getPrincipal()).getSubject()).isEqualTo("account-ana");
        assertThat(response.getHeader("Set-Cookie")).contains("Max-Age=2592000");
    }

    @Test
    void autoLoginDropsABadCookie() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie(GoogleRememberMeServices.COOKIE_NAME, "basura"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(services.autoLogin(request, response)).isNull();
        assertThat(response.getHeader("Set-Cookie")).contains("Max-Age=0");
    }

    @Test
    void autoLoginDoesNothingWithoutTheCookie() {
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(services.autoLogin(new MockHttpServletRequest(), response)).isNull();
        assertThat(response.getHeader("Set-Cookie")).isNull();
    }

    private static GoogleRememberMeServices servicesAt(Instant instant, String secret) {
        return new GoogleRememberMeServices(secret, Clock.fixed(instant, ZoneOffset.UTC));
    }
}
