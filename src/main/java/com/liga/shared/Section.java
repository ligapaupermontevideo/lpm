package com.liga.shared;

import java.util.List;

/**
 * A section of the site linked from the navigation bar (see
 * {@link NavigationAdvice}).
 * <p>
 * To add a new section, add an entry to {@link #ALL} and point its
 * {@code url} at the new controller's mapping — no other wiring is needed
 * for it to show up in the navigation bar.
 * <p>
 * {@code icon} is a key into the inline SVG icons defined in
 * {@code templates/fragments/icons.html} (e.g. {@code "calendar"}), not an
 * emoji — emoji are drawn by each OS's own font, so the same character can
 * look completely different on a phone versus a desktop browser. Add a new
 * {@code th:case} there for any new icon key used here.
 */
public record Section(String name, String description, String url, String icon) {

    public static final List<Section> ALL = List.of(
            new Section("Calendario", "Fechas oficiales y más", "/calendario", "calendar"),
            new Section("Accesorios", "Fundas, playmats y accesorios para tus partidas", "/accesorios", "bag"),
            new Section("Tokens", "Tokens y fichas para tus mazos", "/tokens", "coin"),
            new Section("Merchandising", "Remeras, stickers y otros productos de la liga", "/merchandising", "shirt"),
            new Section("Colaboradores", "La gente detrás de la liga", "/colaboradores", "users"),
            new Section("Mazos", "Los mazos de la liga disponibles para reservar", "/mazos", "cards"),
            new Section("Clasificación", "La tabla de posiciones y el metagame de cada temporada", "/clasificacion", "trophy"),
            new Section("Donaciones", "Apoya a la liga con una donación", "/donaciones", "heart")
    );
}
