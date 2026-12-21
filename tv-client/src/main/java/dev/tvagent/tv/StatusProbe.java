package dev.tvagent.tv;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Objects;

/**
 * Read-only reachability probe: {@code GET http://<host>:<restPort>/api/v2/}. Never opens a
 * WebSocket and never changes anything on the TV.
 */
public final class StatusProbe {

    private static final System.Logger LOG = System.getLogger(StatusProbe.class.getName());
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final HttpClient http;
    private final Duration timeout;

    public StatusProbe(final Duration timeout) {
        this.timeout = Objects.requireNonNull(timeout, "timeout");
        this.http = HttpClient.newBuilder()
                .connectTimeout(timeout)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    // Implements: TV-STATUS-R3, TV-STATUS-R4, TV-STATUS-R6
    public StatusResult probe(final TvTarget target) {
        final long start = System.nanoTime();
        StatusResult result = attempt(target, start);
        if (result instanceof StatusResult.Unreachable first) {
            LOG.log(System.Logger.Level.DEBUG, "Status probe of {0} failed once ({1}: {2}), retrying",
                    target.id(), first.reason(), first.detail());
            result = attempt(target, start);
        }
        return result;
    }

    /** One request without the retry of {@link #probe}: for polling, where the next poll is the retry. */
    public StatusResult probeOnce(final TvTarget target) {
        return attempt(target, System.nanoTime());
    }

    private StatusResult attempt(final TvTarget target, final long start) {
        try {
            // Inside the try: a malformed host must give a result for this TV, not fail the call.
            final URI uri = URI.create("http://" + target.uriHost() + ":" + target.restPort() + "/api/v2/");
            final HttpRequest request = HttpRequest.newBuilder(uri).timeout(timeout).GET().build();
            final HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                return unreachable(StatusResult.Reason.BAD_RESPONSE, "HTTP " + response.statusCode(), start);
            }
            return parse(response.body(), start);
        } catch (final HttpTimeoutException e) {
            return unreachable(StatusResult.Reason.TIMEOUT, "no answer within " + timeout.toMillis() + " ms", start);
        } catch (final ConnectException e) {
            return unreachable(StatusResult.Reason.REFUSED, messageOf(e), start);
        } catch (final UnknownHostException e) {
            return unreachable(StatusResult.Reason.UNKNOWN_HOST, messageOf(e), start);
        } catch (final NoRouteToHostException e) {
            return unreachable(StatusResult.Reason.TIMEOUT, "no route to host", start);
        } catch (final IOException e) {
            return unreachable(StatusResult.Reason.IO_ERROR, messageOf(e), start);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            return unreachable(StatusResult.Reason.IO_ERROR, "interrupted", start);
        } catch (final IllegalArgumentException e) {
            return unreachable(StatusResult.Reason.UNKNOWN_HOST, "invalid host: " + target.host(), start);
        }
    }

    private static StatusResult parse(final String body, final long start) {
        if (body == null || body.isBlank()) {
            return unreachable(StatusResult.Reason.BAD_RESPONSE, "empty body", start);
        }
        final JsonNode root;
        try {
            root = JSON.readTree(body);
        } catch (final JacksonException e) {
            return unreachable(StatusResult.Reason.BAD_RESPONSE, "not JSON", start);
        }
        final JsonNode device = root.path("device");
        if (!device.isObject()) {
            return unreachable(StatusResult.Reason.BAD_RESPONSE, "no device object", start);
        }
        final DeviceInfo info = new DeviceInfo(
                text(device, "modelName"),
                text(device, "model"),
                unescapeHtml(text(device, "name")),
                text(device, "OS"),
                text(root, "version"),
                text(device, "PowerState"),
                text(device, "networkType"),
                "true".equalsIgnoreCase(text(device, "TokenAuthSupport")));
        return new StatusResult.Reachable(info, millisSince(start));
    }

    private static String text(final JsonNode node, final String field) {
        final JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asString();
    }

    /**
     * Some TVs return the name HTML-escaped ({@code 55&quot; Neo QLED} on the 2024 and 2025 models,
     * docs/device/other-tvs.md); decode the basic entities so Claude reads the real name.
     */
    static String unescapeHtml(final String value) {
        if (value == null || value.indexOf('&') < 0) {
            return value;
        }
        return value.replace("&quot;", "\"").replace("&#34;", "\"").replace("&#39;", "'").replace("&apos;", "'")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&");
    }

    private static StatusResult unreachable(final StatusResult.Reason reason, final String detail, final long start) {
        return new StatusResult.Unreachable(reason, detail, millisSince(start));
    }

    private static long millisSince(final long start) {
        return Duration.ofNanos(System.nanoTime() - start).toMillis();
    }

    private static String messageOf(final Exception e) {
        final Throwable root = e.getCause() != null && e.getMessage() == null ? e.getCause() : e;
        return root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage();
    }
}
