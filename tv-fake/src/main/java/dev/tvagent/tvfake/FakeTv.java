package dev.tvagent.tvfake;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * In-process fake Samsung TV for tests. Imitates the REST endpoints measured on the real TVs
 * (docs/device/qn85c.md) with fictional values, on an ephemeral port. With
 * {@link Builder#remoteChannel} it also serves the TLS WebSocket remote-control channel; with
 * {@link Builder#wakeOnLan} it receives Wake-on-LAN magic packets and comes on after them.
 */
public final class FakeTv implements AutoCloseable {

    /** Endpoints the fake serves; faults are scripted per endpoint. */
    public enum Endpoint { DEVICE_INFO, APP_STATUS }

    /** State of an app as reported by {@code GET /api/v2/applications/{id}}. */
    public record App(String name, boolean running, boolean visible, String version) {
    }

    /** How the TV answers a client that does not present the granted token. */
    public enum PromptAnswer {
        /** The user accepts: {@code ms.channel.connect} with the token. */
        ACCEPT,
        /** The user denies: {@code ms.channel.unauthorized}, then a Close frame. */
        DENY,
        /** Nobody answers: nothing is sent. */
        NO_ANSWER,
        /** The TV sends a Close frame without any event. */
        CLOSE,
        /** The TCP connection ends without a Close frame. */
        DROP,
        /** The TV lets the client in but sends no token (like TVs without token support). */
        ACCEPT_WITHOUT_TOKEN
    }

    /** One WebSocket connection to the remote channel, as the fake saw it. */
    public static final class ChannelConnection {
        private final String clientName;
        private final String token;
        private final List<String> messages = new java.util.concurrent.CopyOnWriteArrayList<>();
        private volatile boolean closed;

        ChannelConnection(final String clientName, final String token) {
            this.clientName = clientName;
            this.token = token;
        }

        /** The decoded {@code name} query parameter. */
        public String clientName() {
            return clientName;
        }

        /** The {@code token} query parameter, or {@code null} when absent. */
        public String token() {
            return token;
        }

        /** Text messages the client sent, in order (live list). */
        public List<String> messages() {
            return messages;
        }

        /** Whether the connection has ended. */
        public boolean closed() {
            return closed;
        }

        void markClosed() {
            closed = true;
        }

        @Override
        public String toString() {
            return "ChannelConnection[clientName=" + clientName + ", closed=" + closed + "]";
        }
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
    private final InetSocketAddress address;
    private final FakeRemoteChannel channel;
    private final FakeCertificate certificate;
    private final String token;
    private final Duration bootTime;
    private final DatagramSocket wolSocket;
    private final List<byte[]> wolPackets = new CopyOnWriteArrayList<>();
    private final AtomicBoolean waking = new AtomicBoolean();
    private volatile HttpServer server;
    private volatile boolean online = true;
    private volatile boolean closed;

    private FakeTv(final Map<String, String> device, final Map<String, App> apps, final Builder builder) {
        this.device = device;
        this.apps = apps;
        this.certificate = builder.certificate;
        this.token = builder.token;
        this.channel = builder.channelAnswer == null ? null
                : new FakeRemoteChannel(builder.certificate, builder.token, builder.channelAnswer,
                builder.promptDelay, executor);
        for (final Endpoint endpoint : Endpoint.values()) {
            faults.put(endpoint, new Faults());
        }
        // Implements: FND-FAKE-R1
        server = startServer(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
        address = server.getAddress();
        bootTime = builder.bootTime;
        if (bootTime == null) {
            wolSocket = null;
        } else {
            try {
                wolSocket = new DatagramSocket(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
            } catch (final SocketException e) {
                server.stop(0);
                throw new UncheckedIOException("Cannot open the fake TV's Wake-on-LAN port", e);
            }
            executor.submit(this::receiveMagicPackets);
        }
    }

    private HttpServer startServer(final InetSocketAddress bindTo) {
        final HttpServer started;
        try {
            started = HttpServer.create(bindTo, 0);
        } catch (final IOException e) {
            throw new UncheckedIOException("Cannot start the fake TV", e);
        }
        started.createContext("/", this::handle);
        started.setExecutor(executor);
        started.start();
        return started;
    }

    public static Builder builder() {
        return new Builder();
    }

    /** Host the fake listens on (loopback). */
    public String host() {
        return address.getAddress().getHostAddress();
    }

    /** Port of the REST API (the real TV uses 8001); it stays the same while the fake is offline. */
    public int restPort() {
        return address.getPort();
    }

    /** Loopback UDP port that receives Wake-on-LAN packets (the client sends to port 9 of real TVs, TV-WOL-R1). */
    public int wolPort() {
        if (wolSocket == null) {
            throw new IllegalStateException("Start the fake with Builder.wakeOnLan(...) to receive magic packets");
        }
        return wolSocket.getLocalPort();
    }

    /** Every UDP packet received on {@link #wolPort()} so far, in order, magic or not. */
    public List<byte[]> wolPackets() {
        return wolPackets.stream().map(byte[]::clone).toList();
    }

    /** Changes the {@code PowerState} that device info reports from now on. */
    public FakeTv powerState(final String value) {
        synchronized (device) {
            device.put("PowerState", value);
        }
        return this;
    }

    /** Port of the TLS remote-control channel (the real TV uses 8002). */
    public int wsPort() {
        return requireChannel().port();
    }

    /** The token this fake grants on pairing (the current one after {@link #reissueToken()}). */
    public String token() {
        return channel == null ? token : channel.token();
    }

    /** The next client that presents the granted token gets a new token in {@code ms.channel.connect}. */
    public FakeTv reissueToken() {
        requireChannel().reissueToken();
        return this;
    }

    /** The certificate the remote channel presents. */
    public FakeCertificate certificate() {
        return certificate;
    }

    /** WebSocket connections to the remote channel so far, in order. */
    public List<ChannelConnection> channelConnections() {
        return requireChannel().connections();
    }

    /** Changes how the pairing prompt is answered for following connections. */
    public FakeTv promptAnswer(final PromptAnswer answer) {
        requireChannel().answer(answer);
        return this;
    }

    /** Time the user takes to answer the prompt. */
    public FakeTv promptDelay(final Duration delay) {
        requireChannel().promptDelay(delay);
        return this;
    }

    private FakeRemoteChannel requireChannel() {
        if (channel == null) {
            throw new IllegalStateException("Start the fake with Builder.remoteChannel(...) to use the channel");
        }
        return channel;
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
    public synchronized FakeTv goOffline() {
        if (online) {
            online = false;
            server.stop(0);
            if (channel != null) {
                channel.close();
            }
        }
        return this;
    }

    /**
     * Listens again on the same port, as a TV that was turned on. Only the REST API comes back, so a
     * fake with a remote channel cannot go online again.
     */
    public synchronized FakeTv goOnline() {
        if (channel != null) {
            throw new IllegalStateException("A fake with a remote channel cannot go online again");
        }
        if (closed) {
            throw new IllegalStateException("The fake is closed");
        }
        if (!online) {
            server = startServer(address);
            online = true;
        }
        return this;
    }

    @Override
    public void close() {
        synchronized (this) {
            closed = true;
            goOffline();
        }
        if (wolSocket != null) {
            wolSocket.close();
        }
        executor.shutdownNow();
    }

    private void receiveMagicPackets() {
        final byte[] buffer = new byte[1_024];
        while (!wolSocket.isClosed()) {
            final DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                wolSocket.receive(packet);
            } catch (final IOException e) {
                return;
            }
            final byte[] data = Arrays.copyOf(packet.getData(), packet.getLength());
            wolPackets.add(data);
            if (Arrays.equals(data, magicPacket()) && waking.compareAndSet(false, true)) {
                executor.submit(this::wake);
            }
        }
    }

    /** After the boot time the TV is on: listening, with {@code PowerState} {@code on}. */
    private void wake() {
        try {
            Thread.sleep(bootTime);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        synchronized (this) {
            if (!closed) {
                powerState("on");
                goOnline();
            }
        }
        waking.set(false);
    }

    /** The magic packet for this fake's {@code wifiMac}: 6 bytes 0xFF, then the MAC 16 times. */
    private byte[] magicPacket() {
        final String wifiMac;
        synchronized (device) {
            wifiMac = device.get("wifiMac");
        }
        final byte[] mac = HexFormat.of().parseHex(wifiMac.replace(":", "").replace("-", ""));
        final byte[] packet = new byte[6 + 16 * mac.length];
        Arrays.fill(packet, 0, 6, (byte) 0xFF);
        for (int i = 0; i < 16; i++) {
            System.arraycopy(mac, 0, packet, 6 + i * mac.length, mac.length);
        }
        return packet;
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
        final Map<String, String> dev;
        synchronized (device) {
            dev = new LinkedHashMap<>(device);
        }
        final String id = dev.get("id");
        final String isSupport = Json.object(new LinkedHashMap<>(Map.of(
                "DMP_available", "true",
                "TokenAuthSupport", dev.get("TokenAuthSupport"),
                "remote_available", "true")));
        final Map<String, String> top = new LinkedHashMap<>();
        top.put("id", id);
        top.put("isSupport", isSupport);
        top.put("name", dev.get("name"));
        top.put("remote", "1.0");
        top.put("type", "Samsung SmartTV");
        top.put("uri", "http://" + host() + ":" + restPort() + "/api/v2/");
        top.put("version", dev.get("apiVersion"));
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
        private PromptAnswer channelAnswer;
        private FakeCertificate certificate = FakeCertificate.FIRST;
        private String token = String.valueOf(10_000_000 + new java.security.SecureRandom().nextInt(90_000_000));
        private Duration promptDelay = Duration.ZERO;
        private Duration bootTime;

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

        /** Serves the TLS remote-control channel; new clients' prompts get {@code answer}. */
        public Builder remoteChannel(final PromptAnswer answer) {
            this.channelAnswer = answer;
            return this;
        }

        /** Certificate of the remote channel (default {@link FakeCertificate#FIRST}). */
        public Builder certificate(final FakeCertificate value) {
            this.certificate = value;
            return this;
        }

        /** Token granted on pairing (default: random 8 digits, like the real TVs' tokens). */
        public Builder token(final String value) {
            this.token = value;
            return this;
        }

        public Builder promptDelay(final Duration value) {
            this.promptDelay = value;
            return this;
        }

        /**
         * Receives Wake-on-LAN packets on a loopback UDP port; {@code bootTime} after a magic packet
         * for {@code wifiMac} the fake is online with {@code PowerState} {@code on}.
         */
        public Builder wakeOnLan(final Duration value) {
            this.bootTime = value;
            return this;
        }

        public FakeTv start() {
            return new FakeTv(new LinkedHashMap<>(device), new LinkedHashMap<>(apps), this);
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
