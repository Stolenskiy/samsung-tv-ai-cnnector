package dev.tvagent.mcp.tools;

import dev.tvagent.mcp.config.LoadedConfig;
import dev.tvagent.mcp.config.TvAgentHome;
import dev.tvagent.mcp.config.TvAgentProperties;
import dev.tvagent.mcp.tv.TvChannels;
import dev.tvagent.mcp.tv.TvRegistry;
import dev.tvagent.tv.ChannelResult;
import dev.tvagent.tv.Pairing;
import dev.tvagent.tv.RemoteChannel;
import dev.tvagent.tv.StatusProbe;
import dev.tvagent.tv.TokenStore;
import dev.tvagent.tvfake.FakeCertificate;
import dev.tvagent.tvfake.FakeTv;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** {@code tv_pair} and the channel gate against the fake TV (F-TV-001 AC1–AC5). */
class TvPairToolsTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    @TempDir
    Path home;

    /** The tools as Spring wires them, against one fake TV. */
    private final class Fixture {
        final TvAgentHome tvAgentHome = new TvAgentHome(home.toString());
        final TokenStore store = new TokenStore(tvAgentHome.secretsDir());
        final TvAgentProperties.Tv tv;
        final TvChannels channels;
        final TvPairTools pairTools;
        final TvStatusTools statusTools;

        Fixture(final FakeTv fake, final Duration pairingTimeout, final String id) {
            tv = new TvAgentProperties.Tv(id, "Fake QN85C", List.of("bedroom"), fake.host(), null, null, fake.restPort(),
                    fake.wsPort(), true);
            final TvRegistry registry = new TvRegistry(LoadedConfig.of(new TvAgentProperties(List.of(tv), TIMEOUT,
                    pairingTimeout, null)));
            channels = new TvChannels(store, new RemoteChannel(TIMEOUT, pairingTimeout));
            pairTools = new TvPairTools(registry, channels, tvAgentHome);
            statusTools = new TvStatusTools(registry, new StatusProbe(TIMEOUT), tvAgentHome, channels);
        }

        Fixture(final FakeTv fake) {
            this(fake, Duration.ofSeconds(5), "qn85c");
        }

        Path tokenFile() {
            return tvAgentHome.secretsDir().resolve("tv-" + tv.id() + ".token");
        }

        Boolean paired() {
            return statusTools.tvStatus(null).tvs().getFirst().paired();
        }
    }

    @Test
    @DisplayName("AC1 TV-PAIR-R1, TV-PAIR-R2, TV-PAIR-R9, TV-TOKEN-R1: tv_pair returns PAIRED, stores an owner-only "
            + "token file, tv_status shows paired, the next connection sends the token")
    void pairStoresTokenAndReusesIt() throws IOException {
        try (FakeTv fake = FakeTv.builder().remoteChannel(FakeTv.PromptAnswer.ACCEPT).start()) {
            final Fixture fixture = new Fixture(fake);
            assertThat(fixture.paired()).isFalse();

            final TvPairResult first = fixture.pairTools.tvPair(null, null);
            assertThat(first.status()).isEqualTo("PAIRED");
            assertThat(first.tv()).isEqualTo("qn85c");
            assertThat(first.message()).startsWith("Paired with Fake QN85C (qn85c)");
            assertThat(fixture.tokenFile()).isRegularFile();
            if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
                assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(fixture.tokenFile())))
                        .isEqualTo("rw-------");
            }
            assertThat(fixture.store.load("qn85c")).contains(new Pairing(fake.token(), FakeCertificate.FIRST.sha256()));
            assertThat(fixture.paired()).isTrue();

            fake.promptAnswer(FakeTv.PromptAnswer.DENY);
            final TvPairResult second = fixture.pairTools.tvPair("bedroom", false);
            assertThat(second.status()).isEqualTo("PAIRED");
            assertThat(second.message()).startsWith("Already paired");
            assertThat(fake.channelConnections()).extracting(FakeTv.ChannelConnection::token)
                    .containsExactly(null, fake.token());
            assertThat(fake.channelConnections()).allSatisfy(c -> assertThat(c.clientName()).isEqualTo("TV Agent"));
        }
    }

    @Test
    @DisplayName("AC2 TV-PAIR-R3, TV-PAIR-R4: a denied prompt gives UNAUTHORIZED, an unanswered one TIMEOUT; "
            + "the stored token is unchanged")
    void deniedAndUnansweredKeepStoredToken() throws IOException {
        try (FakeTv fake = FakeTv.builder().remoteChannel(FakeTv.PromptAnswer.ACCEPT).start()) {
            final Fixture fixture = new Fixture(fake, Duration.ofMillis(800), "qn85c");
            assertThat(fixture.pairTools.tvPair(null, null).status()).isEqualTo("PAIRED");
            final byte[] stored = Files.readAllBytes(fixture.tokenFile());

            fake.promptAnswer(FakeTv.PromptAnswer.DENY);
            final TvPairResult denied = fixture.pairTools.tvPair(null, true);
            assertThat(denied.status()).isEqualTo("UNAUTHORIZED");
            assertThat(denied.hint()).contains("accept the prompt", "Device Connection Manager");

            fake.promptAnswer(FakeTv.PromptAnswer.NO_ANSWER);
            final TvPairResult silent = fixture.pairTools.tvPair(null, true);
            assertThat(silent.status()).isEqualTo("TIMEOUT");
            assertThat(silent.hint()).contains("may still be on the TV screen");

            assertThat(Files.readAllBytes(fixture.tokenFile())).isEqualTo(stored);
        }
    }

    @Test
    @DisplayName("AC3 TV-PAIR-R5, TV-PAIR-R6: another certificate gives CERTIFICATE_CHANGED with the reset hint; "
            + "reset pairs again and records the new certificate")
    void certificateChanged() {
        try (FakeTv fake = FakeTv.builder().remoteChannel(FakeTv.PromptAnswer.ACCEPT)
                .certificate(FakeCertificate.SECOND).start()) {
            final Fixture fixture = new Fixture(fake);
            fixture.store.save("qn85c", new Pairing(fake.token(), FakeCertificate.FIRST.sha256()));

            final TvPairResult changed = fixture.pairTools.tvPair(null, null);
            assertThat(changed.status()).isEqualTo("CERTIFICATE_CHANGED");
            assertThat(changed.hint()).contains("reset: true");
            assertThat(fake.channelConnections()).isEmpty();
            assertThat(fixture.channels.open(fixture.tv)).isInstanceOfSatisfying(ChannelResult.Failed.class,
                    failed -> assertThat(failed.failure()).isEqualTo(dev.tvagent.tv.ChannelFailure.CERTIFICATE_CHANGED));

            final TvPairResult reset = fixture.pairTools.tvPair(null, true);
            assertThat(reset.status()).isEqualTo("PAIRED");
            assertThat(fixture.store.load("qn85c")).hasValueSatisfying(
                    pairing -> assertThat(pairing.certificateSha256()).isEqualTo(FakeCertificate.SECOND.sha256()));
        }
    }

    @Test
    @DisplayName("AC4 TV-PAIR-R8: without a stored token the channel gate returns NotPaired and the TV sees no "
            + "connection; with one it opens the channel")
    void channelNeedsPairing() {
        try (FakeTv fake = FakeTv.builder().remoteChannel(FakeTv.PromptAnswer.ACCEPT).start()) {
            final Fixture fixture = new Fixture(fake);
            assertThat(fixture.channels.open(fixture.tv)).isInstanceOf(ChannelResult.NotPaired.class);
            assertThat(fake.channelConnections()).isEmpty();
            assertThat(TvChannels.NOT_PAIRED_HINT).contains("tv_pair");

            fixture.pairTools.tvPair(null, null);
            final ChannelResult opened = fixture.channels.open(fixture.tv);
            assertThat(opened).isInstanceOf(ChannelResult.Connected.class);
            ((ChannelResult.Connected) opened).session().close();
            assertThat(fake.channelConnections()).last()
                    .satisfies(c -> assertThat(c.token()).isEqualTo(fake.token()));
        }
    }

    @Test
    @DisplayName("TV-PAIR-R2: when the TV issues a new token on a channel connection, the new token is stored")
    void renewedTokenIsStored() {
        try (FakeTv fake = FakeTv.builder().remoteChannel(FakeTv.PromptAnswer.ACCEPT).start()) {
            final Fixture fixture = new Fixture(fake);
            fixture.pairTools.tvPair(null, null);
            final String old = fake.token();
            fake.reissueToken();
            final ChannelResult opened = fixture.channels.open(fixture.tv);
            assertThat(opened).isInstanceOf(ChannelResult.Connected.class);
            ((ChannelResult.Connected) opened).session().close();
            assertThat(fake.token()).isNotEqualTo(old);
            assertThat(fixture.store.load("qn85c")).hasValueSatisfying(
                    pairing -> assertThat(pairing.token()).isEqualTo(fake.token()));
        }
    }

    @Test
    @DisplayName("FND-MCP-R4, FND-MCP-R5: config problems and unknown TVs give NOT_STARTED without connecting")
    void notStarted() {
        try (FakeTv fake = FakeTv.builder().remoteChannel(FakeTv.PromptAnswer.ACCEPT).start()) {
            final Fixture unsafe = new Fixture(fake, Duration.ofSeconds(5), "../qn85c");
            final TvPairResult problems = unsafe.pairTools.tvPair(null, null);
            assertThat(problems.status()).isEqualTo(TvPairResult.NOT_STARTED);
            assertThat(problems.configProblems()).singleElement().asString().contains("only letters, digits");

            final TvPairResult unknown = new Fixture(fake).pairTools.tvPair("kitchen", null);
            assertThat(unknown.status()).isEqualTo(TvPairResult.NOT_STARTED);
            assertThat(unknown.message()).contains("kitchen", "qn85c");
            assertThat(fake.channelConnections()).isEmpty();
        }
    }

    @Test
    @DisplayName("AC5 TV-TOKEN-R2: the results and the log lines of the AC1-AC4 flows never contain a token")
    void tokenNeverInResultsOrLog() throws IOException {
        final String testHome = System.getenv("TV_AGENT_HOME");
        assertThat(testHome).as("Gradle sets TV_AGENT_HOME for tests").isNotBlank();
        final Path log = Path.of(testHome, "logs", "tv-agent.log");
        final long logStart = Files.isRegularFile(log) ? Files.size(log) : 0;
        final List<String> tokens = new java.util.ArrayList<>();
        final StringBuilder results = new StringBuilder();
        try (FakeTv fake = FakeTv.builder().remoteChannel(FakeTv.PromptAnswer.ACCEPT).start()) {
            final Fixture fixture = new Fixture(fake, Duration.ofMillis(800), "leak-check");
            // AC1: pair, pair again with the token, status
            results.append(fixture.pairTools.tvPair(null, null));
            results.append(fixture.pairTools.tvPair(null, null));
            results.append(fixture.statusTools.tvStatus(null));
            tokens.add(fake.token());
            // AC4 and renewal: the channel gate with a stored token, then a renewed token
            fake.reissueToken();
            if (fixture.channels.open(fixture.tv) instanceof ChannelResult.Connected connected) {
                connected.session().close();
            }
            tokens.add(fake.token());
            // AC2: denied and unanswered prompts
            fake.promptAnswer(FakeTv.PromptAnswer.DENY);
            results.append(fixture.pairTools.tvPair(null, true));
            fake.promptAnswer(FakeTv.PromptAnswer.NO_ANSWER);
            results.append(fixture.pairTools.tvPair(null, true));
        }
        try (FakeTv replaced = FakeTv.builder().remoteChannel(FakeTv.PromptAnswer.ACCEPT)
                .certificate(FakeCertificate.SECOND).start()) {
            // AC3: the stored pin no longer matches
            final Fixture fixture = new Fixture(replaced, Duration.ofMillis(800), "leak-check");
            results.append(fixture.pairTools.tvPair(null, null));
            results.append(fixture.channels.open(fixture.tv));
            tokens.add(replaced.token());
        }
        assertThat(results.toString()).contains("PAIRED", "UNAUTHORIZED", "TIMEOUT", "CERTIFICATE_CHANGED");

        final String written = new String(Files.readAllBytes(log), java.nio.charset.StandardCharsets.UTF_8)
                .substring((int) Math.min(logStart, Files.size(log)));
        assertThat(written).contains("tv_pair leak-check: PAIRED", "tv_pair leak-check: CERTIFICATE_CHANGED",
                "renewed its token");
        for (final String token : tokens) {
            assertThat(results.toString()).doesNotContain(token);
            assertThat(written).doesNotContain(token);
        }
    }
}
