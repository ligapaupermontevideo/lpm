package com.liga.shared;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every page applies the saved light/dark choice before its stylesheet,
 * so a new page can't forget it and flash the wrong theme on load.
 */
class ThemeTemplatesTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");
    private static final String THEME_INIT = "<script th:replace=\"~{fragments/layout :: theme-init}\"></script>";
    private static final String STYLESHEET = "<link rel=\"stylesheet\" th:href=\"@{/css/style.css}\">";

    @Test
    void everyPageAppliesTheSavedThemeBeforeItsStylesheet() throws IOException {
        List<Path> pages;
        try (Stream<Path> files = Files.list(TEMPLATES)) {
            pages = files.filter(path -> path.toString().endsWith(".html")).toList();
        }
        assertThat(pages).isNotEmpty();

        for (Path page : pages) {
            String html = Files.readString(page);
            assertThat(html).as(page.getFileName().toString()).contains(THEME_INIT, STYLESHEET);
            assertThat(html.indexOf(THEME_INIT)).as(page.getFileName().toString())
                    .isLessThan(html.indexOf(STYLESHEET));
        }
    }
}
