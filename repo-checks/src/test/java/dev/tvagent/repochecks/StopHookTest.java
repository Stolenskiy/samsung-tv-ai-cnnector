package dev.tvagent.repochecks;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Runs {@code scripts/stop-hook.sh} in a throw-away git repository whose {@code scripts/verify.sh}
 * is a stub that succeeds or fails on demand and counts its runs (F-FND-001). Skipped where bash
 * or git is missing.
 */
class StopHookTest {

    private static final String STOP_INPUT = "{\"session_id\":\"t\",\"hook_event_name\":\"Stop\",\"stop_hook_active\":false}";
    private static final String STOP_INPUT_ACTIVE = "{\"session_id\":\"t\",\"hook_event_name\":\"Stop\",\"stop_hook_active\":true}";

    @TempDir
    Path repo;

    @TempDir
    Path outside;

    private record Run(int exitCode, String stdout, String stderr) {
    }

    @BeforeEach
    void createRepository() throws Exception {
        assumeTrue(available("bash", "--version") && available("git", "--version"), "bash and git are required");
        run(repo, List.of("git", "init", "-q"));
        Files.createDirectories(repo.resolve("scripts"));
        Files.copy(Path.of(System.getProperty("repo.root"), "scripts", "stop-hook.sh"),
                repo.resolve("scripts/stop-hook.sh"));
        // The stub lives in the repository like the real verify.sh; its state lives outside so
        // that running it does not change the build inputs.
        write("scripts/verify.sh", """
                #!/usr/bin/env bash
                echo run >> "$VERIFY_COUNT"
                if [ -f "$VERIFY_RED" ]; then echo "> Task :tv-client:test FAILED"; exit 1; fi
                echo "BUILD SUCCESSFUL"
                """);
        makeExecutable(repo.resolve("scripts/verify.sh"));
        write("src/Main.java", "class Main {}\n");
        write("docs/specs/a/F-AAA-001-x.md", "spec\n");
        write("docs/notes.md", "notes\n");
        write("README.md", "readme\n");
        write(".claude/settings.json", "{}\n");
    }

    @Test
    @DisplayName("FND-BUILD-R5, FND-BUILD-R6: green verify records a fingerprint in .git; unchanged inputs skip verify")
    void greenThenUnchanged() throws Exception {
        assertThat(stop(STOP_INPUT).exitCode()).isZero();
        assertThat(verifyRuns()).isEqualTo(1);
        assertThat(repo.resolve(".git/tv-agent-last-green")).isRegularFile();
        assertThat(run(repo, List.of("git", "status", "--porcelain", "--untracked-files=all")).stdout())
                .doesNotContain("tv-agent-last-green");

        assertThat(stop(STOP_INPUT).exitCode()).isZero();
        assertThat(verifyRuns()).as("verify is skipped when nothing changed").isEqualTo(1);
    }

    @Test
    @DisplayName("FND-BUILD-R5: changes to Markdown outside docs/specs, docs/ and .claude/ do not count as build inputs")
    void ignoredChangesSkipVerify() throws Exception {
        stop(STOP_INPUT);
        write("README.md", "readme changed\n");
        write("docs/notes.md", "notes changed\n");
        write("docs/new.txt", "new\n");
        write(".claude/settings.json", "{\"changed\":true}\n");
        assertThat(stop(STOP_INPUT).exitCode()).isZero();
        assertThat(verifyRuns()).isEqualTo(1);

        write("docs/specs/a/F-AAA-001-x.md", "spec changed\n");
        assertThat(stop(STOP_INPUT).exitCode()).isZero();
        assertThat(verifyRuns()).as("a spec change is a build input").isEqualTo(2);
    }

    @Test
    @DisplayName("FND-BUILD-R7: changed inputs and red verify block the stop with exit 2 and a summary on stderr")
    void redBlocksStop() throws Exception {
        stop(STOP_INPUT);
        write("src/Main.java", "class Main { broken }\n");
        Files.writeString(outside.resolve("red"), "red");
        final Run run = stop(STOP_INPUT);
        assertThat(run.exitCode()).isEqualTo(2);
        assertThat(run.stderr()).contains("scripts/verify.sh is red", ":tv-client:test FAILED");
    }

    @Test
    @DisplayName("FND-BUILD-R8: red verify while stop_hook_active is true lets the turn end with a systemMessage")
    void stillRedLetsTurnEnd() throws Exception {
        Files.writeString(outside.resolve("red"), "red");
        final Run run = stop(STOP_INPUT_ACTIVE);
        assertThat(run.exitCode()).isZero();
        assertThat(run.stdout()).contains("\"systemMessage\"", "verify is still red");
        assertThat(repo.resolve(".git/tv-agent-last-green")).doesNotExist();
    }

    private Run stop(final String input) throws Exception {
        final ProcessBuilder builder = new ProcessBuilder("bash", "scripts/stop-hook.sh").directory(repo.toFile());
        builder.environment().put("CLAUDE_PROJECT_DIR", repo.toString());
        builder.environment().put("VERIFY_COUNT", outside.resolve("count").toString());
        builder.environment().put("VERIFY_RED", outside.resolve("red").toString());
        return execute(builder, input);
    }

    private int verifyRuns() throws IOException {
        final Path count = outside.resolve("count");
        return Files.exists(count) ? Files.readAllLines(count).size() : 0;
    }

    private void write(final String path, final String content) throws IOException {
        final Path file = repo.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private static void makeExecutable(final Path file) throws IOException {
        if (file.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rwxr-xr-x"));
        }
    }

    private static boolean available(final String... command) {
        try {
            return execute(new ProcessBuilder(command), "").exitCode() == 0;
        } catch (final Exception e) {
            return false;
        }
    }

    private static Run run(final Path dir, final List<String> command) throws Exception {
        final Run run = execute(new ProcessBuilder(command).directory(dir.toFile()), "");
        assertThat(run.exitCode()).as(String.join(" ", command) + ": " + run.stderr()).isZero();
        return run;
    }

    private static Run execute(final ProcessBuilder builder, final String input) throws Exception {
        final Process process = builder.start();
        try (OutputStream stdin = process.getOutputStream()) {
            stdin.write(input.getBytes(StandardCharsets.UTF_8));
        }
        final byte[][] out = new byte[2][];
        final Thread outReader = Thread.ofVirtual().start(() -> out[0] = readAll(process.getInputStream()));
        final Thread errReader = Thread.ofVirtual().start(() -> out[1] = readAll(process.getErrorStream()));
        if (!process.waitFor(60, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new IllegalStateException("Timed out: " + builder.command());
        }
        outReader.join();
        errReader.join();
        return new Run(process.exitValue(), new String(out[0], StandardCharsets.UTF_8),
                new String(out[1], StandardCharsets.UTF_8));
    }

    private static byte[] readAll(final InputStream stream) {
        try (stream) {
            return stream.readAllBytes();
        } catch (final IOException e) {
            return new byte[0];
        }
    }
}
