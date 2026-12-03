package com.example.quickdrop.tls;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class PhoneSetupServerTests {
    @TempDir Path folder;
    private PhoneSetupServer server;
    private final HttpClient client = HttpClient.newBuilder()
            .proxy(HttpClient.Builder.NO_PROXY).followRedirects(HttpClient.Redirect.NEVER).build();
    private Path certificate;

    @BeforeEach
    void start() throws Exception {
        certificate = Files.write(folder.resolve("quickdrop-ca.crt"), new byte[]{1, 2, 3});
        server = new PhoneSetupServer(0, 8443, certificate, "AB:CD");
        server.start();
    }

    @AfterEach
    void stop() { server.stop(); }

    private HttpResponse<byte[]> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + path)).build(),
                HttpResponse.BodyHandlers.ofByteArray());
    }

    @Test
    void oldHttpLinksMoveToTheSameAddressOverHttps() throws Exception {
        var response = get("/share/abc?x=1");
        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(response.headers().firstValue("Location")).hasValue("https://127.0.0.1:8443/share/abc?x=1");
    }

    @Test
    void servesTheCertificateAndTheSetupPageOverPlainHttp() throws Exception {
        var file = get(PhoneSetupServer.CERTIFICATE_PATH);
        assertThat(file.statusCode()).isEqualTo(200);
        assertThat(file.headers().firstValue("Content-Type")).hasValue("application/x-x509-ca-cert");
        assertThat(file.body()).containsExactly(1, 2, 3);

        var page = new String(get(PhoneSetupServer.SETUP_PATH).body());
        assertThat(page).contains("Profile Downloaded", "CA certificate", "AB:CD", "href=\"https://127.0.0.1:8443/\"");
    }

    @Test
    void refusesFormsAndOddHostNames() throws Exception {
        var post = client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + "/upload"))
                .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.discarding());
        assertThat(post.statusCode()).isEqualTo(405);
        assertThat(PhoneSetupServer.host("192.168.1.5:8080")).isEqualTo("192.168.1.5");
        assertThat(PhoneSetupServer.host("quickdrop.local")).isEqualTo("quickdrop.local");
        assertThat(PhoneSetupServer.host("a\"b")).isNull();
        assertThat(PhoneSetupServer.host("[::1]:8080")).isNull();
        assertThat(PhoneSetupServer.host(null)).isNull();
    }
}
