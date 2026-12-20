package dev.tvagent.mcp;

import dev.tvagent.mcp.testsupport.StdioMcpSession;
import dev.tvagent.tvfake.FakeTv;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** {@code tv_pair} through the built jar over stdio, as Claude calls it (F-TV-001 AC1, AC2, AC5). */
class StdioPairTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(60);

    @TempDir
    Path home;

    @TempDir
    Path workDir;

    @Test
    @DisplayName("AC5 TV-TOKEN-R2, TV-PAIR-R4, TV-PAIR-R7, TV-PAIR-R9: tv_pair over stdio with pairing-timeout "
            + "from config.yml; the token is in no stdout line, stderr or log file")
    void tokenNeverLeavesTheSecretsFile() throws IOException {
        try (FakeTv fake = FakeTv.builder().remoteChannel(FakeTv.PromptAnswer.ACCEPT).start()) {
            Files.writeString(home.resolve("config.yml"), """
                    tv-agent:
                      pairing-timeout: 1s
                      tvs:
                        - id: qn85c
                          name: Fake QN85C
                          rooms: [bedroom]
                          host: %s
                          rest-port: %d
                          ws-port: %d
                          default: true
                    """.formatted(fake.host(), fake.restPort(), fake.wsPort()));
            final List<String> results = new ArrayList<>();
            Duration timeoutCall = Duration.ZERO;
            final JsonNode tools;
            final StdioMcpSession session = StdioMcpSession.start(
                    Path.of(System.getProperty("java.home"), "bin", "java"), Path.of(System.getProperty("tvagent.jar")),
                    Map.of("TV_AGENT_HOME", home.toString()), workDir, home.resolve("stderr.log"));
            try (session) {
                session.initialize(TIMEOUT);
                tools = session.listTools(TIMEOUT);
                results.add(StdioMcpSession.text(session.callTool("tv_pair", Map.of(), TIMEOUT)));
                results.add(StdioMcpSession.text(session.callTool("tv_pair", Map.of("tv", "bedroom"), TIMEOUT)));
                results.add(StdioMcpSession.text(session.callTool("tv_status", Map.of(), TIMEOUT)));
                fake.promptAnswer(FakeTv.PromptAnswer.DENY);
                results.add(StdioMcpSession.text(session.callTool("tv_pair", Map.of("reset", true), TIMEOUT)));
                fake.promptAnswer(FakeTv.PromptAnswer.NO_ANSWER);
                final long start = System.nanoTime();
                results.add(StdioMcpSession.text(session.callTool("tv_pair", Map.of("reset", true), TIMEOUT)));
                timeoutCall = Duration.ofNanos(System.nanoTime() - start);
            }

            assertThat(tools.path("tools").findValues("name").stream().map(JsonNode::asString)).contains("tv_pair");
            assertThat(results.get(0)).contains("\"status\":\"PAIRED\"", "Paired with");
            assertThat(results.get(1)).contains("\"status\":\"PAIRED\"", "Already paired");
            assertThat(results.get(2)).contains("\"paired\":true");
            assertThat(results.get(3)).contains("\"status\":\"UNAUTHORIZED\"");
            assertThat(results.get(4)).contains("\"status\":\"TIMEOUT\"");
            assertThat(timeoutCall).as("pairing-timeout: 1s from config.yml is used, not the 30 s default")
                    .isLessThan(Duration.ofSeconds(10));
            assertThat(session.nonJsonRpcLines()).isEmpty();

            final String token = fake.token();
            assertThat(Files.readString(home.resolve("secrets/tv-qn85c.token"))).as("the token is stored").contains(token);
            assertThat(String.join("\n", session.stdoutLines())).doesNotContain(token);
            assertThat(Files.readString(home.resolve("stderr.log"))).doesNotContain(token);
            try (Stream<Path> logs = Files.list(home.resolve("logs"))) {
                assertThat(logs.toList()).isNotEmpty().allSatisfy(log -> assertThat(Files.readString(log))
                        .contains("tv_pair qn85c").doesNotContain(token));
            }
        }
    }
}
