package com.example.quickdrop.tls;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

/**
 * A small plain-HTTP helper that runs beside the HTTPS server when built-in HTTPS is on.
 *
 * A phone cannot open the HTTPS address until it trusts Quick Drop's certificate, so this
 * serves the one-time setup page and the certificate itself. Everything else, including old
 * http:// links and home-screen shortcuts, redirects to the HTTPS address.
 */
public final class PhoneSetupServer {
    public static final String SETUP_PATH = "/trust";
    public static final String CERTIFICATE_PATH = "/quickdrop-ca.crt";
    // Hostnames and IPv4 addresses only: nothing that could turn the redirect into markup or a header.
    private static final Pattern HOST = Pattern.compile("[A-Za-z0-9.-]{1,253}");

    private final int httpsPort;
    private final Path certificate;
    private final String fingerprint;
    private final HttpServer server;

    public PhoneSetupServer(int httpPort, int httpsPort, Path certificate, String fingerprint) throws IOException {
        this.httpsPort = httpsPort;
        this.certificate = certificate;
        this.fingerprint = fingerprint;
        this.server = HttpServer.create(new InetSocketAddress(httpPort), 0);
        server.createContext("/", this::handle);
    }

    public void start() { server.start(); }

    public void stop() { server.stop(0); }

    public int port() { return server.getAddress().getPort(); }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            var headers = exchange.getResponseHeaders();
            headers.set("Cache-Control", "no-store");
            headers.set("X-Content-Type-Options", "nosniff");
            headers.set("Referrer-Policy", "no-referrer");
            headers.set("X-Frame-Options", "DENY");
            String method = exchange.getRequestMethod();
            boolean head = method.equals("HEAD");
            if (!head && !method.equals("GET")) {
                send(exchange, 405, "text/plain; charset=utf-8",
                        "Quick Drop uses HTTPS now. Open the https:// address.".getBytes(StandardCharsets.UTF_8), false);
                return;
            }
            String host = host(exchange.getRequestHeaders().getFirst("Host"));
            String path = exchange.getRequestURI().getRawPath();
            if (host == null) {
                send(exchange, 400, "text/plain; charset=utf-8", "Bad request".getBytes(StandardCharsets.UTF_8), head);
            } else if (path.equals(CERTIFICATE_PATH)) {
                headers.set("Content-Disposition", "attachment; filename=\"quickdrop-ca.crt\"");
                send(exchange, 200, "application/x-x509-ca-cert", Files.readAllBytes(certificate), head);
            } else if (path.equals(SETUP_PATH)) {
                send(exchange, 200, "text/html; charset=utf-8",
                        setupPage(httpsOrigin(host)).getBytes(StandardCharsets.UTF_8), head);
            } else {
                String query = exchange.getRequestURI().getRawQuery();
                headers.set("Location", httpsOrigin(host) + path + (query == null ? "" : "?" + query));
                send(exchange, 302, "text/plain; charset=utf-8", new byte[0], true);
            }
        }
    }

    String httpsOrigin(String host) {
        return "https://" + host + (httpsPort == 443 ? "" : ":" + httpsPort);
    }

    /** The host name from a Host header, without its port, or null when it is not a plain name or IPv4 address. */
    static String host(String header) {
        if (header == null) return null;
        String name = header.trim();
        int colon = name.lastIndexOf(':');
        if (colon >= 0) name = name.substring(0, colon);
        return HOST.matcher(name).matches() ? name : null;
    }

    private static void send(HttpExchange exchange, int status, String type, byte[] body, boolean noBody)
            throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type);
        if (noBody) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(body);
        }
    }

    private String setupPage(String origin) {
        // Only the validated host and the hex fingerprint are inserted, so nothing here needs escaping.
        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                <meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>Set up Quick Drop on this device</title>
                <style>
                body { margin: 0; background: #11151c; color: #e6edf5; font: 16px/1.5 system-ui, sans-serif; }
                main { max-width: 34rem; margin: 0 auto; padding: 28px 20px 48px; }
                h1 { font-size: 1.5rem; margin: 0 0 8px; }
                h2 { font-size: 1.05rem; margin: 28px 0 8px; }
                p, li { color: #c3cedb; }
                ol { padding-left: 22px; }
                li { margin-bottom: 8px; }
                strong { color: #e6edf5; }
                a.button { display: block; text-align: center; padding: 13px 16px; margin: 18px 0; border-radius: 10px;
                           background: #b6d5ff; color: #102039; font-weight: 600; text-decoration: none; }
                a.button.secondary { background: transparent; color: #b6d5ff; border: 1px solid #526176; }
                code { display: block; font-size: 0.72rem; word-break: break-all; color: #a3afc0; }
                details { border-top: 1px solid #303a4a; margin-top: 20px; padding-top: 12px; }
                summary { cursor: pointer; color: #9ac4ff; }
                </style>
                </head>
                <body>
                <main>
                <h1>Set up Quick Drop on this device</h1>
                <p>Quick Drop encrypts its connection with its own certificate. Each device trusts it once. After that, the address opens without warnings.</p>
                <a class="button" href="%2$s">Download the Quick Drop certificate</a>

                <h2>iPhone or iPad</h2>
                <ol>
                <li>Tap the button above, then tap <strong>Allow</strong>.</li>
                <li>Open <strong>Settings</strong>, tap <strong>Profile Downloaded</strong> near the top, then <strong>Install</strong>.</li>
                <li>Go to <strong>Settings &gt; General &gt; About &gt; Certificate Trust Settings</strong> and turn on <strong>Quick Drop Local CA</strong>.</li>
                </ol>

                <h2>Android</h2>
                <ol>
                <li>Tap the button above to save the certificate.</li>
                <li>Open <strong>Settings</strong> and search for <strong>CA certificate</strong>. It is usually under <strong>Security &gt; More security settings &gt; Encryption &amp; credentials &gt; Install a certificate</strong>.</li>
                <li>Tap <strong>CA certificate</strong>, then <strong>Install anyway</strong>, and choose <strong>quickdrop-ca.crt</strong> from Downloads.</li>
                </ol>

                <a class="button secondary" href="%1$s/">Done, open Quick Drop</a>

                <details>
                <summary>Check the certificate</summary>
                <p>The SHA-256 fingerprint should match the one shown in Network settings on your computer:</p>
                <code>%3$s</code>
                </details>
                </main>
                </body>
                </html>
                """.formatted(origin, CERTIFICATE_PATH, fingerprint);
    }
}
