package dev.tvagent.mcp.tools;

import dev.tvagent.mcp.config.TvAgentHome;
import dev.tvagent.mcp.config.TvAgentProperties;
import dev.tvagent.mcp.tv.TvChannels;
import dev.tvagent.mcp.tv.TvRegistry;
import dev.tvagent.tv.RemoteChannel;
import dev.tvagent.tv.StatusProbe;
import dev.tvagent.tv.TokenStore;
import dev.tvagent.tvfake.FakeTv;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TvStatusToolsTest {

    private static final Duration TIMEOUT = Duration.ofMillis(800);

    @TempDir
    Path home;

    private TvStatusTools tools(final TvAgentProperties.Tv... tvs) {
        final TvAgentProperties properties = new TvAgentProperties(List.of(tvs), TIMEOUT, null, null);
        final TvAgentHome tvAgentHome = new TvAgentHome(home.toString());
        return new TvStatusTools(new TvRegistry(dev.tvagent.mcp.config.LoadedConfig.of(properties)), new StatusProbe(TIMEOUT),
                tvAgentHome, new TvChannels(new TokenStore(tvAgentHome.secretsDir()), new RemoteChannel(TIMEOUT, TIMEOUT)));
    }

    private static TvAgentProperties.Tv tv(final String id, final FakeTv fake, final boolean isDefault,
                                           final String... rooms) {
        return new TvAgentProperties.Tv(id, id + " name", List.of(rooms), fake.host(), null, null, fake.restPort(), 8002, isDefault);
    }

    @Test
    @DisplayName("TV-STATUS-R2: a reachable TV is reported with its model fields and response time")
    void reachableTvFields() {
        try (FakeTv fake = FakeTv.builder().modelName("QE65TEST").modelCode("23_TEST_QTV").name("Test 65").start()) {
            final TvStatusReport report = tools(tv("qn85c", fake, true, "bedroom")).tvStatus(null);
            assertThat(report.tvs()).singleElement().satisfies(status -> {
                assertThat(status.id()).isEqualTo("qn85c");
                assertThat(status.rooms()).containsExactly("bedroom");
                assertThat(status.isDefault()).isTrue();
                assertThat(status.reachable()).isTrue();
                assertThat(status.modelName()).isEqualTo("QE65TEST");
                assertThat(status.modelCode()).isEqualTo("23_TEST_QTV");
                assertThat(status.tvName()).isEqualTo("Test 65");
                assertThat(status.os()).isEqualTo("Tizen");
                assertThat(status.apiVersion()).isEqualTo("2.0.25");
                assertThat(status.powerState()).isEqualTo("on");
                assertThat(status.networkType()).isEqualTo("wireless");
                assertThat(status.tokenAuthSupport()).isTrue();
                assertThat(status.responseTimeMs()).isNotNull().isGreaterThanOrEqualTo(0L);
                assertThat(status.reason()).isNull();
            });
        }
    }

    @Test
    @DisplayName("TV-STATUS-R4, TV-STATUS-R5: unreachable TVs get reasons and hints, probes run in parallel")
    void mixedReachabilityInParallel() {
        try (FakeTv online = FakeTv.builder().start(); FakeTv slow = FakeTv.builder().start()) {
            final FakeTv offline = FakeTv.builder().start();
            final TvAgentProperties.Tv offlineTv = tv("off", offline, false);
            offline.close();
            slow.delay(FakeTv.Endpoint.DEVICE_INFO, Duration.ofSeconds(3));

            final long start = System.nanoTime();
            final TvStatusReport report = tools(tv("on", online, true), offlineTv, tv("slow", slow, false)).tvStatus(null);
            final Duration took = Duration.ofNanos(System.nanoTime() - start);

            assertThat(report.tvs()).extracting(TvStatusReport.TvStatus::id, TvStatusReport.TvStatus::reachable)
                    .containsExactly(
                            org.assertj.core.groups.Tuple.tuple("on", true),
                            org.assertj.core.groups.Tuple.tuple("off", false),
                            org.assertj.core.groups.Tuple.tuple("slow", false));
            assertThat(report.tvs().get(1).reason()).startsWith("REFUSED");
            assertThat(report.tvs().get(2).reason()).startsWith("TIMEOUT");
            assertThat(report.tvs().get(2).hint()).contains("off or in deep standby");
            assertThat(took).isLessThan(TIMEOUT.multipliedBy(2).plusSeconds(1));
        }
    }

    @Test
    @DisplayName("TV-STATUS-R4: a TV with a malformed host is reported and the other TVs still are")
    void malformedHostDoesNotHideOtherTvs() {
        try (FakeTv fake = FakeTv.builder().start()) {
            final TvAgentProperties.Tv bad = new TvAgentProperties.Tv("bad", "Bad", List.of(), "bad host", null, null, 8001, 8002, false);
            final TvStatusReport report = tools(tv("good", fake, true), bad).tvStatus(null);
            assertThat(report.tvs()).extracting(TvStatusReport.TvStatus::id, TvStatusReport.TvStatus::reachable)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple("good", true),
                            org.assertj.core.groups.Tuple.tuple("bad", false));
            assertThat(report.tvs().get(1).reason()).startsWith("UNKNOWN_HOST");
        }
    }

    @Test
    @DisplayName("TV-STATUS-R1: with a tv argument only the resolved TV is probed")
    void singleTvByRoom() {
        try (FakeTv a = FakeTv.builder().start(); FakeTv b = FakeTv.builder().start()) {
            final TvStatusReport report = tools(tv("qn85c", a, true, "спальня"), tv("neo", b, false)).tvStatus("Спальня");
            assertThat(report.tvs()).extracting(TvStatusReport.TvStatus::id).containsExactly("qn85c");
            assertThat(b.requests()).isEmpty();
        }
    }

    @Test
    @DisplayName("FND-MCP-R5: an unknown tv argument returns an error listing the configured TVs")
    void unknownTv() {
        try (FakeTv a = FakeTv.builder().start()) {
            final TvStatusReport report = tools(tv("qn85c", a, true)).tvStatus("kitchen");
            assertThat(report.error()).contains("kitchen", "qn85c");
            assertThat(report.tvs()).isEmpty();
            assertThat(a.requests()).isEmpty();
        }
    }

    @Test
    @DisplayName("TV-STATUS-R6: tv_status only sends GET /api/v2/")
    void readOnly() {
        try (FakeTv fake = FakeTv.builder().start()) {
            tools(tv("qn85c", fake, true)).tvStatus(null);
            assertThat(fake.requests()).isNotEmpty().allSatisfy(r -> {
                assertThat(r.method()).isEqualTo("GET");
                assertThat(r.path()).isEqualTo("/api/v2/");
            });
        }
    }

    @Test
    @DisplayName("TV-STATUS-R7: without TVs the result names the config file and the README section")
    void noTvsConfigured() {
        final TvStatusReport report = tools().tvStatus(null);
        assertThat(report.configFile()).isEqualTo(home.resolve("config.yml").toString());
        assertThat(report.message()).contains("No TVs are configured", "config.yml", "Configure your TVs");
    }

    @Test
    @DisplayName("FND-MCP-R4: configuration problems are returned instead of probing")
    void configProblems() {
        try (FakeTv fake = FakeTv.builder().start()) {
            final TvStatusReport report = tools(tv("a", fake, true), tv("b", fake, true)).tvStatus(null);
            assertThat(report.configProblems()).containsExactly("More than one TV is marked default: a, b.");
            assertThat(report.tvs()).isEmpty();
            assertThat(fake.requests()).isEmpty();
        }
    }

    @Test
    @DisplayName("TV-PAIR-R9: paired comes from the token store; an unreadable pairing file leaves it out "
            + "and the status is still reported")
    void pairedFromStore() throws java.io.IOException {
        try (FakeTv fake = FakeTv.builder().start()) {
            final TvStatusTools tools = tools(tv("qn85c", fake, true), tv("neo", fake, false));
            final Path secrets = home.resolve("secrets");
            java.nio.file.Files.createDirectories(secrets);
            java.nio.file.Files.writeString(secrets.resolve("tv-qn85c.token"),
                    "token=11112222\ncertificate-sha256=" + "ab".repeat(32) + "\n");
            java.nio.file.Files.writeString(secrets.resolve("tv-neo.token"), "token=\\u12\n");
            final TvStatusReport report = tools.tvStatus(null);
            assertThat(report.tvs()).extracting(TvStatusReport.TvStatus::id, TvStatusReport.TvStatus::reachable,
                    TvStatusReport.TvStatus::paired).containsExactly(
                    org.assertj.core.groups.Tuple.tuple("qn85c", true, true),
                    org.assertj.core.groups.Tuple.tuple("neo", true, null));
        }
    }
}
