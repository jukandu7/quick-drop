package com.example.quickdrop.appearance;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

/** The owner's name for this computer and the dashboard accent colour, kept across restarts. */
@Service
public class AppearanceService {
    public static final int MAX_NAME_LENGTH = 40;
    public static final String DEFAULT_ACCENT = "blue";
    /** Keys match the [data-accent] rules in theme.css. */
    public static final Map<String, String> ACCENTS = accents();

    private static final Logger log = LoggerFactory.getLogger(AppearanceService.class);
    private final Path settingsFile;
    private volatile Appearance current;

    public AppearanceService(
            @Value("${quickdrop.appearance-settings-file:data/appearance.properties}") String settingsFile) {
        this.settingsFile = Path.of(settingsFile).toAbsolutePath().normalize();
        this.current = restore();
    }

    public String hostName() { return current.hostName(); }

    public String accent() { return current.accent(); }

    /** Validates both values first, so a rejected update changes nothing. */
    public synchronized void update(String hostName, String accent) {
        String name = cleanName(hostName);
        String key = accent == null ? "" : accent.trim();
        if (!ACCENTS.containsKey(key)) throw new IllegalArgumentException("Choose one of the listed colours.");
        current = new Appearance(name, key);
        save(current);
    }

    static String cleanName(String raw) {
        if (raw == null) return "";
        // Control characters and runs of spaces add nothing to a label.
        String name = raw.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").trim();
        if (name.codePointCount(0, name.length()) > MAX_NAME_LENGTH)
            throw new IllegalArgumentException("Use " + MAX_NAME_LENGTH + " characters or fewer for the computer name.");
        return name;
    }

    private Appearance restore() {
        Appearance fallback = new Appearance("", DEFAULT_ACCENT);
        if (!Files.isRegularFile(settingsFile)) return fallback;
        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(settingsFile)) {
            properties.load(input);
        } catch (IOException | IllegalArgumentException exception) {
            log.warn("Could not read saved appearance; using the defaults", exception);
            return fallback;
        }
        String name;
        try {
            name = cleanName(properties.getProperty("host-name", ""));
        } catch (IllegalArgumentException exception) {
            name = "";
        }
        String accent = properties.getProperty("accent", DEFAULT_ACCENT).trim();
        return new Appearance(name, ACCENTS.containsKey(accent) ? accent : DEFAULT_ACCENT);
    }

    private void save(Appearance appearance) {
        Properties properties = new Properties();
        properties.setProperty("host-name", appearance.hostName());
        properties.setProperty("accent", appearance.accent());
        try {
            Files.createDirectories(settingsFile.getParent());
            Path temporary = Files.createTempFile(settingsFile.getParent(), "appearance-", ".tmp");
            try {
                try (OutputStream output = Files.newOutputStream(temporary)) {
                    properties.store(output, "Quick Drop computer name and accent colour");
                }
                Files.move(temporary, settingsFile, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException exception) {
            // The choice still applies until restart; only remembering it failed.
            log.warn("Could not save the appearance settings", exception);
        }
    }

    private static Map<String, String> accents() {
        Map<String, String> accents = new LinkedHashMap<>();
        accents.put("blue", "Sky");
        accents.put("green", "Mint");
        accents.put("violet", "Lavender");
        accents.put("amber", "Amber");
        accents.put("rose", "Rose");
        accents.put("teal", "Teal");
        return java.util.Collections.unmodifiableMap(accents);
    }

    private record Appearance(String hostName, String accent) { }
}
