package dev.tvagent.tvfake;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.X509ExtendedTrustManager;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** The fake's remote channel (F-TV-001 plan step 1), checked with the JDK WebSocket client. */
class FakeRemoteChannelTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String NAME = Base64.getEncoder().encodeToString("TV Agent".getBytes(StandardCharsets.UTF_8));

    /** Test-only trust: accepts any certificate, so the fake itself is what is tested here. */
    private static final X509ExtendedTrustManager TRUST_ALL = new X509ExtendedTrustManager() {
        @Override public void checkClientTrusted(final X509Certificate[] c, final String a, final Socket s) { }
        @Override public void checkServerTrusted(final X509Certificate[] c, final String a, final Socket s) { }
        @Override public void checkClientTrusted(final X509Certificate[] c, final String a, final SSLEngine e) { }
        @Override public void checkServerTrusted(final X509Certificate[] c, final String a, final SSLEngine e) { }
        @Override public void checkClientTrusted(final X509Certificate[] c, final String a) { }
        @Override public void checkServerTrusted(final X509Certificate[] c, final String a) { }
        @Override public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    };

    private record Client(WebSocket socket, BlockingQueue<String> events) {
        String next(final Duration wait) throws InterruptedException {
            return events.poll(wait.toMillis(), TimeUnit.MILLISECONDS);
        }
    }

    private static Client connect(final FakeTv tv, final String token) throws Exception {
        final SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, new javax.net.ssl.TrustManager[] {TRUST_ALL}, null);
        final BlockingQueue<String> events = new LinkedBlockingQueue<>();
        final StringBuilder partial = new StringBuilder();
        final WebSocket.Listener listener = new WebSocket.Listener() {
            @Override
            public CompletionStage<?> onText(final WebSocket ws, final CharSequence data, final boolean last) {
                partial.append(data);
                if (last) {
                    events.add(partial.toString());
                    partial.setLength(0);
                }
                ws.request(1);
                return null;
            }

            @Override
            public CompletionStage<?> onClose(final WebSocket ws, final int code, final String reason) {
                events.add("CLOSED " + code);
                return null;
            }
        };
        final String uri = "wss://" + tv.host() + ":" + tv.wsPort() + "/api/v2/channels/samsung.remote.control?name="
                + NAME + (token == null ? "" : "&token=" + token);
        final WebSocket socket = HttpClient.newBuilder().sslContext(context).build().newWebSocketBuilder()
                .buildAsync(URI.create(uri), listener).get(10, TimeUnit.SECONDS);
        return new Client(socket, events);
    }

    private static String event(final String message) {
        final JsonNode node = JSON.readTree(message);
        return node.path("event").asString();
    }

    @Test
    @DisplayName("An accepted prompt sends ms.channel.connect with the token; the connection is recorded")
    void acceptGrantsToken() throws Exception {
        try (FakeTv tv = FakeTv.builder().remoteChannel(FakeTv.PromptAnswer.ACCEPT).token("11112222").start()) {
            final Client client = connect(tv, null);
            final String message = client.next(Duration.ofSeconds(5));
            assertThat(event(message)).isEqualTo("ms.channel.connect");
            assertThat(JSON.readTree(message).path("data").path("token").asString()).isEqualTo("11112222");
            client.socket().sendText("{\"method\":\"ms.remote.control\"}", true).get(5, TimeUnit.SECONDS);
            client.socket().sendClose(WebSocket.NORMAL_CLOSURE, "").get(5, TimeUnit.SECONDS);
            Thread.sleep(200);
            assertThat(tv.channelConnections()).singleElement().satisfies(c -> {
                assertThat(c.clientName()).isEqualTo("TV Agent");
                assertThat(c.token()).isNull();
                assertThat(c.messages()).containsExactly("{\"method\":\"ms.remote.control\"}");
            });
        }
    }

    @Test
    @DisplayName("The granted token connects without a prompt, even when new prompts would be denied")
    void tokenSkipsPrompt() throws Exception {
        try (FakeTv tv = FakeTv.builder().remoteChannel(FakeTv.PromptAnswer.DENY).token("33334444").start()) {
            final Client client = connect(tv, "33334444");
            final String message = client.next(Duration.ofSeconds(5));
            assertThat(event(message)).isEqualTo("ms.channel.connect");
            assertThat(JSON.readTree(message).path("data").has("token")).isFalse();
        }
    }

    @Test
    @DisplayName("A denied prompt sends ms.channel.unauthorized and closes; no answer sends nothing")
    void denyAndNoAnswer() throws Exception {
        try (FakeTv tv = FakeTv.builder().remoteChannel(FakeTv.PromptAnswer.DENY).start()) {
            final Client client = connect(tv, "wrong");
            assertThat(event(client.next(Duration.ofSeconds(5)))).isEqualTo("ms.channel.unauthorized");
            assertThat(client.next(Duration.ofSeconds(5))).startsWith("CLOSED");

            tv.promptAnswer(FakeTv.PromptAnswer.NO_ANSWER);
            final Client silent = connect(tv, null);
            assertThat(silent.next(Duration.ofMillis(500))).isNull();
            assertThat(tv.channelConnections()).hasSize(2);
        }
    }

    @Test
    @DisplayName("The two fake certificates have different SHA-256 fingerprints")
    void certificatesDiffer() {
        assertThat(FakeCertificate.FIRST.sha256()).hasSize(64).isNotEqualTo(FakeCertificate.SECOND.sha256());
    }
}
