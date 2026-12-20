package dev.tvagent.tvfake;

import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;

/**
 * The TV's remote-control channel: a TLS WebSocket server (RFC 6455, JDK only) at
 * {@code /api/v2/channels/samsung.remote.control}. A client that sends the granted token is let
 * in at once; any other client gets the scripted answer to the pairing prompt (F-TV-001 plan
 * step 1; protocol per samsungtvws 3.0.7 {@code connection.py}).
 */
final class FakeRemoteChannel implements AutoCloseable {

    static final String PATH = "/api/v2/channels/samsung.remote.control";
    private static final String WEBSOCKET_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    private static final int OP_CONTINUATION = 0x0;
    private static final int OP_TEXT = 0x1;
    private static final int OP_CLOSE = 0x8;
    private static final int OP_PING = 0x9;
    private static final int OP_PONG = 0xA;

    private final SSLServerSocket server;
    private final ExecutorService executor;
    private volatile String token;
    private volatile boolean reissue;
    private final List<FakeTv.ChannelConnection> connections = new CopyOnWriteArrayList<>();
    private final Set<Socket> sockets = ConcurrentHashMap.newKeySet();
    private volatile FakeTv.PromptAnswer answer;
    private volatile Duration promptDelay;

    FakeRemoteChannel(final FakeCertificate certificate, final String token, final FakeTv.PromptAnswer answer,
                      final Duration promptDelay, final ExecutorService executor) {
        this.token = token;
        this.answer = answer;
        this.promptDelay = promptDelay;
        this.executor = executor;
        try {
            server = (SSLServerSocket) certificate.serverContext().getServerSocketFactory()
                    .createServerSocket(0, 50, InetAddress.getLoopbackAddress());
        } catch (final IOException e) {
            throw new UncheckedIOException("Cannot start the fake remote channel", e);
        }
        executor.submit(this::acceptLoop);
    }

    int port() {
        return server.getLocalPort();
    }

    List<FakeTv.ChannelConnection> connections() {
        return List.copyOf(connections);
    }

    String token() {
        return token;
    }

    void reissueToken() {
        reissue = true;
    }

    void answer(final FakeTv.PromptAnswer value) {
        answer = value;
    }

    void promptDelay(final Duration value) {
        promptDelay = value;
    }

    @Override
    public void close() {
        try {
            server.close();
        } catch (final IOException e) {
            // closing anyway
        }
        for (final Socket socket : sockets) {
            closeQuietly(socket);
        }
    }

    private void acceptLoop() {
        while (!server.isClosed()) {
            try {
                final SSLSocket socket = (SSLSocket) server.accept();
                sockets.add(socket);
                if (server.isClosed()) {
                    closeQuietly(socket);
                    return;
                }
                executor.submit(() -> serve(socket));
            } catch (final IOException e) {
                return;
            }
        }
    }

