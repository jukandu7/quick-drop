package com.example.quickdrop.tls;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.event.ContextClosedEvent;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Turns on HTTPS at startup when the owner switched it on in Network settings.
 *
 * Runs before Spring starts, because the web server reads its TLS settings at startup.
 * A certificate configured by hand (the https profile) always wins and is left alone.
 */
public final class BuiltInHttps {
    public static final String ACTIVE_PROPERTY = "quickdrop.built-in-https.active";
    public static final String SETUP_PORT_PROPERTY = "quickdrop.built-in-https.setup-port";
    private static final Logger log = LoggerFactory.getLogger(BuiltInHttps.class);

    private BuiltInHttps() { }

    public static void configure(SpringApplication application) {
        if (manualTlsConfigured()) return;
        if (!HttpsSettings.isEnabled(HttpsSettings.defaultSettingsFile())) return;
        int httpPort = port("QUICKDROP_HTTP_PORT", 8080);
        int httpsPort = port("QUICKDROP_HTTPS_PORT", 8443);
        LocalCertificateAuthority authority = new LocalCertificateAuthority(HttpsSettings.defaultCertificateDirectory());
        String password;
        String fingerprint;
        try {
            password = authority.prepareServer(LocalCertificateAuthority.currentAddresses());
            fingerprint = authority.fingerprint();
        } catch (IOException | RuntimeException exception) {
            log.warn("Could not prepare Quick Drop's certificate, so it is starting with plain HTTP", exception);
            return;
        }
        // System properties outrank application.properties, which turns TLS off by default.
        System.setProperty("server.port", Integer.toString(httpsPort));
        System.setProperty("server.ssl.enabled", "true");
        System.setProperty("server.ssl.key-store", authority.serverKeystore().toUri().toString());
        System.setProperty("server.ssl.key-store-password", password);
        System.setProperty("server.ssl.key-store-type", "PKCS12");
        System.setProperty("server.ssl.key-alias", LocalCertificateAuthority.SERVER_ALIAS);
        System.setProperty("server.ssl.enabled-protocols", "TLSv1.3,TLSv1.2");
        System.setProperty("server.servlet.session.cookie.secure", "true");
        System.setProperty(ACTIVE_PROPERTY, "true");
        System.setProperty(SETUP_PORT_PROPERTY, Integer.toString(httpPort));
        application.addListeners(new SetupServerLifecycle(httpPort, httpsPort, authority.caCertificateFile(), fingerprint));
    }

    static boolean manualTlsConfigured() {
        String profiles = (System.getProperty("spring.profiles.active", "") + ","
                + System.getenv().getOrDefault("SPRING_PROFILES_ACTIVE", "")).toLowerCase(Locale.ROOT);
        for (String profile : profiles.split(",")) {
            if (profile.trim().equals("https")) return true;
        }
        return System.getProperty("server.ssl.enabled") != null || System.getenv("SERVER_SSL_ENABLED") != null;
    }

    private static int port(String variable, int fallback) {
        try {
            String value = System.getenv(variable);
            int port = value == null || value.isBlank() ? fallback : Integer.parseInt(value.trim());
            return port > 0 && port < 65536 ? port : fallback;
        } catch (NumberFormatException invalid) {
            return fallback;
        }
    }

    /** Starts the phone setup helper once Quick Drop is ready and stops it on shutdown. */
    private static final class SetupServerLifecycle implements ApplicationListener<ApplicationEvent> {
        private final int httpPort;
        private final int httpsPort;
        private final Path certificate;
        private final String fingerprint;
        private PhoneSetupServer server;

        private SetupServerLifecycle(int httpPort, int httpsPort, Path certificate, String fingerprint) {
            this.httpPort = httpPort;
            this.httpsPort = httpsPort;
            this.certificate = certificate;
            this.fingerprint = fingerprint;
        }

        @Override
        public synchronized void onApplicationEvent(ApplicationEvent event) {
            if (event instanceof ApplicationReadyEvent && server == null) {
                try {
                    server = new PhoneSetupServer(httpPort, httpsPort, certificate, fingerprint);
                    server.start();
                    log.info("Phone setup page: http://<this computer>:{}{}", httpPort, PhoneSetupServer.SETUP_PATH);
                } catch (IOException | RuntimeException | LinkageError exception) {
                    server = null;
                    log.warn("Could not start the phone setup page on port {}. HTTPS still works.", httpPort, exception);
                }
            } else if (event instanceof ContextClosedEvent && server != null) {
                server.stop();
                server = null;
            }
        }
    }
}
