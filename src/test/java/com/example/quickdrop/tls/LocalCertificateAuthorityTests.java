package com.example.quickdrop.tls;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class LocalCertificateAuthorityTests {
    @TempDir Path folder;

    private KeyStore server(LocalCertificateAuthority authority, String password) throws Exception {
        KeyStore store = KeyStore.getInstance("PKCS12");
        try (InputStream input = Files.newInputStream(authority.serverKeystore())) {
            store.load(input, password.toCharArray());
        }
        return store;
    }

    @Test
    void issuesAServerCertificateSignedByItsOwnAuthority() throws Exception {
        var authority = new LocalCertificateAuthority(folder);
        String password = authority.prepareServer(Set.of("192.0.2.10"));

        KeyStore store = server(authority, password);
        assertThat(store.isKeyEntry(LocalCertificateAuthority.SERVER_ALIAS)).isTrue();
        Certificate[] chain = store.getCertificateChain(LocalCertificateAuthority.SERVER_ALIAS);
        assertThat(chain).hasSize(2);
        X509Certificate certificate = (X509Certificate) chain[0];
        certificate.verify(authority.caCertificate().getPublicKey());
        assertThat(LocalCertificateAuthority.coveredAddresses(certificate)).containsExactlyInAnyOrder("127.0.0.1", "192.0.2.10");
        assertThat(certificate.getExtendedKeyUsage()).containsExactly("1.3.6.1.5.5.7.3.1");
        // Apple rejects server certificates that last longer than 398 days.
        long days = Duration.between(certificate.getNotBefore().toInstant(), certificate.getNotAfter().toInstant()).toDays();
        assertThat(days).isLessThanOrEqualTo(398);

        X509Certificate root = authority.caCertificate();
        assertThat(root.getBasicConstraints()).isGreaterThanOrEqualTo(0);
        assertThat(root.getSubjectX500Principal().getName()).contains("Quick Drop Local CA");
        assertThat(authority.fingerprint()).matches("([0-9A-F]{2}:){31}[0-9A-F]{2}");
    }

    @Test
    void reusesTheCertificateUntilANewAddressAppearsAndKeepsTheAuthority() throws Exception {
        var authority = new LocalCertificateAuthority(folder);
        String password = authority.prepareServer(Set.of("192.0.2.10"));
        byte[] first = Files.readAllBytes(authority.serverKeystore());
        String fingerprint = authority.fingerprint();

        authority.prepareServer(Set.of("192.0.2.10"));
        assertThat(Files.readAllBytes(authority.serverKeystore())).isEqualTo(first);

        authority.prepareServer(Set.of("192.0.2.10", "198.51.100.7"));
        X509Certificate reissued = (X509Certificate) server(authority, password).getCertificate(LocalCertificateAuthority.SERVER_ALIAS);
        assertThat(LocalCertificateAuthority.coveredAddresses(reissued)).contains("192.0.2.10", "198.51.100.7");
        // Devices that already trust Quick Drop keep working: the authority did not change.
        assertThat(authority.fingerprint()).isEqualTo(fingerprint);
        try (var files = Files.list(folder)) {
            assertThat(files.map(path -> path.getFileName().toString()))
                    .containsExactlyInAnyOrder("ca.p12", "quickdrop-ca.crt", "server.p12", "keystore.properties");
        }
    }

    @Test
    void anUnreadableServerKeystoreIsReplaced() throws Exception {
        var authority = new LocalCertificateAuthority(folder);
        String password = authority.prepareServer(Set.of());
        Files.writeString(authority.serverKeystore(), "damaged");
        authority.prepareServer(Set.of());
        assertThat(server(authority, password).isKeyEntry(LocalCertificateAuthority.SERVER_ALIAS)).isTrue();
    }
}
