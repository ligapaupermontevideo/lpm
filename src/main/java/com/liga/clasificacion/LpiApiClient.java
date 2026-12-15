package com.liga.clasificacion;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Read-only client for the public GET endpoints of the LPI MetaHub web
 * services (the API behind legapauperitalia.it's league manager, documented
 * at https://www.elmariachistudios.it/swagger/index.html). Its developer
 * allowed the league to use them. Only endpoints that need no token are
 * called; nothing here writes to the API.
 */
@Component
public class LpiApiClient {

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private final String baseUrl;

    public LpiApiClient(@Value("${liga.lpi.api-url:https://www.elmariachistudios.it/ws}") String baseUrl) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    /**
     * GETs {@code path} (e.g. "/seasons/259/ranking") and returns the raw
     * JSON body. The API answers with Content-Type text/plain, so callers
     * parse the string themselves.
     */
    public String get(String path) throws IOException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .timeout(Duration.ofSeconds(10))
                .header("Accept", "application/json")
                .GET()
                .build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                throw new IOException("LPI API " + path + " answered " + response.statusCode());
            }
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted calling LPI API " + path, e);
        }
    }
}