    private void serve(final SSLSocket socket) {
        FakeTv.ChannelConnection connection = null;
        try (socket) {
            final InputStream in = new BufferedInputStream(socket.getInputStream());
            final OutputStream out = socket.getOutputStream();
            final String head = readHead(in);
            if (head == null) {
                return;
            }
            final String[] lines = head.split("\r\n");
            final String[] requestLine = lines[0].split(" ");
            final Map<String, String> headers = new HashMap<>();
            for (int i = 1; i < lines.length; i++) {
                final int colon = lines[i].indexOf(':');
                if (colon > 0) {
                    headers.put(lines[i].substring(0, colon).strip().toLowerCase(Locale.ROOT),
                            lines[i].substring(colon + 1).strip());
                }
            }
            final String target = requestLine.length > 1 ? requestLine[1] : "";
            final int question = target.indexOf('?');
            final String path = question < 0 ? target : target.substring(0, question);
            final Map<String, String> query = parseQuery(question < 0 ? "" : target.substring(question + 1));
            final String key = headers.get("sec-websocket-key");
            if (!PATH.equals(path) || key == null) {
                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        .getBytes(StandardCharsets.US_ASCII));
                out.flush();
                return;
            }
            out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                    + "Sec-WebSocket-Accept: " + acceptKey(key) + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.flush();
            final String sentToken = query.get("token") == null ? null
                    : URLDecoder.decode(query.get("token"), StandardCharsets.UTF_8);
            final FakeTv.ChannelConnection current = new FakeTv.ChannelConnection(decodeName(query.get("name")),
                    sentToken);
            connection = current;
            connections.add(current);
            final FrameWriter writer = new FrameWriter(out);
            executor.submit(() -> answerPairing(socket, writer, sentToken));
            readFrames(new DataInputStream(in), writer, current);
        } catch (final IOException e) {
            // the client went away
        } finally {
            sockets.remove(socket);
            if (connection != null) {
                connection.markClosed();
            }
        }
    }

    private void answerPairing(final Socket socket, final FrameWriter writer, final String sentToken) {
        try {
            if (token.equals(sentToken)) {
                if (reissue) {
                    reissue = false;
                    token = String.valueOf(ThreadLocalRandom.current().nextInt(10_000_000, 100_000_000));
                    writer.text(connectEvent(true));
                } else {
                    writer.text(connectEvent(false));
                }
                return;
            }
            final FakeTv.PromptAnswer current = answer;
            if (current != FakeTv.PromptAnswer.NO_ANSWER) {
                Thread.sleep(promptDelay);
            }
            switch (current) {
                case ACCEPT -> writer.text(connectEvent(true));
                case ACCEPT_WITHOUT_TOKEN -> writer.text(connectEvent(false));
                case DENY -> {
                    writer.text("{\"event\":\"ms.channel.unauthorized\"}");
                    writer.close(1000);
                    executor.submit(() -> closeLater(socket));
                }
                case CLOSE -> {
                    writer.close(1000);
                    executor.submit(() -> closeLater(socket));
                }
                case DROP -> closeQuietly(socket);
                case NO_ANSWER -> {
                    // the prompt stays on the screen; nothing is sent
                }
            }
        } catch (final IOException e) {
            // the client went away
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private String connectEvent(final boolean withToken) {
        return "{\"data\":{\"clients\":[],\"id\":\"" + UUID.randomUUID() + "\""
                + (withToken ? ",\"token\":\"" + token + "\"" : "") + "},\"event\":\"ms.channel.connect\"}";
    }

    private static void readFrames(final DataInputStream in, final FrameWriter writer,
                                   final FakeTv.ChannelConnection connection) throws IOException {
        final ByteArrayOutputStream message = new ByteArrayOutputStream();
        while (true) {
            final int first;
            try {
                first = in.readUnsignedByte();
            } catch (final EOFException e) {
                return;
            }
            final boolean fin = (first & 0x80) != 0;
            final int opcode = first & 0x0F;
            final int second = in.readUnsignedByte();
            long length = second & 0x7F;
            if (length == 126) {
                length = in.readUnsignedShort();
            } else if (length == 127) {
                length = in.readLong();
            }
            final byte[] mask = new byte[4];
            if ((second & 0x80) != 0) {
                in.readFully(mask);
            }
            final byte[] payload = new byte[Math.toIntExact(length)];
            in.readFully(payload);
            for (int i = 0; i < payload.length; i++) {
                payload[i] ^= mask[i % 4];
            }
            switch (opcode) {
                case OP_TEXT, OP_CONTINUATION -> {
                    message.write(payload);
                    if (fin) {
                        connection.messages().add(message.toString(StandardCharsets.UTF_8));
                        message.reset();
                    }
                }
                case OP_PING -> writer.frame(OP_PONG, payload);
                case OP_CLOSE -> {
                    writer.close(1000);
                    return;
                }
                default -> {
                    // binary and pong frames are ignored
                }
            }
        }
    }

    private static String readHead(final InputStream in) throws IOException {
        final ByteArrayOutputStream head = new ByteArrayOutputStream();
        int matched = 0;
        final byte[] end = {'\r', '\n', '\r', '\n'};
        while (matched < end.length) {
            final int b = in.read();
            if (b < 0 || head.size() > 16_384) {
                return null;
            }
            head.write(b);
            matched = b == end[matched] ? matched + 1 : (b == '\r' ? 1 : 0);
        }
        return head.toString(StandardCharsets.US_ASCII);
    }

    private static Map<String, String> parseQuery(final String query) {
        final Map<String, String> values = new HashMap<>();
        for (final String part : query.split("&")) {
            final int equals = part.indexOf('=');
            if (equals > 0) {
                values.put(part.substring(0, equals), part.substring(equals + 1));
            }
        }
        return values;
    }

    private static String decodeName(final String base64) {
        if (base64 == null) {
            return null;
        }
        try {
            return new String(Base64.getDecoder().decode(base64), StandardCharsets.UTF_8);
        } catch (final IllegalArgumentException e) {
            return "<not base64: " + base64 + ">";
        }
    }

    private static String acceptKey(final String key) {
        try {
            final byte[] digest = MessageDigest.getInstance("SHA-1")
                    .digest((key + WEBSOCKET_GUID).getBytes(StandardCharsets.US_ASCII));
            return Base64.getEncoder().encodeToString(digest);
        } catch (final NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void closeLater(final Socket socket) {
        try {
            Thread.sleep(Duration.ofSeconds(2));
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        closeQuietly(socket);
    }

    private static void closeQuietly(final Socket socket) {
        try {
            socket.close();
        } catch (final IOException e) {
            // closing anyway
        }
    }

    /** Writes unmasked server frames; one writer per connection, safe for concurrent use. */
    private static final class FrameWriter {
        private final OutputStream out;
        private boolean closeSent;

        FrameWriter(final OutputStream out) {
            this.out = out;
        }

        void text(final String text) throws IOException {
            frame(OP_TEXT, text.getBytes(StandardCharsets.UTF_8));
        }

        /** Sends one Close frame; later calls do nothing (RFC 6455 section 5.5.1). */
        synchronized void close(final int code) throws IOException {
            if (!closeSent) {
                closeSent = true;
                frame(OP_CLOSE, new byte[] {(byte) (code >> 8), (byte) code});
            }
        }

        synchronized void frame(final int opcode, final byte[] payload) throws IOException {
            out.write(0x80 | opcode);
            if (payload.length < 126) {
                out.write(payload.length);
            } else if (payload.length < 65_536) {
                out.write(126);
                out.write(payload.length >> 8);
                out.write(payload.length);
            } else {
                out.write(127);
                for (int shift = 56; shift >= 0; shift -= 8) {
                    out.write((int) ((long) payload.length >> shift));
                }
            }
            out.write(payload);
            out.flush();
        }
    }
}
