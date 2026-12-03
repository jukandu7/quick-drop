package com.example.quickdrop.tls;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

/**
 * Where built-in HTTPS keeps its on/off choice and certificates. Startup reads this before
 * Spring runs, so it uses plain files and the same data folder rule as the rest of the app.
 */
public final class HttpsSettings {
    private HttpsSettings() { }

    /** data/ in the working folder, or the desktop app's data home. */
    public static Path dataDirectory() {
        String home = System.getProperty("quickdrop.data-home");
        Path data = home == null || home.isBlank() ? Path.of("data") : Path.of(home, "data");
        return data.toAbsolutePath().normalize();
    }

    public static Path defaultSettingsFile() { return dataDirectory().resolve("https.properties"); }

    public static Path defaultCertificateDirectory() { return dataDirectory().resolve("tls"); }

    public static boolean isEnabled(Path settingsFile) {
        if (!Files.isRegularFile(settingsFile)) return false;
        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(settingsFile)) {
            properties.load(input);
        } catch (IOException | IllegalArgumentException unreadable) {
            return false;
        }
        return Boolean.parseBoolean(properties.getProperty("enabled", "false").trim());
    }

    public static void setEnabled(Path settingsFile, boolean enabled) throws IOException {
        Properties properties = new Properties();
        properties.setProperty("enabled", Boolean.toString(enabled));
        Path folder = settingsFile.toAbsolutePath().getParent();
        Files.createDirectories(folder);
        Path temporary = Files.createTempFile(folder, "https-", ".tmp");
        try {
            try (OutputStream output = Files.newOutputStream(temporary)) {
                properties.store(output, "Quick Drop built-in HTTPS (applies when Quick Drop starts)");
            }
            Files.move(temporary, settingsFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
