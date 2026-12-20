package dev.tvagent.mcp.smoke;

import dev.tvagent.mcp.testsupport.StdioMcpSession;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Smoke check run by {@code ./gradlew :mcp-server:smoke} (F-FND-005 FND-REG-R2): starts the jar
 * over stdio with the user's real configuration and calls the read-only {@code tv_status}.
 * Arguments: path of the java executable, path of tv-agent.jar.
 */
public final class SmokeCheck {

    private static final Duration TIMEOUT = Duration.ofSeconds(60);

    private SmokeCheck() {
    }

    // Implements: FND-REG-R2, FND-REG-R5
    public static void main(final String[] args) throws IOException {
        if (args.length != 2) {
            System.err.println("usage: SmokeCheck <java> <tv-agent.jar>");
            System.exit(2);
        }
        final Path workDir = Files.createTempDirectory("tv-agent-smoke");
        final Path stderr = workDir.resolve("server-stderr.log");
        final StdioMcpSession session = StdioMcpSession.start(Path.of(args[0]), Path.of(args[1]), Map.of(), workDir,
                stderr);
        try (session) {
            final JsonNode init = session.initialize(TIMEOUT);
            final List<String> tools = session.listTools(TIMEOUT).path("tools").findValuesAsString("name");
            final JsonNode status = session.callTool("tv_status", Map.of(), TIMEOUT);
            System.out.println("MCP server " + init.path("serverInfo").path("name").asString() + " "
                    + init.path("serverInfo").path("version").asString() + " started in "
                    + session.startupMillis() + " ms (working directory " + workDir + ")");
            System.out.println("Tools: " + String.join(", ", tools));
            if (!tools.contains("tv_status")) {
                fail("tv_status is missing", stderr);
            }
            System.out.println("tv_status:");
            System.out.println(pretty(StdioMcpSession.text(status)));
        } catch (final RuntimeException e) {
            fail(e.getMessage(), stderr);
        }
        if (!session.nonJsonRpcLines().isEmpty()) {
            fail("stdout carried non-protocol output: " + session.nonJsonRpcLines(), stderr);
        }
        System.out.println("Smoke check passed: stdout carried only JSON-RPC.");
    }

    private static String pretty(final String json) {
        try {
            return StdioMcpSession.JSON.writer(SerializationFeature.INDENT_OUTPUT)
                    .writeValueAsString(StdioMcpSession.JSON.readTree(json));
        } catch (final RuntimeException e) {
            return json;
        }
    }

    private static void fail(final String reason, final Path stderr) {
        System.err.println("Smoke check failed: " + reason);
        System.err.println("Last lines of the server's stderr (" + stderr + "):");
        try {
            final List<String> lines = Files.readAllLines(stderr);
            lines.subList(Math.max(0, lines.size() - 25), lines.size()).forEach(System.err::println);
        } catch (final IOException | RuntimeException e) {
            System.err.println("(cannot read it: " + e.getMessage() + ")");
        }
        System.exit(1);
    }
}
