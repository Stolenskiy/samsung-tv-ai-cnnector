package dev.tvagent.tv;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pairings stored as one file per TV id, {@code tv-<id>.token}, in the secrets directory
 * (ADR-0006; the prefix keeps TV files apart from other secrets such as {@code tmdb.token}). Files and the directory are owner-only where the file system has POSIX
 * permissions. Nothing here logs or prints a token (TV-TOKEN-R2).
 */
public final class TokenStore {

    private static final Pattern VALID_ID = Pattern.compile("[A-Za-z0-9_-]+");
    private static final String TOKEN = "token";
    private static final String FINGERPRINT = "certificate-sha256";

    private final Path directory;

    public TokenStore(final Path directory) {
        this.directory = directory.toAbsolutePath().normalize();
    }

    /** Whether {@code id} can name a token file (TV-TOKEN-R3). */
    public static boolean isValidId(final String id) {
        return id != null && VALID_ID.matcher(id).matches();
    }

    public Path directory() {
        return directory;
    }

    /**
     * The stored pairing; empty when the TV was never paired or the file lacks the token or the
     * fingerprint. A file that cannot be read or parsed throws {@link UncheckedIOException}.
     */
    // Implements: TV-TOKEN-R1, TV-PAIR-R8
    public Optional<Pairing> load(final String tvId) {
        final Path file = fileOf(tvId);
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        final Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (final IOException e) {
            throw new UncheckedIOException("Cannot read the pairing of TV '" + tvId + "'", e);
        } catch (final IllegalArgumentException e) {
            throw new UncheckedIOException("The pairing file of TV '" + tvId + "' is malformed",
                    new IOException(e.getClass().getSimpleName()));
        }
        final String token = properties.getProperty(TOKEN);
        final String fingerprint = properties.getProperty(FINGERPRINT);
        if (token == null || token.isBlank() || fingerprint == null || fingerprint.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(new Pairing(token, fingerprint));
    }

    /** Stores {@code pairing}, replacing an older one atomically. */
    // Implements: TV-TOKEN-R1
    public void save(final String tvId, final Pairing pairing) {
        final Path file = fileOf(tvId);
        final Properties properties = new Properties();
        properties.setProperty(TOKEN, pairing.token());
        properties.setProperty(FINGERPRINT, pairing.certificateSha256());
        try {
            final boolean posix = FileSystems.getDefault().supportedFileAttributeViews().contains("posix");
            if (!Files.isDirectory(directory)) {
                if (posix) {
                    Files.createDirectories(directory, permissions("rwx------"));
                } else {
                    Files.createDirectories(directory);
                }
            }
            final Path temp = posix
                    ? Files.createTempFile(directory, ".tv-" + tvId + "-", ".tmp", permissions("rw-------"))
                    : Files.createTempFile(directory, ".tv-" + tvId + "-", ".tmp");
            try {
                try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                    properties.store(writer, "TV Agent pairing for TV '" + tvId + "'. Secret: do not share or commit.");
                }
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (final IOException e) {
            throw new UncheckedIOException("Cannot store the pairing of TV '" + tvId + "' in " + directory, e);
        }
    }

    private Path fileOf(final String tvId) {
        if (!isValidId(tvId)) {
            throw new IllegalArgumentException("TV id '" + tvId + "' may contain only letters, digits, '-' and '_'");
        }
        return directory.resolve("tv-" + tvId + ".token");
    }

    private static FileAttribute<Set<PosixFilePermission>> permissions(final String text) {
        return PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString(text));
    }

    @Override
    public String toString() {
        return "TokenStore[" + directory + "]";
    }
}
