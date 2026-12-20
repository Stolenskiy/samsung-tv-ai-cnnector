package dev.tvagent.tvfake;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Self-signed certificates like the TVs' ({@code CN=SmartViewSDK}, no host name in it). Each is
 * made once per JVM with the JDK's {@code keytool}, so the fake stays JDK-only (FND-FAKE-R6,
 * F-TV-001 Q2). Two exist so tests can present a changed certificate (TV-PAIR-R6).
 */
public enum FakeCertificate {
    FIRST,
    SECOND;

    private static final String ALIAS = "fake-tv";
    private static final char[] PASSWORD = "fake-tv-password".toCharArray();

    private KeyStore keyStore;

    /** SHA-256 of the certificate's DER encoding, lowercase hex without separators. */
    public String sha256() {
        try {
            final Certificate certificate = keyStore().getCertificate(ALIAS);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded()));
        } catch (final GeneralSecurityException e) {
            throw new IllegalStateException("Cannot read the fake certificate", e);
        }
    }

    /** The certificate as a key store (PKCS12), for tests that want to trust it explicitly. */
    public synchronized KeyStore keyStore() {
        if (keyStore == null) {
            keyStore = generate(name().toLowerCase(Locale.ROOT));
        }
        return keyStore;
    }

    SSLContext serverContext() {
        try {
            final KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            keys.init(keyStore(), PASSWORD);
            final SSLContext context = SSLContext.getInstance("TLS");
            context.init(keys.getKeyManagers(), null, null);
            return context;
        } catch (final GeneralSecurityException e) {
            throw new IllegalStateException("Cannot create the fake TV's TLS context", e);
        }
    }

    private static KeyStore generate(final String label) {
        try {
            final Path dir = Files.createTempDirectory("fake-tv-cert-");
            final Path file = dir.resolve(label + ".p12");
            final boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
            final Path keytool = Path.of(System.getProperty("java.home"), "bin", windows ? "keytool.exe" : "keytool");
            final Process process = new ProcessBuilder(List.of(keytool.toString(), "-genkeypair", "-alias", ALIAS,
                    "-keyalg", "EC", "-groupname", "secp256r1", "-dname", "CN=SmartViewSDK", "-validity", "3650",
                    "-storetype", "PKCS12", "-keystore", file.toString(),
                    "-storepass", new String(PASSWORD), "-keypass", new String(PASSWORD), "-noprompt"))
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
            if (!process.waitFor(60, TimeUnit.SECONDS) || process.exitValue() != 0) {
                process.destroyForcibly();
                throw new IllegalStateException("keytool failed to create the fake TV certificate");
            }
            final KeyStore store = KeyStore.getInstance("PKCS12");
            try (InputStream in = Files.newInputStream(file)) {
                store.load(in, PASSWORD);
            }
            Files.delete(file);
            Files.delete(dir);
            return store;
        } catch (final IOException e) {
            throw new UncheckedIOException("Cannot create the fake TV certificate", e);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while creating the fake TV certificate", e);
        } catch (final GeneralSecurityException e) {
            throw new IllegalStateException("Cannot load the fake TV certificate", e);
        }
    }
}
