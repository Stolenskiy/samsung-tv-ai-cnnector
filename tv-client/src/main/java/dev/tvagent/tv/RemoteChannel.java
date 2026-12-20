package dev.tvagent.tv;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.net.ssl.SSLException;
import java.net.ConnectException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * The TV's WebSocket remote-control channel
 * {@code wss://<tv>:8002/api/v2/channels/samsung.remote.control} (samsungtvws 3.0.7
 * {@code connection.py}). A client without a valid token causes an allow/deny prompt on the TV,
 * so only {@link #pair} may connect without one; {@link #connect} refuses (TV-PAIR-R8).
 */
public final class RemoteChannel {

    /** Name shown in the TV's prompt and in its Device Connection Manager. */
    public static final String CLIENT_NAME = "TV Agent";

    private static final String PATH = "/api/v2/channels/samsung.remote.control";
    private static final System.Logger LOG = System.getLogger(RemoteChannel.class.getName());
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Duration connectTimeout;
    private final Duration pairingTimeout;

    /**
     * @param connectTimeout limit for opening the connection, and for the TV to let a client
     *                       with a token in
     * @param pairingTimeout limit for the user to answer the prompt (TV-PAIR-R4)
     */
    public RemoteChannel(final Duration connectTimeout, final Duration pairingTimeout) {
        this.connectTimeout = connectTimeout;
        this.pairingTimeout = pairingTimeout;
    }

    /**
     * Pairs with the TV: connects with the stored token when there is one, otherwise without, so
     * the TV shows its prompt. With {@code existing} empty any certificate is accepted and recorded
     * (trust on first use). The connection is closed before returning.
     */
    // Implements: TV-PAIR-R1, TV-PAIR-R2, TV-PAIR-R3, TV-PAIR-R4, TV-PAIR-R5, TV-PAIR-R6
    public PairingResult pair(final TvTarget target, final Optional<Pairing> existing) {
        return switch (open(target, existing, pairingTimeout)) {
            case Opened.Success success -> {
                success.session().close();
                yield new PairingResult.Paired(success.pairing(), success.tokenIssued());
            }
            case Opened.Failure failure -> new PairingResult.Failed(failure.failure(), failure.detail());
        };
    }

    /** Opens the channel with the stored pairing; without one it returns {@code NotPaired} and sends nothing. */
    // Implements: TV-PAIR-R8
    public ChannelResult connect(final TvTarget target, final Optional<Pairing> pairing) {
        if (pairing.isEmpty()) {
            return new ChannelResult.NotPaired();
        }
        return switch (open(target, pairing, connectTimeout)) {
            case Opened.Success success -> new ChannelResult.Connected(success.session(), success.pairing());
            case Opened.Failure failure -> new ChannelResult.Failed(failure.failure(), failure.detail());
        };
    }

    /** Messages from the listener to the waiting caller. */
    sealed interface Event {
        record Text(String text) implements Event {
        }

        record Closed(int code) implements Event {
        }

        record Error(Throwable error) implements Event {
        }
    }

    private sealed interface Opened {
        record Success(ChannelSession session, Pairing pairing, boolean tokenIssued) implements Opened {
        }

        record Failure(ChannelFailure failure, String detail) implements Opened {
        }
    }

    private Opened open(final TvTarget target, final Optional<Pairing> pairing, final Duration wait) {
        final String token = pairing.map(Pairing::token).orElse("");
        final TvCertificateTrust trust = new TvCertificateTrust(pairing.map(Pairing::certificateSha256).orElse(null));
        final URI uri;
        try {
            uri = URI.create("wss://" + target.uriHost() + ":" + target.wsPort() + PATH + "?name="
                    + Base64.getEncoder().encodeToString(CLIENT_NAME.getBytes(StandardCharsets.UTF_8))
                    + (token.isEmpty() ? "" : "&token=" + URLEncoder.encode(token, StandardCharsets.UTF_8)));
        } catch (final IllegalArgumentException e) {
            return new Opened.Failure(ChannelFailure.UNREACHABLE, "invalid host: " + target.host());
        }
        final HttpClient http = HttpClient.newBuilder().sslContext(trust.context()).connectTimeout(connectTimeout).build();
        final BlockingQueue<Event> events = new LinkedBlockingQueue<>();
        final CompletableFuture<WebSocket> opening = http.newWebSocketBuilder().connectTimeout(connectTimeout)
                .buildAsync(uri, new Listener(events));
        final WebSocket socket;
        try {
            socket = opening.get(connectTimeout.toMillis() + 2_000, TimeUnit.MILLISECONDS);
        } catch (final ExecutionException e) {
            http.shutdownNow();
            return connectFailure(e.getCause(), trust, token);
        } catch (final TimeoutException e) {
            opening.cancel(true);
            http.shutdownNow();
            return new Opened.Failure(ChannelFailure.UNREACHABLE, "no answer within " + connectTimeout.toMillis() + " ms");
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            opening.cancel(true);
            http.shutdownNow();
            return new Opened.Failure(ChannelFailure.UNREACHABLE, "interrupted");
        }
        final Opened result = awaitConnect(events, wait, token, trust);
        if (result instanceof Opened.Failure) {
            // Every failure closes the connection, the timeout included (TV-PAIR-R4).
            socket.abort();
            http.shutdownNow();
            return result;
        }
        final Opened.Success success = (Opened.Success) result;
        return new Opened.Success(new ChannelSession(http, socket, events), success.pairing(), success.tokenIssued());
    }

    private static Opened awaitConnect(final BlockingQueue<Event> events, final Duration wait, final String token,
                                       final TvCertificateTrust trust) {
        final long deadline = System.nanoTime() + wait.toNanos();
        while (true) {
            final Event event;
            try {
                final long left = deadline - System.nanoTime();
                event = left <= 0 ? null : events.poll(left, TimeUnit.NANOSECONDS);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
                return new Opened.Failure(ChannelFailure.UNREACHABLE, "interrupted");
            }
            switch (event) {
                case null -> {
                    return new Opened.Failure(ChannelFailure.TIMEOUT,
                            "the TV did not let the client in within " + wait.toSeconds() + " s");
                }
                case Event.Closed closed -> {
                    return new Opened.Failure(ChannelFailure.UNAUTHORIZED,
                            "the TV closed the connection before letting the client in (code " + closed.code() + ")");
                }
                case Event.Error error -> {
                    return new Opened.Failure(ChannelFailure.UNAUTHORIZED,
                            "the connection ended before the TV let the client in ("
                                    + describe(error.error(), token) + ")");
                }
                case Event.Text text -> {
                    final JsonNode message = parse(text.text());
                    final String name = message.path("event").asString("");
                    LOG.log(System.Logger.Level.DEBUG, "Remote channel event {0}", name);
                    switch (name) {
                        case "ms.channel.connect" -> {
                            final JsonNode issued = message.path("data").path("token");
                            final String newToken = issued.isString() || issued.isNumber() ? issued.asString() : "";
                            final String kept = newToken.isEmpty() ? token : newToken;
                            if (kept.isEmpty()) {
                                return new Opened.Failure(ChannelFailure.UNAUTHORIZED, "the TV let the client in "
                                        + "but issued no token; without one, later connections could show a prompt");
                            }
                            return new Opened.Success(null, new Pairing(kept, trust.presentedSha256()), !newToken.isEmpty());
                        }
                        case "ms.channel.unauthorized" -> {
                            return new Opened.Failure(ChannelFailure.UNAUTHORIZED,
                                    "the TV refused the client (prompt denied or client blocked)");
                        }
                        default -> {
                            // other events (ready, app updates) do not decide the connection; the
                            // deadline does
                        }
                    }
                }
            }
        }
    }

    private static JsonNode parse(final String text) {
        try {
            return JSON.readTree(text);
        } catch (final JacksonException e) {
            return JSON.createObjectNode();
        }
    }

    private Opened.Failure connectFailure(final Throwable cause, final TvCertificateTrust trust, final String token) {
        if (trust.changed()) {
            return new Opened.Failure(ChannelFailure.CERTIFICATE_CHANGED, "the TV presented certificate sha256 "
                    + abbreviate(trust.presentedSha256()) + " but pairing recorded " + abbreviate(trust.expectedSha256()));
        }
        return switch (cause) {
            case HttpTimeoutException e -> new Opened.Failure(ChannelFailure.UNREACHABLE,
                    "no answer within " + connectTimeout.toMillis() + " ms");
            case ConnectException e -> new Opened.Failure(ChannelFailure.UNREACHABLE, "connection refused");
            case WebSocketHandshakeException e -> new Opened.Failure(ChannelFailure.UNREACHABLE,
                    "the TV rejected the WebSocket handshake (HTTP " + e.getResponse().statusCode() + ")");
            case SSLException e -> new Opened.Failure(ChannelFailure.UNREACHABLE, "TLS failed: " + describe(e, token));
            default -> new Opened.Failure(ChannelFailure.UNREACHABLE, describe(cause, token));
        };
    }

    /** Exception text without the token (TV-TOKEN-R2). */
    // Implements: TV-TOKEN-R2
    private static String describe(final Throwable error, final String token) {
        final String message = error.getMessage() == null ? error.getClass().getSimpleName()
                : error.getClass().getSimpleName() + ": " + error.getMessage();
        return token.isEmpty() ? message
                : message.replace(token, "<hidden>").replace(URLEncoder.encode(token, StandardCharsets.UTF_8), "<hidden>");
    }

    private static String abbreviate(final String sha256) {
        return sha256 == null ? "none" : sha256.substring(0, Math.min(16, sha256.length())) + "…";
    }

    private static final class Listener implements WebSocket.Listener {
        private final BlockingQueue<Event> events;
        private final StringBuilder partial = new StringBuilder();

        Listener(final BlockingQueue<Event> events) {
            this.events = events;
        }

        @Override
        public CompletionStage<?> onText(final WebSocket webSocket, final CharSequence data, final boolean last) {
            partial.append(data);
            if (last) {
                events.add(new Event.Text(partial.toString()));
                partial.setLength(0);
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(final WebSocket webSocket, final int statusCode, final String reason) {
            events.add(new Event.Closed(statusCode));
            return null;
        }

        @Override
        public void onError(final WebSocket webSocket, final Throwable error) {
            events.add(new Event.Error(error));
        }
    }
}
