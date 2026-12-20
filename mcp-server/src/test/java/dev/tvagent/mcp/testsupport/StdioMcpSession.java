package dev.tvagent.mcp.testsupport;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Minimal MCP client over stdio for tests and the smoke check. It speaks raw JSON-RPC lines so
 * it can also prove that stdout carries nothing else (FND-MCP-R2).
 */
public final class StdioMcpSession implements AutoCloseable {

    public static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String PROTOCOL_VERSION = "2025-06-18";

    private final Process process;
    private final BufferedWriter stdin;
    private final List<String> stdoutLines = new CopyOnWriteArrayList<>();
    private final BlockingQueue<JsonNode> messages = new LinkedBlockingQueue<>();
    private final AtomicInteger nextId = new AtomicInteger(1);
    private final long startNanos;
    private long startupMillis = -1;

    private StdioMcpSession(final Process process, final long startNanos) {
        this.process = process;
        this.startNanos = startNanos;
        this.stdin = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        final Thread reader = Thread.ofPlatform().daemon().name("mcp-stdout-reader").start(this::readStdout);
        reader.setUncaughtExceptionHandler((t, e) -> { });
    }

    /** Starts {@code java -jar <jar>} in {@code workDir}; stderr goes to {@code stderrFile}. */
    public static StdioMcpSession start(final Path java, final Path jar, final Map<String, String> env,
                                        final Path workDir, final Path stderrFile) {
        final ProcessBuilder builder = new ProcessBuilder(java.toString(), "-jar", jar.toString())
                .directory(workDir.toFile())
                .redirectError(stderrFile.toFile());
        builder.environment().putAll(env);
        try {
            final long start = System.nanoTime();
            return new StdioMcpSession(builder.start(), start);
        } catch (final IOException e) {
            throw new UncheckedIOException("Cannot start " + jar, e);
        }
    }

    private void readStdout() {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                stdoutLines.add(line);
                try {
                    messages.add(JSON.readTree(line));
                } catch (final JacksonException e) {
                    // Kept in stdoutLines; nonJsonRpcLines() reports it.
                }
            }
        } catch (final IOException e) {
            // Process ended.
        }
    }

    /** Sends {@code initialize} and {@code notifications/initialized}; returns the result. */
    public JsonNode initialize(final Duration timeout) {
        final ObjectNode params = JSON.createObjectNode();
        params.put("protocolVersion", PROTOCOL_VERSION);
        params.putObject("capabilities");
        params.putObject("clientInfo").put("name", "tv-agent-test-client").put("version", "1");
        final JsonNode result = request("initialize", params, timeout);
        startupMillis = Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
        notifyServer("notifications/initialized");
        return result;
    }

    /** Process start to the {@code initialize} response, in milliseconds (FND-REG-R5). */
    public long startupMillis() {
        return startupMillis;
    }

    public JsonNode listTools(final Duration timeout) {
        return request("tools/list", JSON.createObjectNode(), timeout);
    }

    public JsonNode callTool(final String name, final Map<String, Object> arguments, final Duration timeout) {
        final ObjectNode params = JSON.createObjectNode();
        params.put("name", name);
        params.set("arguments", JSON.valueToTree(arguments));
        return request("tools/call", params, timeout);
    }

    /** Sends a request and waits for the response with the same id; returns its {@code result}. */
    public JsonNode request(final String method, final ObjectNode params, final Duration timeout) {
        final int id = nextId.getAndIncrement();
        final ObjectNode message = JSON.createObjectNode();
        message.put("jsonrpc", "2.0");
        message.put("id", id);
        message.put("method", method);
        message.set("params", params);
        write(message);
        final long deadline = System.nanoTime() + timeout.toNanos();
        try {
            while (true) {
                final long left = deadline - System.nanoTime();
                final JsonNode received = left > 0 ? messages.poll(left, TimeUnit.NANOSECONDS) : null;
                if (received == null) {
                    throw new IllegalStateException("No response to " + method + " within " + timeout
                            + (process.isAlive() ? "" : " (server exited with " + process.exitValue() + ")"));
                }
                if (received.path("id").asInt(-1) == id) {
                    if (received.has("error")) {
                        throw new IllegalStateException(method + " failed: " + received.get("error"));
                    }
                    return received.path("result");
                }
            }
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted", e);
        }
    }

    public void notifyServer(final String method) {
        final ObjectNode message = JSON.createObjectNode();
        message.put("jsonrpc", "2.0");
        message.put("method", method);
        write(message);
    }

    private void write(final ObjectNode message) {
        try {
            stdin.write(JSON.writeValueAsString(message));
            stdin.write('\n');
            stdin.flush();
        } catch (final IOException e) {
            throw new UncheckedIOException("Cannot write to the server", e);
        }
    }

    /** Every stdout line so far. */
    public List<String> stdoutLines() {
        return List.copyOf(stdoutLines);
    }

    /** stdout lines that are not JSON-RPC 2.0 messages; must stay empty (FND-MCP-R2). */
    public List<String> nonJsonRpcLines() {
        final List<String> bad = new ArrayList<>();
        for (final String line : stdoutLines) {
            try {
                if (!"2.0".equals(JSON.readTree(line).path("jsonrpc").asString())) {
                    bad.add(line);
                }
            } catch (final JacksonException e) {
                bad.add(line);
            }
        }
        return bad;
    }

    /** Closes stdin and stops the server; waits briefly so trailing stdout is captured. */
    @Override
    public void close() {
        try {
            stdin.close();
        } catch (final IOException e) {
            // Already closed.
        }
        try {
            if (!process.waitFor(3, TimeUnit.SECONDS)) {
                process.destroy();
                if (!process.waitFor(5, TimeUnit.SECONDS)) {
                    process.destroyForcibly().waitFor(5, TimeUnit.SECONDS);
                }
            }
            Thread.sleep(100);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Text of the first content item of a {@code tools/call} result. */
    public static String text(final JsonNode toolResult) {
        return toolResult.path("content").path(0).path("text").asString();
    }
}
