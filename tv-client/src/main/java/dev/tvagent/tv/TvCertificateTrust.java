package dev.tvagent.tv;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509ExtendedTrustManager;
import java.net.Socket;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.HexFormat;

/**
 * Trust for one connection to one TV: the TVs present self-signed certificates without their
 * address in them, so the certificate is pinned by its SHA-256 instead (trust on first use).
 * Used only in the {@link SSLContext} of that connection; the JVM defaults stay unchanged.
 * As an {@link X509ExtendedTrustManager} it is also responsible for host-name checks, and it
 * skips them on purpose: the pin is the check.
 */
// Implements: TV-PAIR-R5, TV-PAIR-R6
final class TvCertificateTrust extends X509ExtendedTrustManager {

    private final String expectedSha256;
    private volatile String presentedSha256;
    private volatile boolean changed;

    /** {@code expectedSha256} {@code null} accepts the first certificate and records it. */
    TvCertificateTrust(final String expectedSha256) {
        this.expectedSha256 = expectedSha256 == null ? null : Pairing.normalizeFingerprint(expectedSha256);
    }

    SSLContext context() {
        try {
            final SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, new TrustManager[] {this}, null);
            return context;
        } catch (final GeneralSecurityException e) {
            throw new IllegalStateException("Cannot create the TLS context for a TV", e);
        }
    }

    /** Fingerprint of the certificate the TV presented, or {@code null} before the handshake. */
    String presentedSha256() {
        return presentedSha256;
    }

    String expectedSha256() {
        return expectedSha256;
    }

    /** Whether the TV presented a certificate other than the pinned one. */
    boolean changed() {
        return changed;
    }

    private void check(final X509Certificate[] chain) throws CertificateException {
        if (chain == null || chain.length == 0) {
            throw new CertificateException("The TV presented no certificate");
        }
        final String sha256;
        try {
            sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(chain[0].getEncoded()));
        } catch (final GeneralSecurityException e) {
            throw new CertificateException("Cannot fingerprint the TV certificate", e);
        }
        presentedSha256 = sha256;
        if (expectedSha256 != null && !expectedSha256.equals(sha256)) {
            changed = true;
            throw new CertificateException("The TV certificate differs from the one recorded at pairing");
        }
    }

    @Override
    public void checkServerTrusted(final X509Certificate[] chain, final String authType, final Socket socket)
            throws CertificateException {
        check(chain);
    }

    @Override
    public void checkServerTrusted(final X509Certificate[] chain, final String authType, final SSLEngine engine)
            throws CertificateException {
        check(chain);
    }

    @Override
    public void checkServerTrusted(final X509Certificate[] chain, final String authType) throws CertificateException {
        check(chain);
    }

    @Override
    public void checkClientTrusted(final X509Certificate[] chain, final String authType, final Socket socket)
            throws CertificateException {
        throw new CertificateException("Client certificates are not used");
    }

    @Override
    public void checkClientTrusted(final X509Certificate[] chain, final String authType, final SSLEngine engine)
            throws CertificateException {
        throw new CertificateException("Client certificates are not used");
    }

    @Override
    public void checkClientTrusted(final X509Certificate[] chain, final String authType) throws CertificateException {
        throw new CertificateException("Client certificates are not used");
    }

    @Override
    public X509Certificate[] getAcceptedIssuers() {
        return new X509Certificate[0];
    }
}
