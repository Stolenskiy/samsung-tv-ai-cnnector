package dev.tvagent.tvfake;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * In-process fake Samsung TV for tests. Imitates the REST endpoints measured on the real TVs
 * (docs/device/qn85c.md) with fictional values, on an ephemeral port.
 */
public final class FakeTv implements AutoCloseable {

    /** Endpoints the fake serves; faults are scripted per endpoint. */
    public enum Endpoint { DEVICE_INFO, APP_STATUS }

    /** State of an app as reported by {@code GET /api/v2/applications/{id}}. */
    public record App(String name, boolean running, boolean visible, String version) {
    }

    /** One request as received by the fake. */
    public record RecordedRequest(String method, String path, String query, Map<String, List<String>> headers,
                                  String body) {
    }

    private static final String NOT_FOUND_BODY = "{\"code\":404,\"message\":\"Not found error.\",\"status\":404}";

    private final Map<String, String> device;
    private final Map<String, App> apps;
    private final Map<Endpoint, Faults> faults = new EnumMap<>(Endpoint.class);
    private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final HttpServer server;
    private volatile boolean online = true;

    private FakeTv(final Map<String, String> device, final Map<String, App> apps) {
        this.device = device;
        this.apps = apps;
        for (final Endpoint endpoint : Endpoint.values()) {
            faults.put(endpoint, new Faults());
        }
        try {
            // Implements: FND-FAKE-R1
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (final IOException e) {
            throw new UncheckedIOException("Cannot start the fake TV", e);
        }
        server.createContext("/", this::handle);
        server.setExecutor(executor);
        server.start();
    }

    public static Builder builder() {
        return new Builder();
    }

    /** Host the fake listens on (loopback). */
    public String host() {
        return server.getAddress().getAddress().getHostAddress();
    }

    /** Port of the REST API (the real TV uses 8001). */
    public int restPort() {
        return server.getAddress().getPort();
    }

    /** All requests received so far, in order. */
    // Implements: FND-FAKE-R5
    public List<RecordedRequest> requests() {
        return List.copyOf(requests);
    }

    /** Waits {@code delay} before answering every following request to {@code endpoint}. */
    // Implements: FND-FAKE-R4
    public FakeTv delay(final Endpoint endpoint, final Duration delay) {
        faults.get(endpoint).delay = delay;
        return this;
    }

    /** Answers the next {@code times} requests to {@code endpoint} with {@code status} and no body. */
    public FakeTv failNext(final Endpoint endpoint, final int status, final int times) {
        final Faults f = faults.get(endpoint);
        synchronized (f) {
            f.failStatus = status;
            f.failRemaining = times;
        }
        return this;
    }

    /** Answers the next {@code times} requests to {@code endpoint} with 200 and an empty body. */
    public FakeTv emptyBodyNext(final Endpoint endpoint, final int times) {
        final Faults f = faults.get(endpoint);
        synchronized (f) {
            f.emptyRemaining = times;
        }
        return this;
    }

    /** Stops listening: the port refuses connections from now on, as a TV that is off. */
    public FakeTv goOffline() {
        if (online) {
            online = false;
            server.stop(0);
        }
        return this;
    }

    @Override
    public void close() {
        goOffline();
        executor.shutdownNow();
    }

    private void handle(final HttpExchange exchange) throws IOException {
        try (exchange) {
            final String body = readBody(exchange.getRequestBody());
            final String path = exchange.getRequestURI().getPath();
            requests.add(new RecordedRequest(exchange.getRequestMethod(), path,
                    exchange.getRequestURI().getRawQuery(), Map.copyOf(exchange.getRequestHeaders()), body));

            final boolean isGet = "GET".equals(exchange.getRequestMethod());
            if (isGet && ("/api/v2/".equals(path) || "/api/v2".equals(path))) {
                respond(exchange, Endpoint.DEVICE_INFO, 200, deviceInfoJson());
            } else if (isGet && path.startsWith("/api/v2/applications/") && path.length() > "/api/v2/applications/".length()) {
                final String appId = path.substring("/api/v2/applications/".length());
                final App app = apps.get(appId);
                if (app == null) {
                    respond(exchange, Endpoint.APP_STATUS, 404, NOT_FOUND_BODY);
                } else {
                    respond(exchange, Endpoint.APP_STATUS, 200, appJson(appId, app));
                }
            } else {
                send(exchange, 404, NOT_FOUND_BODY);
            }
        }
    }

    private void respond(final HttpExchange exchange, final Endpoint endpoint, final int status, final String body)
            throws IOException {
        final Faults f = faults.get(endpoint);
        final Duration delay = f.delay;
        if (!delay.isZero()) {
            try {
                Thread.sleep(delay);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        synchronized (f) {
            if (f.failRemaining > 0) {
                f.failRemaining--;
                send(exchange, f.failStatus, "");
                return;
            }
            if (f.emptyRemaining > 0) {
                f.emptyRemaining--;
                send(exchange, 200, "");
                return;
            }
        }
        send(exchange, status, body);
    }

    private static void send(final HttpExchange exchange, final int status, final String body) throws IOException {
        final byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        }
    }

    private static String readBody(final InputStream in) throws IOException {
        return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }

    // Implements: FND-FAKE-R2
    private String deviceInfoJson() {
        final String id = device.get("id");
        final String isSupport = Json.object(new LinkedHashMap<>(Map.of(
                "DMP_available", "true",
                "TokenAuthSupport", device.get("TokenAuthSupport"),
                "remote_available", "true")));
        final Map<String, String> top = new LinkedHashMap<>();
        top.put("id", id);
        top.put("isSupport", isSupport);
        top.put("name", device.get("name"));
        top.put("remote", "1.0");
        top.put("type", "Samsung SmartTV");
        top.put("uri", "http://" + host() + ":" + restPort() + "/api/v2/");
        top.put("version", device.get("apiVersion"));
        final Map<String, String> dev = new LinkedHashMap<>(device);
        dev.remove("apiVersion");
        dev.put("ip", host());
        return "{\"device\":" + Json.object(dev) + "," + Json.members(top) + "}";
    }

    // Implements: FND-FAKE-R3
    private static String appJson(final String appId, final App app) {
        return "{\"id\":" + Json.quote(appId) + ",\"name\":" + Json.quote(app.name())
                + ",\"running\":" + app.running() + ",\"version\":" + Json.quote(app.version())
                + ",\"visible\":" + app.visible() + "}";
    }

    private static final class Faults {
        private volatile Duration delay = Duration.ZERO;
        private int failStatus;
        private int failRemaining;
        private int emptyRemaining;
    }

    /** Builder with fictional defaults (no real identifiers). */
    public static final class Builder {
        private final Map<String, String> device = new LinkedHashMap<>();
        private final Map<String, App> apps = new LinkedHashMap<>();

        private Builder() {
            device.put("FrameTVSupport", "false");
            device.put("GamePadSupport", "true");
            device.put("ImeSyncedSupport", "true");
            device.put("Language", "uk_UA");
            device.put("OS", "Tizen");
            device.put("PowerState", "on");
            device.put("TokenAuthSupport", "true");
            device.put("VoiceSupport", "true");
            device.put("countryCode", "UA");
            device.put("description", "Samsung DTV RCR");
            device.put("developerIP", "0.0.0.0");
            device.put("developerMode", "0");
            device.put("duid", "uuid:00000000-0000-4000-8000-000000000000");
            device.put("firmwareVersion", "Unknown");
            device.put("id", "uuid:00000000-0000-4000-8000-000000000000");
            device.put("model", "23_FAKE_QTV");
            device.put("modelName", "QE00FAKE0AAXXX");
            device.put("name", "Fake TV 65");
            device.put("networkType", "wireless");
            device.put("resolution", "3840x2160");
            device.put("type", "Samsung SmartTV");
            device.put("udn", "uuid:00000000-0000-4000-8000-000000000000");
            device.put("wifiMac", "00:00:5E:00:53:00");
            device.put("apiVersion", "2.0.25");
        }

        public Builder modelName(final String value) {
            return device("modelName", value);
        }

        public Builder modelCode(final String value) {
            return device("model", value);
        }

        public Builder name(final String value) {
            return device("name", value);
        }

        public Builder powerState(final String value) {
            return device("PowerState", value);
        }

        /** Sets any field of the {@code device} object; {@code apiVersion} sets the top-level version. */
        public Builder device(final String field, final String value) {
            device.put(field, value);
            return this;
        }

        public Builder app(final String appId, final App app) {
            apps.put(appId, app);
            return this;
        }

        public FakeTv start() {
            return new FakeTv(new LinkedHashMap<>(device), new LinkedHashMap<>(apps));
        }
    }

    /** Minimal JSON writing for flat string maps; the fake stays dependency-free (FND-FAKE-R6). */
    static final class Json {
        private Json() {
        }

        static String object(final Map<String, String> fields) {
            return "{" + members(fields) + "}";
        }

        static String members(final Map<String, String> fields) {
            final List<String> parts = new ArrayList<>();
            for (final Map.Entry<String, String> e : fields.entrySet()) {
                parts.add(quote(e.getKey()) + ":" + quote(e.getValue()));
            }
            return String.join(",", parts);
        }

        static String quote(final String value) {
            final StringBuilder sb = new StringBuilder("\"");
            for (final char c : value.toCharArray()) {
                switch (c) {
                    case '"' -> sb.append("\\\"");
                    case '\\' -> sb.append("\\\\");
                    case '\n' -> sb.append("\\n");
                    case '\r' -> sb.append("\\r");
                    case '\t' -> sb.append("\\t");
                    default -> {
                        if (c < 0x20) {
                            sb.append(String.format("\\u%04x", (int) c));
                        } else {
                            sb.append(c);
                        }
                    }
                }
            }
            return sb.append('"').toString();
        }
    }
}
