package dev.tvagent.tv;

import dev.tvagent.tvfake.FakeCertificate;
import dev.tvagent.tvfake.FakeTv;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLSocketFactory;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RemoteChannelPairingTest {

    private static final Duration CONNECT = Duration.ofSeconds(3);

    private static TvTarget target(final FakeTv tv) {
        return new TvTarget("fake", tv.host(), tv.restPort(), tv.wsPort());
    }

    private static RemoteChannel channel(final Duration pairingTimeout) {
        return new RemoteChannel(CONNECT, pairingTimeout);
    }

    @Test
    @DisplayName("TV-PAIR-R1, TV-PAIR-R2, TV-PAIR-R5: first pairing gets the token and records the certificate; "
            + "the next connection sends the token")
    void pairThenReuse() {
        try (FakeTv tv = FakeTv.builder().remoteChannel(FakeTv.PromptAnswer.ACCEPT).start()) {
            final PairingResult first = channel(Duration.ofSeconds(5)).pair(target(tv), Optional.empty());
            assertThat(first).isInstanceOfSatisfying(PairingResult.Paired.class, paired -> {
                assertThat(paired.tokenIssued()).isTrue();
                assertThat(paired.pairing().token()).isEqualTo(tv.token());
                assertThat(paired.pairing().certificateSha256()).isEqualTo(FakeCertificate.FIRST.sha256());
            });
            final Pairing pairing = ((PairingResult.Paired) first).pairing();

            tv.promptAnswer(FakeTv.PromptAnswer.DENY);
            final PairingResult second = channel(Duration.ofSeconds(5)).pair(target(tv), Optional.of(pairing));
            assertThat(second).isEqualTo(new PairingResult.Paired(pairing, false));

            assertThat(tv.channelConnections()).hasSize(2);
            assertThat(tv.channelConnections().get(0).clientName()).isEqualTo("TV Agent");
            assertThat(tv.channelConnections().get(0).token()).isNull();
            assertThat(tv.channelConnections().get(1).token()).isEqualTo(tv.token());
        }
    }

    @Test
    @DisplayName("TV-PAIR-R3: a denied prompt gives UNAUTHORIZED")
    void denied() {
        try (FakeTv tv = FakeTv.builder().remoteChannel(FakeTv.PromptAnswer.DENY).start()) {
            assertThat(channel(Duration.ofSeconds(5)).pair(target(tv), Optional.empty()))
                    .isInstanceOfSatisfying(PairingResult.Failed.class,
                            failed -> assertThat(failed.failure()).isEqualTo(ChannelFailure.UNAUTHORIZED));
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = FakeTv.PromptAnswer.class, names = {"CLOSE", "DROP", "ACCEPT_WITHOUT_TOKEN"})
    @DisplayName("TV-PAIR-R3, TV-PAIR-R8: a Close frame, a dropped connection or a grant without a token before "
            + "the client has a token gives UNAUTHORIZED")
    void closedDroppedOrNoToken(final FakeTv.PromptAnswer answer) {
        try (FakeTv tv = FakeTv.builder().remoteChannel(answer).start()) {
            assertThat(channel(Duration.ofSeconds(5)).pair(target(tv), Optional.empty()))
                    .isInstanceOfSatisfying(PairingResult.Failed.class,
                            failed -> assertThat(failed.failure()).isEqualTo(ChannelFailure.UNAUTHORIZED));
        }
    }

    @Test
    @DisplayName("TV-PAIR-R4: an unanswered prompt gives TIMEOUT after the pairing timeout, and the connection is closed")
    void unanswered() throws InterruptedException {
        try (FakeTv tv = FakeTv.builder().remoteChannel(FakeTv.PromptAnswer.NO_ANSWER).start()) {
            final long start = System.nanoTime();
            final PairingResult result = channel(Duration.ofMillis(700)).pair(target(tv), Optional.empty());
            final Duration took = Duration.ofNanos(System.nanoTime() - start);
            assertThat(result).isInstanceOfSatisfying(PairingResult.Failed.class,
                    failed -> assertThat(failed.failure()).isEqualTo(ChannelFailure.TIMEOUT));
            assertThat(took).isBetween(Duration.ofMillis(600), Duration.ofSeconds(4));
            final long deadline = System.nanoTime() + Duration.ofSeconds(3).toNanos();
            while (!tv.channelConnections().getFirst().closed() && System.nanoTime() < deadline) {
                Thread.sleep(20);
            }
            assertThat(tv.channelConnections()).singleElement()
                    .satisfies(c -> assertThat(c.closed()).as("the fake saw the connection end").isTrue());
        }
    }

    @Test
    @DisplayName("TV-PAIR-R2: when the TV issues a new token to a paired client, the result carries the new token")
    void renewedToken() {
        try (FakeTv tv = FakeTv.builder().remoteChannel(FakeTv.PromptAnswer.DENY).start()) {
            final String old = tv.token();
            tv.reissueToken();
            final ChannelResult result = channel(Duration.ofSeconds(5))
                    .connect(target(tv), Optional.of(new Pairing(old, FakeCertificate.FIRST.sha256())));
            assertThat(result).isInstanceOfSatisfying(ChannelResult.Connected.class, connected -> {
                assertThat(tv.token()).isNotEqualTo(old);
                assertThat(connected.pairing().token()).isEqualTo(tv.token());
                connected.session().close();
            });
        }
    }

    @Test
    @DisplayName("TV-PAIR-R6: another certificate than the recorded one gives CERTIFICATE_CHANGED; "
            + "the token is not in the detail")
    void certificateChanged() {
        try (FakeTv replaced = FakeTv.builder().remoteChannel(FakeTv.PromptAnswer.ACCEPT)
                .certificate(FakeCertificate.SECOND).start()) {
            final Pairing recorded = new Pairing(replaced.token(), FakeCertificate.FIRST.sha256());
            final PairingResult result = channel(Duration.ofSeconds(5)).pair(target(replaced), Optional.of(recorded));
            assertThat(result).isInstanceOfSatisfying(PairingResult.Failed.class, failed -> {
                assertThat(failed.failure()).isEqualTo(ChannelFailure.CERTIFICATE_CHANGED);
                assertThat(failed.detail()).doesNotContain(replaced.token());
            });
            assertThat(replaced.channelConnections()).as("no WebSocket session reached the TV").isEmpty();
        }
    }

    @Test
    @DisplayName("TV-PAIR-R5: pinning is scoped; the JVM's default trust still rejects the TV certificate")
    void defaultTrustUnchanged() throws Exception {
        final SSLContext defaultContext = SSLContext.getDefault();
        final SSLSocketFactory defaultFactory = HttpsURLConnection.getDefaultSSLSocketFactory();
        try (FakeTv tv = FakeTv.builder().remoteChannel(FakeTv.PromptAnswer.ACCEPT).start()) {
            assertThat(channel(Duration.ofSeconds(5)).pair(target(tv), Optional.empty()))
                    .isInstanceOf(PairingResult.Paired.class);
            try (HttpClient plain = HttpClient.newHttpClient()) {
                final HttpRequest request = HttpRequest.newBuilder(
                        URI.create("https://" + tv.host() + ":" + tv.wsPort() + "/")).timeout(CONNECT).build();
                assertThatThrownBy(() -> plain.send(request, HttpResponse.BodyHandlers.discarding()))
                        .isInstanceOf(SSLHandshakeException.class);
            }
        }
        assertThat(SSLContext.getDefault()).isSameAs(defaultContext);
        assertThat(HttpsURLConnection.getDefaultSSLSocketFactory()).isSameAs(defaultFactory);
    }

    @Test
    @DisplayName("TV-PAIR-R8: connect without a stored pairing returns NotPaired and opens no connection")
    void notPaired() {
        try (FakeTv tv = FakeTv.builder().remoteChannel(FakeTv.PromptAnswer.ACCEPT).start()) {
            assertThat(channel(Duration.ofSeconds(5)).connect(target(tv), Optional.empty()))
                    .isInstanceOf(ChannelResult.NotPaired.class);
            assertThat(tv.channelConnections()).isEmpty();
        }
    }

    @Test
    @DisplayName("TV-PAIR-R8: connect with the stored pairing opens a session that can send messages")
    void connectWithPairing() throws InterruptedException {
        try (FakeTv tv = FakeTv.builder().remoteChannel(FakeTv.PromptAnswer.DENY).start()) {
            final Pairing pairing = new Pairing(tv.token(), FakeCertificate.FIRST.sha256());
            final ChannelResult result = channel(Duration.ofSeconds(5)).connect(target(tv), Optional.of(pairing));
            assertThat(result).isInstanceOf(ChannelResult.Connected.class);
            try (ChannelSession session = ((ChannelResult.Connected) result).session()) {
                session.send("{\"method\":\"ms.remote.control\"}");
            }
            Thread.sleep(200);
            assertThat(tv.channelConnections()).singleElement()
                    .satisfies(c -> assertThat(c.messages()).containsExactly("{\"method\":\"ms.remote.control\"}"));
        }
    }

    @Test
    @DisplayName("TV-PAIR-R7: a closed channel port gives UNREACHABLE")
    void unreachable() {
        final FakeTv tv = FakeTv.builder().remoteChannel(FakeTv.PromptAnswer.ACCEPT).start();
        final TvTarget target = target(tv);
        tv.close();
        assertThat(channel(Duration.ofSeconds(5)).pair(target, Optional.empty()))
                .isInstanceOfSatisfying(PairingResult.Failed.class,
                        failed -> assertThat(failed.failure()).isEqualTo(ChannelFailure.UNREACHABLE));
    }
}
