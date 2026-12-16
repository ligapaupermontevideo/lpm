package com.liga.auth;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ReturnToTest {

    @Test
    void keepsPathsOnThisSite() {
        assertThat(ReturnTo.safe("/mazos")).isEqualTo("/mazos");
        assertThat(ReturnTo.safe("/calendario?year=2026&month=12")).isEqualTo("/calendario?year=2026&month=12");
        assertThat(ReturnTo.safe("/")).isEqualTo("/");
    }

    @Test
    void sendsAnythingElseHome() {
        assertThat(ReturnTo.safe(null)).isEqualTo("/");
        assertThat(ReturnTo.safe("")).isEqualTo("/");
        assertThat(ReturnTo.safe("https://evil.example")).isEqualTo("/");
        assertThat(ReturnTo.safe("//evil.example")).isEqualTo("/");
        assertThat(ReturnTo.safe("/\\evil.example")).isEqualTo("/");
        assertThat(ReturnTo.safe("mazos")).isEqualTo("/");
        assertThat(ReturnTo.safe("/mazos\r\nSet-Cookie: x=1")).isEqualTo("/");
        assertThat(ReturnTo.safe("/" + "a".repeat(600))).isEqualTo("/");
    }

    @Test
    void neverReturnsToSignInOrSignOut() {
        assertThat(ReturnTo.safe("/entrar?volver=/mazos")).isEqualTo("/");
        assertThat(ReturnTo.safe("/salir")).isEqualTo("/");
    }
}
