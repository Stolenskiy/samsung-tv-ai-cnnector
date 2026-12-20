package dev.tvagent.tv;

import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** An open remote channel to one TV. Not thread-safe; close it when done. */
public final class ChannelSession implements AutoCloseable {

    private static final Duration SEND_TIMEOUT = Duration.ofSeconds(5);

    private final HttpClient http;
    private final WebSocket socket;
    private final BlockingQueue<RemoteChannel.Event> events;

    ChannelSession(final HttpClient http, final WebSocket socket, final BlockingQueue<RemoteChannel.Event> events) {
        this.http = http;
        this.socket = socket;
        this.events = events;
    }

    /** Sends one JSON text message. */
    public void send(final String json) {
        try {
            socket.sendText(json, true).get(SEND_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while sending to the TV", e);
        } catch (final ExecutionException | TimeoutException e) {
            throw new IllegalStateException("Sending to the TV failed: " + e.getClass().getSimpleName(), e);
        }
    }

    /** The next text message from the TV within {@code wait}; empty on timeout or when the channel closed. */
    public Optional<String> nextMessage(final Duration wait) {
        try {
            final RemoteChannel.Event event = events.poll(wait.toMillis(), TimeUnit.MILLISECONDS);
            return event instanceof RemoteChannel.Event.Text(final String text) ? Optional.of(text) : Optional.empty();
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    @Override
    public void close() {
        try {
            if (!socket.isOutputClosed()) {
                socket.sendClose(WebSocket.NORMAL_CLOSURE, "").get(1, TimeUnit.SECONDS);
            }
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (final ExecutionException | TimeoutException e) {
            // closing anyway
        } finally {
            socket.abort();
            http.close();
        }
    }
}
