package com.liga.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.authentication.RememberMeAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.RememberMeServices;
import org.springframework.security.web.authentication.logout.LogoutHandler;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Keeps a visitor signed in for {@link #VALIDITY} after they sign in with
 * Google, across server restarts and redeploys (sessions live in memory,
 * so those used to sign everyone out) and browser restarts.
 * <p>
 * On sign-in it sets the {@value #COOKIE_NAME} cookie: what Google shared
 * (account id, name, email, picture) plus an expiry, signed with
 * HMAC-SHA256. When a request arrives with no session but a valid cookie,
 * the visitor is signed back in as that same Google account and the cookie
 * is renewed, so it lasts 30 days from the last visit. A cookie that was
 * changed, or has expired, is ignored and removed. "Salir" removes it.
 * <p>
 * The signing key is derived from the Google client secret, which is
 * already secret and stays the same across deploys: no extra setting.
 * Changing that secret signs everyone out. Without one (tests, local dev)
 * a random key is used, which only lasts until the next restart.
 */
class GoogleRememberMeServices implements RememberMeServices, LogoutHandler {

    static final String COOKIE_NAME = "lpm_recordar";
    static final Duration VALIDITY = Duration.ofDays(30);

    private static final String HMAC = "HmacSHA256";
    private static final List<GrantedAuthority> AUTHORITIES = List.of(new SimpleGrantedAuthority("OIDC_USER"));

    private final byte[] signingKey;
    private final String tokenKey;
    private final Clock clock;
    private final Consumer<OidcUser> onSignIn;
    private final ObjectMapper json = new ObjectMapper();
    private final Base64.Encoder base64 = Base64.getUrlEncoder().withoutPadding();
    private final Base64.Decoder unbase64 = Base64.getUrlDecoder();

    GoogleRememberMeServices(String googleClientSecret, Clock clock) {
        this(googleClientSecret, clock, user -> { });
    }

    /** {@code onSignIn} hears about every sign-in the cookie brings back, e.g. to record it in users.json. */
    GoogleRememberMeServices(String googleClientSecret, Clock clock, Consumer<OidcUser> onSignIn) {
        this.onSignIn = onSignIn;
        this.signingKey = googleClientSecret == null || googleClientSecret.isBlank()
                ? randomKey()
                : hmac(googleClientSecret.getBytes(StandardCharsets.UTF_8), "lpm-remember-me");
        // What Spring's RememberMeAuthenticationProvider checks our tokens
        // against: anything stable and private to this app will do.
        this.tokenKey = base64.encodeToString(hmac(signingKey, "token-key"));
        this.clock = clock;
    }

    /** The key {@code http.rememberMe().key(...)} needs to accept our tokens. */
    String tokenKey() {
        return tokenKey;
    }

    @Override
    public Authentication autoLogin(HttpServletRequest request, HttpServletResponse response) {
        String value = cookieValue(request);
        if (value == null) {
            return null;
        }
        OidcUser user = decode(value);
        if (user == null) {
            clearCookie(request, response);
            return null;
        }
        setCookie(request, response, user);
        onSignIn.accept(user);
        return new RememberMeAuthenticationToken(tokenKey, user, AUTHORITIES);
    }

    @Override
    public void loginFail(HttpServletRequest request, HttpServletResponse response) {
        clearCookie(request, response);
    }

    @Override
    public void loginSuccess(HttpServletRequest request, HttpServletResponse response,
                             Authentication authentication) {
        if (authentication.getPrincipal() instanceof OidcUser user) {
            setCookie(request, response, user);
        }
    }

    @Override
    public void logout(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        clearCookie(request, response);
    }

    /** The cookie's value for this account, expiring {@link #VALIDITY} from now. */
    String encode(OidcUser user) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sub", user.getSubject());
        putIfPresent(payload, "name", user.getFullName());
        putIfPresent(payload, "given_name", user.getGivenName());
        putIfPresent(payload, "email", user.getEmail());
        // Roles trust an email for the fixed administrators only if Google verified it.
        if (user.getEmailVerified() != null) {
            payload.put("email_verified", user.getEmailVerified());
        }
        putIfPresent(payload, "picture", user.getPicture());
        payload.put("exp", clock.instant().plus(VALIDITY).getEpochSecond());
        try {
            String body = base64.encodeToString(json.writeValueAsBytes(payload));
            return body + "." + sign(body);
        } catch (Exception e) {
            throw new IllegalStateException("Could not write the remember-me cookie", e);
        }
    }

    /** The account a cookie value stands for, or null if it's forged, damaged or expired. */
    OidcUser decode(String value) {
        int dot = value.indexOf('.');
        if (dot <= 0) {
            return null;
        }
        String body = value.substring(0, dot);
        byte[] signature = value.substring(dot + 1).getBytes(StandardCharsets.US_ASCII);
        if (!MessageDigest.isEqual(signature, sign(body).getBytes(StandardCharsets.US_ASCII))) {
            return null;
        }
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> claims = json.readValue(unbase64.decode(body), Map.class);
            Instant now = clock.instant();
            Instant expires = Instant.ofEpochSecond(((Number) claims.remove("exp")).longValue());
            if (!expires.isAfter(now) || !(claims.get("sub") instanceof String)) {
                return null;
            }
            OidcIdToken token = new OidcIdToken("remember-me", now, expires, claims);
            return new DefaultOidcUser(AUTHORITIES, token);
        } catch (Exception e) {
            return null;
        }
    }

    private void setCookie(HttpServletRequest request, HttpServletResponse response, OidcUser user) {
        writeCookie(request, response, encode(user), VALIDITY);
    }

    private void clearCookie(HttpServletRequest request, HttpServletResponse response) {
        writeCookie(request, response, "", Duration.ZERO);
    }

    private static void writeCookie(HttpServletRequest request, HttpServletResponse response,
                                    String value, Duration maxAge) {
        ResponseCookie cookie = ResponseCookie.from(COOKIE_NAME, value)
                .path("/")
                .maxAge(maxAge)
                .httpOnly(true)
                .secure(request.isSecure())
                .sameSite("Lax")
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private static String cookieValue(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (COOKIE_NAME.equals(cookie.getName()) && !cookie.getValue().isEmpty()) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private String sign(String body) {
        return base64.encodeToString(hmac(signingKey, body));
    }

    private static byte[] hmac(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(key, HMAC));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] randomKey() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return key;
    }

    private static void putIfPresent(Map<String, Object> payload, String claim, String value) {
        if (value != null && !value.isBlank()) {
            payload.put(claim, value);
        }
    }
}
