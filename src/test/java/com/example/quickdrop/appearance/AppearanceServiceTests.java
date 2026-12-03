package com.example.quickdrop.appearance;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.*;

class AppearanceServiceTests {
    @TempDir Path folder;

    private AppearanceService service() {
        return new AppearanceService(folder.resolve("appearance.properties").toString());
    }

    @Test void startsWithNoNameAndTheDefaultColour() {
        var service = service();
        assertThat(service.hostName()).isEmpty();
        assertThat(service.accent()).isEqualTo(AppearanceService.DEFAULT_ACCENT);
    }

    @Test void savedChoicesComeBackAfterRestart() {
        service().update("  James's   laptop ", "green");
        var restarted = service();
        assertThat(restarted.hostName()).isEqualTo("James's laptop");
        assertThat(restarted.accent()).isEqualTo("green");
    }

    @Test void rejectedUpdatesChangeNothing() {
        var service = service();
        service.update("Desk", "teal");
        assertThatThrownBy(() -> service.update("Other", "neon")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.update("x".repeat(41), "blue")).isInstanceOf(IllegalArgumentException.class);
        assertThat(service.hostName()).isEqualTo("Desk");
        assertThat(service.accent()).isEqualTo("teal");
        assertThat(service().accent()).isEqualTo("teal");
    }

    @Test void namesLoseControlCharactersAndCountCharactersNotBytes() {
        assertThat(AppearanceService.cleanName("Office\tPC\n")).isEqualTo("Office PC");
        assertThat(AppearanceService.cleanName("🙂".repeat(40))).hasSize(80);
        assertThat(AppearanceService.cleanName(null)).isEmpty();
    }

    @Test void aDamagedFileFallsBackToDefaults() throws Exception {
        Files.writeString(folder.resolve("appearance.properties"), "accent=neon\nhost-name=" + "y".repeat(90));
        var service = service();
        assertThat(service.accent()).isEqualTo(AppearanceService.DEFAULT_ACCENT);
        assertThat(service.hostName()).isEmpty();
    }

    @Test void everyColourHasStyles() throws Exception {
        String css;
        try (InputStream input = getClass().getResourceAsStream("/static/css/theme.css")) {
            css = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        for (String key : AppearanceService.ACCENTS.keySet())
            assertThat(css).as(key).contains("[data-accent=\"" + key + "\"]");
    }
}
