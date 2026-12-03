package com.example.quickdrop.tls;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;

/**
 * Quick Drop's own certificate authority. Each device trusts it once; after that, the
 * server certificate it signs can be renewed or reissued for new network addresses
 * without touching the devices again.
 *
 * Certificates are made with the JDK's keytool, which ships with every Java runtime.
 */
public final class LocalCertificateAuthority {
    public static final String SERVER_ALIAS = "quickdrop";
    static final String CA_ALIAS = "quickdrop-ca";
    static final String CA_FILE = "quickdrop-ca.crt";
    // Apple only accepts server certificates valid for at most 398 days.
    static final int SERVER_DAYS = 397;
    static final int CA_DAYS = 3650;
    static final Duration RENEW_BEFORE = Duration.ofDays(30);
    private static final String PASSWORD_VARIABLE = "QUICKDROP_TLS_PASSWORD";

    private final Path directory;

    public LocalCertificateAuthority(Path directory) {
        this.directory = directory.toAbsolutePath().normalize();
    }

    public Path caCertificateFile() { return directory.resolve(CA_FILE); }

    public Path serverKeystore() { return directory.resolve("server.p12"); }

    public boolean exists() {
        return Files.isRegularFile(directory.resolve("ca.p12")) && Files.isRegularFile(caCertificateFile());
    }

    /** Creates the authority if needed, then makes sure the server certificate covers these addresses. */
    public synchronized String prepareServer(Set<String> addresses) throws IOException {
        ensureAuthority();
        String password = password();
        if (needsNewServerCertificate(addresses, password)) issueServerCertificate(addresses, password);
        return password;
    }

    /** Creates the authority on its own, so a device can be set up before the restart. */
    public synchronized void ensureAuthority() throws IOException {
        if (exists()) return;
        Files.createDirectories(directory);
        String password = password();
        Path store = directory.resolve("ca.p12");
        Files.deleteIfExists(store);
        Files.deleteIfExists(caCertificateFile());
        // A short random tag tells several Quick Drop computers apart in a phone's trust settings.
        String tag = HexFormat.of().formatHex(randomBytes(2)).toUpperCase(Locale.ROOT);
        keytool(password, "-genkeypair", "-alias", CA_ALIAS, "-keyalg", "EC", "-groupname", "secp256r1",
                "-dname", "CN=Quick Drop Local CA " + tag + ", O=Quick Drop",
                "-validity", Integer.toString(CA_DAYS),
                "-ext", "bc:c=ca:true,pathlen:0", "-ext", "ku:c=keyCertSign,cRLSign",
                "-storetype", "PKCS12", "-keystore", store.toString(),
                "-storepass:env", PASSWORD_VARIABLE, "-keypass:env", PASSWORD_VARIABLE);
        keytool(password, "-exportcert", "-alias", CA_ALIAS, "-keystore", store.toString(),
                "-storepass:env", PASSWORD_VARIABLE, "-file", caCertificateFile().toString());
        // A new authority means devices trust nothing issued so far; start the server certificate over.
        Files.deleteIfExists(serverKeystore());
    }

