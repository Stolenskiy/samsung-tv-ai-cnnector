package dev.tvagent.tv;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TokenStoreTest {

    private static final String FINGERPRINT = "ab".repeat(32);

    @TempDir
    Path home;

    @Test
    @DisplayName("TV-TOKEN-R1: one tv-<id>.token file per TV; a new pairing replaces the old one")
    void roundTrip() {
        final TokenStore store = new TokenStore(home.resolve("secrets"));
        assertThat(store.load("qn85c")).isEmpty();
        store.save("qn85c", new Pairing("11112222", FINGERPRINT));
        store.save("qn85c", new Pairing("33334444", FINGERPRINT.toUpperCase()));
        assertThat(store.load("qn85c")).contains(new Pairing("33334444", FINGERPRINT));
        assertThat(home.resolve("secrets/tv-qn85c.token")).isRegularFile();
        assertThat(store.load("other")).isEmpty();
    }

    @Test
    @DisplayName("TV-TOKEN-R1: the directory and the file are owner-only (POSIX)")
    void ownerOnly() throws IOException {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));
        final TokenStore store = new TokenStore(home.resolve("secrets"));
        store.save("qn85c", new Pairing("11112222", FINGERPRINT));
        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(home.resolve("secrets"))))
                .isEqualTo("rwx------");
        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(home.resolve("secrets/tv-qn85c.token"))))
                .isEqualTo("rw-------");
        try (var files = Files.list(home.resolve("secrets"))) {
            assertThat(files).as("no temp files left").hasSize(1);
        }
    }

    @Test
    @DisplayName("TV-TOKEN-R3: an id that cannot be a file name is refused")
    void invalidId() {
        final TokenStore store = new TokenStore(home);
        assertThat(TokenStore.isValidId("neo-qled_55")).isTrue();
        assertThat(TokenStore.isValidId("../x")).isFalse();
        assertThat(TokenStore.isValidId("my tv")).isFalse();
        assertThatThrownBy(() -> store.load("../x")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("TV-TOKEN-R2: Pairing and TokenStore never show the token in toString")
    void tokenHidden() {
        final Pairing pairing = new Pairing("11112222", FINGERPRINT);
        assertThat(pairing.toString()).doesNotContain("11112222").contains("<hidden>");
        assertThat(new TokenStore(home).toString()).doesNotContain("11112222");
    }

    @Test
    @DisplayName("TV-TOKEN-R1, TV-PAIR-R8: a file without the token or the fingerprint counts as not paired; "
            + "a pairing cannot be made without a token")
    void incompleteFile() throws IOException {
        Files.writeString(home.resolve("tv-qn85c.token"), "token=1\n");
        assertThat(new TokenStore(home).load("qn85c")).isEqualTo(Optional.empty());
        Files.writeString(home.resolve("tv-qn85c.token"), "token=\ncertificate-sha256=" + FINGERPRINT + "\n");
        assertThat(new TokenStore(home).load("qn85c")).isEqualTo(Optional.empty());
        assertThatThrownBy(() -> new Pairing(" ", FINGERPRINT)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("TV-TOKEN-R1: a malformed file gives UncheckedIOException, which tv_status handles")
    void malformedFile() throws IOException {
        Files.writeString(home.resolve("tv-qn85c.token"), "token=\\u12\n");
        assertThatThrownBy(() -> new TokenStore(home).load("qn85c")).isInstanceOf(UncheckedIOException.class);
    }
}
