package com.example.quickdrop.tls;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/** What Network settings shows and changes about built-in HTTPS. */
@Service
public class BuiltInHttpsService {
    private final Path settingsFile;
    private final LocalCertificateAuthority authority;
    private final boolean active;
    private final boolean tlsEnabled;
    private final int setupPort;

    public BuiltInHttpsService(
            @Value("${quickdrop.https-settings-file:}") String settingsFile,
            @Value("${quickdrop.tls-directory:}") String certificateDirectory,
            @Value("${" + BuiltInHttps.ACTIVE_PROPERTY + ":false}") boolean active,
            @Value("${server.ssl.enabled:false}") boolean tlsEnabled,
            @Value("${" + BuiltInHttps.SETUP_PORT_PROPERTY + ":8080}") int setupPort) {
        this.settingsFile = settingsFile.isBlank() ? HttpsSettings.defaultSettingsFile() : Path.of(settingsFile);
        this.authority = new LocalCertificateAuthority(certificateDirectory.isBlank()
                ? HttpsSettings.defaultCertificateDirectory() : Path.of(certificateDirectory));
        this.active = active;
        this.tlsEnabled = tlsEnabled;
        this.setupPort = setupPort;
    }

    /** Built-in HTTPS is running right now. */
    public boolean active() { return active; }

    /** HTTPS runs with a certificate configured by hand, so the switch does not apply. */
    public boolean manualTls() { return tlsEnabled && !active; }

    /** The saved choice, which takes effect at the next start. */
    public boolean switchedOn() { return HttpsSettings.isEnabled(settingsFile); }

    public int setupPort() { return setupPort; }

    /** Saves the choice. Turning it on also makes the certificate now, so devices can be set up before the restart. */
    public void switchTo(boolean enabled) throws IOException {
        if (enabled) authority.ensureAuthority();
        HttpsSettings.setEnabled(settingsFile, enabled);
    }

    public Optional<String> fingerprint() {
        if (!authority.exists()) return Optional.empty();
        try {
            return Optional.of(authority.fingerprint());
        } catch (IOException unreadable) {
            return Optional.empty();
        }
    }

    public Optional<byte[]> certificate() {
        if (!authority.exists()) return Optional.empty();
        try {
            return Optional.of(Files.readAllBytes(authority.caCertificateFile()));
        } catch (IOException unreadable) {
            return Optional.empty();
        }
    }

    public static boolean windowsHost() {
        return System.getProperty("os.name", "").startsWith("Windows");
    }

    /**
     * Adds the certificate to this Windows user's trusted roots, which Edge and Chrome use.
     * Windows asks the person at the computer to confirm, so this waits for their answer.
     */
    public boolean trustOnThisComputer() throws IOException {
        if (!windowsHost() || !authority.exists()) return false;
        Process process = new ProcessBuilder(List.of("certutil", "-user", "-addstore", "Root",
                authority.caCertificateFile().toString())).redirectErrorStream(true).start();
        try (var output = process.getInputStream()) {
            output.transferTo(java.io.OutputStream.nullOutputStream());
        }
        try {
            if (!process.waitFor(3, TimeUnit.MINUTES)) {
                process.destroyForcibly();
                return false;
            }
        } catch (InterruptedException interrupted) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            return false;
        }
        return process.exitValue() == 0;
    }
}
