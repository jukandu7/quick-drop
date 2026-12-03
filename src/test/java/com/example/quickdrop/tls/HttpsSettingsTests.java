package com.example.quickdrop.tls;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class HttpsSettingsTests {
    @TempDir Path folder;

    @Test
    void theSwitchIsOffUntilSavedAndSurvivesARestart() throws Exception {
        Path file = folder.resolve("https.properties");
        assertThat(HttpsSettings.isEnabled(file)).isFalse();
        HttpsSettings.setEnabled(file, true);
        assertThat(HttpsSettings.isEnabled(file)).isTrue();
        HttpsSettings.setEnabled(file, false);
        assertThat(HttpsSettings.isEnabled(file)).isFalse();
        Files.writeString(file, "enabled=\\u12");
        assertThat(HttpsSettings.isEnabled(file)).isFalse();
    }
}
