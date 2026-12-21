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
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Starts the built jar over stdio, as Claude Desktop does (F-FND-004 AC1, F-FND-005). */
class StdioServerTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(60);

    @TempDir
    Path home;

    @TempDir
    Path otherWorkDir;

    private static Path java() {
        return Path.of(System.getProperty("java.home"), "bin", "java");
    }

    private static Path jar() {
        final String jar = System.getProperty("tvagent.jar");
        assertThat(jar).as("system property tvagent.jar (set by Gradle)").isNotBlank();
        return Path.of(jar);
    }

    private StdioMcpSession start() {
        return start(Map.of());
    }

    private StdioMcpSession start(final Map<String, String> extraEnv) {
        final Map<String, String> env = new HashMap<>(extraEnv);
        env.put("TV_AGENT_HOME", home.toString());
        return StdioMcpSession.start(java(), jar(), env, otherWorkDir, home.resolve("stderr.log"));
    }

    private void writeConfig(final String yaml) throws IOException {
        Files.writeString(home.resolve("config.yml"), yaml);
    }

    @Test
    @DisplayName("FND-MCP-R1, FND-MCP-R2, FND-MCP-R3, FND-REG-R3: jar serves tv_status over stdio, stdout is pure JSON-RPC")
    void servesTvStatusOverStdio() throws Exception {
        try (FakeTv fake = FakeTv.builder().modelName("QE65STDIO").start()) {
            writeConfig("""
                    tv-agent:
                      tvs:
                        - id: qn85c
                          name: Fake QN85C
                          rooms: [bedroom, спальня]
                          host: %s
                          rest-port: %d
                          default: true
                    """.formatted(fake.host(), fake.restPort()));
            final StdioMcpSession session = start();
            final JsonNode init;
            final JsonNode tools;
            final JsonNode call;
            try (session) {
                init = session.initialize(TIMEOUT);
                tools = session.listTools(TIMEOUT);
                call = session.callTool("tv_status", Map.of("tv", "спальня"), TIMEOUT);
            }
            assertThat(init.path("serverInfo").path("name").asString()).isEqualTo("tv-agent");
            assertThat(init.path("serverInfo").path("version").asString()).isNotBlank().doesNotContain("@");
            assertThat(tools.path("tools").findValuesAsString("name")).contains("tv_status");
            final String text = StdioMcpSession.text(call);
            assertThat(text).contains("QE65STDIO", "\"reachable\":true", "\"default\":true");
            assertThat(session.nonJsonRpcLines()).as("non-protocol lines on stdout").isEmpty();
            assertThat(session.stdoutLines()).hasSizeGreaterThanOrEqualTo(3);
            assertThat(home.resolve("logs/tv-agent.log")).exists();
            assertThat(fake.requests()).allSatisfy(r -> assertThat(r.path()).isEqualTo("/api/v2/"));
        }
    }

    @Test
    @DisplayName("TV-WOL-R3, TV-WOL-R8: the jar serves tv_power_on; a TV that reports on gives ALREADY_ON")
    void servesTvPowerOnOverStdio() throws Exception {
        try (FakeTv fake = FakeTv.builder().powerState("on").start()) {
            writeConfig("""
                    tv-agent:
                      power-on-timeout: 3s
                      tvs:
                        - id: qn85c
                          host: %s
                          rest-port: %d
                          mac: "00:00:5E:00:53:00"
                          wol-broadcast: 127.0.0.1
                    """.formatted(fake.host(), fake.restPort()));
            final StdioMcpSession session = start();
            final JsonNode tools;
            final JsonNode call;
            try (session) {
                session.initialize(TIMEOUT);
                tools = session.listTools(TIMEOUT);
                call = session.callTool("tv_power_on", Map.of(), TIMEOUT);
            }
            assertThat(tools.path("tools").findValuesAsString("name")).contains("tv_status", "tv_pair", "tv_power_on");
            assertThat(StdioMcpSession.text(call)).contains("\"status\":\"ALREADY_ON\"", "\"tv\":\"qn85c\"")
                    .doesNotContain("00:00:5E:00:53:00");
            assertThat(session.nonJsonRpcLines()).isEmpty();
        }
    }

    @Test
    @DisplayName("FND-MCP-R3, TV-STATUS-R7: without config.yml the server starts and explains what to create")
    void startsWithoutConfig() {
        final StdioMcpSession session = start();
        final JsonNode call;
        try (session) {
            session.initialize(TIMEOUT);
            call = session.callTool("tv_status", Map.of(), TIMEOUT);
        }
        assertThat(StdioMcpSession.text(call)).contains("No TVs are configured", "config.yml");
        assertThat(session.nonJsonRpcLines()).isEmpty();
    }

    @Test
    @DisplayName("FND-MCP-R3: an environment variable overrides a value from config.yml")
    void environmentOverridesConfig() throws Exception {
        try (FakeTv fake = FakeTv.builder().start()) {
            fake.delay(FakeTv.Endpoint.DEVICE_INFO, Duration.ofSeconds(2));
            writeConfig("""
                    tv-agent:
                      status-timeout: 3s
                      tvs:
                        - id: slow
                          host: %s
                          rest-port: %d
                    """.formatted(fake.host(), fake.restPort()));
            final StdioMcpSession session = start(Map.of("TV_AGENT_STATUS_TIMEOUT", "300ms"));
            final JsonNode call;
            try (session) {
                session.initialize(TIMEOUT);
                call = session.callTool("tv_status", Map.of(), TIMEOUT);
            }
            assertThat(StdioMcpSession.text(call)).contains("\"reachable\":false", "TIMEOUT");
        }
    }

    @Test
    @DisplayName("FND-MCP-R4: malformed YAML does not stop the server; tv_status reports it")
    void malformedYamlIsReported() throws Exception {
        writeConfig("""
                tv-agent:
                  tvs: [
                    - id: a
                """);
        final StdioMcpSession session = start();
        final JsonNode call;
        try (session) {
            session.initialize(TIMEOUT);
            call = session.callTool("tv_status", Map.of(), TIMEOUT);
        }
        assertThat(StdioMcpSession.text(call)).contains("is not valid YAML");
        assertThat(session.nonJsonRpcLines()).isEmpty();
    }

    @Test
    @DisplayName("FND-MCP-R4: a value of the wrong type does not stop the server; tv_status reports it")
    void wrongTypeIsReported() throws Exception {
        writeConfig("""
                tv-agent:
                  tvs:
                    - id: a
                      host: 192.0.2.1
                      rest-port: abc
                """);
        final StdioMcpSession session = start();
        final JsonNode call;
        try (session) {
            session.initialize(TIMEOUT);
            call = session.callTool("tv_status", Map.of(), TIMEOUT);
        }
        assertThat(StdioMcpSession.text(call)).contains("tv-agent.tvs[0].rest-port");
        assertThat(session.nonJsonRpcLines()).isEmpty();
    }

    @Test
    @DisplayName("FND-MCP-R2, FND-REG-R3: a stray application.yml in the working directory is ignored")
    void ignoresConfigInWorkingDirectory() throws Exception {
        Files.writeString(otherWorkDir.resolve("application.yml"), """
                spring:
                  main:
                    banner-mode: console
                  ai:
                    mcp:
                      server:
                        name: hijacked
                """);
        final StdioMcpSession session = start();
        final JsonNode init;
        try (session) {
            init = session.initialize(TIMEOUT);
        }
        assertThat(init.path("serverInfo").path("name").asString()).isEqualTo("tv-agent");
        assertThat(session.nonJsonRpcLines()).as("non-protocol lines on stdout").isEmpty();
    }

    @Test
    @DisplayName("FND-MCP-R4: an invalid config does not stop the server; tv_status returns the problems")
    void invalidConfigIsReported() throws Exception {
        writeConfig("""
                tv-agent:
                  tvs:
                    - id: a
                      host: 192.0.2.1
                      default: true
                    - id: b
                      host: 192.0.2.2
                      default: true
                """);
        final StdioMcpSession session = start();
        final JsonNode call;
        try (session) {
            session.initialize(TIMEOUT);
            call = session.callTool("tv_status", Map.of(), TIMEOUT);
        }
        assertThat(StdioMcpSession.text(call)).contains("More than one TV is marked default: a, b.");
        assertThat(session.nonJsonRpcLines()).isEmpty();
    }
}
