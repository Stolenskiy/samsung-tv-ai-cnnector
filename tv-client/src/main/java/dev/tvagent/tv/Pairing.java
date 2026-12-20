package dev.tvagent.tv;

import java.util.Locale;
import java.util.Objects;

/**
 * What pairing with one TV produced (TV-PAIR-R2, TV-PAIR-R5). {@link #toString()} never shows the
 * token (TV-TOKEN-R2).
 *
 * @param token             token from {@code ms.channel.connect}; never blank
 * @param certificateSha256 SHA-256 of the TV certificate seen at pairing, lowercase hex
 */
public record Pairing(String token, String certificateSha256) {

    public Pairing {
        if (Objects.requireNonNull(token, "token").isBlank()) {
            throw new IllegalArgumentException("A pairing needs a token");
        }
        certificateSha256 = normalizeFingerprint(Objects.requireNonNull(certificateSha256, "certificateSha256"));
    }

    /** Lowercase hex without separators, so {@code AB:CD:...} and {@code abcd...} compare equal. */
    public static String normalizeFingerprint(final String fingerprint) {
        return fingerprint.replace(":", "").strip().toLowerCase(Locale.ROOT);
    }

    @Override
    public String toString() {
        return "Pairing[token=<hidden>, certificateSha256=" + certificateSha256 + "]";
    }
}