    /** SHA-256 fingerprint of the authority, as phones show it: "AB:CD:...". */
    public String fingerprint() throws IOException {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(caCertificateFile()));
            return HexFormat.ofDelimiter(":").withUpperCase().formatHex(digest);
        } catch (GeneralSecurityException exception) {
            throw new IOException("SHA-256 is unavailable", exception);
        }
    }

    public X509Certificate caCertificate() throws IOException {
        try (InputStream input = Files.newInputStream(caCertificateFile())) {
            return (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(input);
        } catch (GeneralSecurityException exception) {
            throw new IOException("The Quick Drop certificate could not be read", exception);
        }
    }

    /** IPv4 addresses of every connected adapter, so the certificate works on whichever network is chosen. */
    public static Set<String> currentAddresses() {
        Set<String> addresses = new TreeSet<>();
        try {
            for (NetworkInterface adapter : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!adapter.isUp() || adapter.isLoopback()) continue;
                for (InetAddress address : Collections.list(adapter.getInetAddresses())) {
                    if (address instanceof Inet4Address && !address.isLoopbackAddress()
                            && !address.isLinkLocalAddress()) {
                        addresses.add(address.getHostAddress());
                    }
                }
            }
        } catch (SocketException unavailable) {
            // localhost still works; other devices connect after the next start.
        }
        return addresses;
    }

    boolean needsNewServerCertificate(Set<String> addresses, String password) {
        if (!Files.isRegularFile(serverKeystore())) return true;
        try {
            KeyStore store = KeyStore.getInstance("PKCS12");
            try (InputStream input = Files.newInputStream(serverKeystore())) {
                store.load(input, password.toCharArray());
            }
            if (!(store.getCertificate(SERVER_ALIAS) instanceof X509Certificate server)) return true;
            server.verify(caCertificate().getPublicKey());
            if (server.getNotAfter().toInstant().isBefore(Instant.now().plus(RENEW_BEFORE))) return true;
            return !coveredAddresses(server).containsAll(addresses);
        } catch (IOException | GeneralSecurityException | RuntimeException unusable) {
            return true;
        }
    }

    static Set<String> coveredAddresses(X509Certificate certificate) throws GeneralSecurityException {
        Set<String> covered = new TreeSet<>();
        Collection<List<?>> names = certificate.getSubjectAlternativeNames();
        if (names == null) return covered;
        for (List<?> name : names) {
            // 7 is an IP address entry.
            if (name.size() == 2 && Integer.valueOf(7).equals(name.get(0))) covered.add(String.valueOf(name.get(1)));
        }
        return covered;
    }

    private void issueServerCertificate(Set<String> addresses, String password) throws IOException {
        Path next = directory.resolve("server-next.p12");
        Path request = directory.resolve("server.csr");
        Path signed = directory.resolve("server.crt");
        try {
            Files.deleteIfExists(next);
            List<String> names = new ArrayList<>(List.of("dns:localhost", "ip:127.0.0.1"));
            for (String address : addresses) names.add("ip:" + address);
            keytool(password, "-genkeypair", "-alias", SERVER_ALIAS, "-keyalg", "EC", "-groupname", "secp256r1",
                    "-dname", "CN=Quick Drop", "-validity", Integer.toString(SERVER_DAYS),
                    "-storetype", "PKCS12", "-keystore", next.toString(),
                    "-storepass:env", PASSWORD_VARIABLE, "-keypass:env", PASSWORD_VARIABLE);
            keytool(password, "-certreq", "-alias", SERVER_ALIAS, "-keystore", next.toString(),
                    "-storepass:env", PASSWORD_VARIABLE, "-file", request.toString());
            // Start a day early so a phone whose clock runs slow still accepts it.
            keytool(password, "-gencert", "-alias", CA_ALIAS, "-keystore", directory.resolve("ca.p12").toString(),
                    "-storepass:env", PASSWORD_VARIABLE, "-infile", request.toString(), "-outfile", signed.toString(),
                    "-rfc", "-startdate", "-1d", "-validity", Integer.toString(SERVER_DAYS),
                    "-ext", "SAN=" + String.join(",", names),
                    "-ext", "KU=digitalSignature", "-ext", "EKU=serverAuth");
            // The authority entry lets keytool link the signed certificate into a full chain.
            keytool(password, "-importcert", "-alias", CA_ALIAS, "-file", caCertificateFile().toString(),
                    "-keystore", next.toString(), "-storepass:env", PASSWORD_VARIABLE, "-noprompt");
            keytool(password, "-importcert", "-alias", SERVER_ALIAS, "-file", signed.toString(),
                    "-keystore", next.toString(), "-storepass:env", PASSWORD_VARIABLE,
                    "-keypass:env", PASSWORD_VARIABLE, "-noprompt");
            Files.move(next, serverKeystore(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(next);
            Files.deleteIfExists(request);
            Files.deleteIfExists(signed);
        }
    }

    /** The keystore password, made once and kept next to the keystores. */
    private String password() throws IOException {
        Path file = directory.resolve("keystore.properties");
        Properties properties = new Properties();
        if (Files.isRegularFile(file)) {
            try (InputStream input = Files.newInputStream(file)) {
                properties.load(input);
            }
            String saved = properties.getProperty("password", "");
            if (!saved.isBlank()) return saved;
        }
        Files.createDirectories(directory);
        String password = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(24));
        properties.setProperty("password", password);
        try (OutputStream output = Files.newOutputStream(file)) {
            properties.store(output, "Quick Drop certificate password. Keep this folder private.");
        }
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException windows) {
            // Windows keeps the file private to the user profile that runs Quick Drop.
        }
        return password;
    }

    private void keytool(String password, String... arguments) throws IOException {
        String executable = System.getProperty("os.name", "").startsWith("Windows") ? "keytool.exe" : "keytool";
        List<String> command = new ArrayList<>();
        command.add(Path.of(System.getProperty("java.home"), "bin", executable).toString());
        command.addAll(List.of(arguments));
        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
        // The password travels in the environment, never on the command line.
        builder.environment().put(PASSWORD_VARIABLE, password);
        Process process = builder.start();
        byte[] output;
        try (InputStream input = process.getInputStream()) {
            output = input.readAllBytes();
        }
        try {
            if (!process.waitFor(60, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IOException("keytool did not finish");
            }
        } catch (InterruptedException interrupted) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while making certificates", interrupted);
        }
        if (process.exitValue() != 0) {
            throw new IOException("keytool " + arguments[0] + " failed: "
                    + new String(output, StandardCharsets.UTF_8).strip());
        }
    }

    private static byte[] randomBytes(int count) {
        byte[] bytes = new byte[count];
        new SecureRandom().nextBytes(bytes);
        return bytes;
    }
}
