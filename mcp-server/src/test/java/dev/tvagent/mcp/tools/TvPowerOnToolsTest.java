package dev.tvagent.mcp.tools;

import dev.tvagent.mcp.config.LoadedConfig;
import dev.tvagent.mcp.config.TvAgentHome;
import dev.tvagent.mcp.config.TvAgentProperties;
import dev.tvagent.mcp.tv.TvRegistry;
import dev.tvagent.tv.WakeOnLan;
import dev.tvagent.tvfake.FakeTv;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code tv_power_on} against the fake TV, which receives the magic packets on a loopback UDP port
 * (F-TV-002 AC2, AC3, AC5). The fake's {@code wifiMac} is {@code 00:00:5E:00:53:00} (RFC 7042
 * documentation range).
 */
class TvPowerOnToolsTest {

    private static final String FAKE_MAC = "00:00:5E:00:53:00";
    private static final Duration TIMEOUT = Duration.ofSeconds(1);

    @TempDir
    Path home;

    private TvAgentProperties.Tv tv(final FakeTv fake, final String mac) {
        return new TvAgentProperties.Tv("qn85c", "Fake QN85C", List.of("bedroom"), fake.host(), mac, "127.0.0.1",
                fake.restPort(), 8002, true);
    }

    private TvPowerOnTools tools(final TvAgentProperties.Tv tv, final int wolPort, final Duration powerOnTimeout) {
        final TvAgentProperties properties = new TvAgentProperties(List.of(tv), TIMEOUT, null, powerOnTimeout);
        return new TvPowerOnTools(new TvRegistry(LoadedConfig.of(properties)), new WakeOnLan(wolPort), properties,
                new TvAgentHome(home.toString()));
    }

    private static void assertNoPacket(final FakeTv fake) throws InterruptedException {
        Thread.sleep(300);
        assertThat(fake.wolPackets()).as("magic packets the fake received").isEmpty();
    }

    @Test
    @DisplayName("AC2 TV-WOL-R3: a TV that reports power state on gives ALREADY_ON and no packet")
    void alreadyOn() throws InterruptedException {
        try (FakeTv fake = FakeTv.builder().powerState("on").wakeOnLan(Duration.ZERO).start()) {
            final TvPowerOnResult result = tools(tv(fake, FAKE_MAC), fake.wolPort(), Duration.ofSeconds(3))
                    .tvPowerOn("bedroom");
            assertThat(result.status()).isEqualTo(TvPowerOnResult.ALREADY_ON);
            assertThat(result.tv()).isEqualTo("qn85c");
            assertThat(result.message()).contains("already reports that it is on");
            assertNoPacket(fake);
        }
    }

    @Test
    @DisplayName("AC2 TV-WOL-R1, TV-WOL-R4: an offline TV that comes on 2 s after the packet gives ON with about 2 s")
    void offlineComesOn() {
        try (FakeTv fake = FakeTv.builder().wakeOnLan(Duration.ofSeconds(2)).start()) {
            fake.goOffline();
            final TvPowerOnResult result = tools(tv(fake, "00-00-5e-00-53-00"), fake.wolPort(), Duration.ofSeconds(6))
                    .tvPowerOn(null);
            assertThat(result.status()).isEqualTo(TvPowerOnResult.ON);
            assertThat(result.seconds()).isBetween(1.5, 3.5);
            assertThat(result.message()).contains("is on", "power state \"on\"");
            assertThat(fake.wolPackets()).hasSize(WakeOnLan.REPEATS)
                    .allSatisfy(p -> assertThat(p).isEqualTo(WakeOnLan.magicPacket(FAKE_MAC)));
        }
    }

    @Test
    @DisplayName("AC2 TV-WOL-R3, TV-WOL-R4: a TV in standby (answers with PowerState \"\") gets the packet and gives ON")
    void standbyComesOn() {
        try (FakeTv fake = FakeTv.builder().powerState("").wakeOnLan(Duration.ofMillis(500)).start()) {
            final TvPowerOnResult result = tools(tv(fake, FAKE_MAC), fake.wolPort(), Duration.ofSeconds(5))
                    .tvPowerOn(null);
            assertThat(result.status()).isEqualTo(TvPowerOnResult.ON);
            assertThat(result.seconds()).isBetween(0.5, 2.5);
            assertThat(fake.wolPackets()).hasSize(WakeOnLan.REPEATS);
        }
    }

    @Test
    @DisplayName("AC2 TV-WOL-R4: a TV in standby that never comes on gives NO_RESPONSE after the limit, "
            + "with what it answered last and the hints")
    void standbyNeverComesOn() {
        try (FakeTv fake = FakeTv.builder().powerState("").wakeOnLan(Duration.ZERO).start()) {
            final long start = System.nanoTime();
            final TvPowerOnResult result = tools(tv(fake, "00:00:5E:00:53:99"), fake.wolPort(), Duration.ofSeconds(2))
                    .tvPowerOn(null);
            final long millis = (System.nanoTime() - start) / 1_000_000;
            assertThat(result.status()).isEqualTo(TvPowerOnResult.NO_RESPONSE);
            assertThat(result.message()).contains("within 2 s", "power state \"\", not \"on\"");
            assertThat(result.hint()).contains("Power On with Mobile", "deep standby", "wifiMac", "same network");
            assertThat(result.seconds()).isNull();
            assertThat(millis).isBetween(1_900L, 4_000L);
            assertThat(fake.wolPackets()).hasSize(WakeOnLan.REPEATS);
            assertThat(fake.requests()).hasSizeBetween(2, 4);
        }
    }

    @Test
    @DisplayName("AC2 TV-WOL-R4: an offline TV that never comes on gives NO_RESPONSE saying it did not answer")
    void offlineNeverComesOn() {
        try (FakeTv fake = FakeTv.builder().wakeOnLan(Duration.ZERO).start()) {
            fake.goOffline();
            final TvPowerOnResult result = tools(tv(fake, "00:00:5E:00:53:99"), fake.wolPort(), Duration.ofSeconds(1))
                    .tvPowerOn(null);
            assertThat(result.status()).isEqualTo(TvPowerOnResult.NO_RESPONSE);
            assertThat(result.message()).contains("did not answer (REFUSED");
        }
    }

    @Test
    @DisplayName("AC3 TV-WOL-R5: no mac gives NOT_CONFIGURED, points to wifiMac, and sends no packet")
    void noMac() throws InterruptedException {
        try (FakeTv fake = FakeTv.builder().powerState("").wakeOnLan(Duration.ZERO).start()) {
            final TvPowerOnResult result = tools(tv(fake, null), fake.wolPort(), Duration.ofSeconds(3)).tvPowerOn(null);
            assertThat(result.status()).isEqualTo(TvPowerOnResult.NOT_CONFIGURED);
            assertThat(result.hint()).contains("`mac`", "`wifiMac`", "/api/v2/");
            assertNoPacket(fake);
        }
    }

    @Test
    @DisplayName("AC3 TV-WOL-R3, TV-WOL-R5: no mac with the TV on gives ALREADY_ON (the probe comes first)")
    void noMacButOn() throws InterruptedException {
        try (FakeTv fake = FakeTv.builder().powerState("on").wakeOnLan(Duration.ZERO).start()) {
            final TvPowerOnResult result = tools(tv(fake, null), fake.wolPort(), Duration.ofSeconds(3)).tvPowerOn(null);
            assertThat(result.status()).isEqualTo(TvPowerOnResult.ALREADY_ON);
            assertNoPacket(fake);
        }
    }

    @Test
    @DisplayName("AC5 TV-WOL-R8: config problems or an unknown tv give NOT_STARTED and no packet")
    void notStarted() throws InterruptedException {
        try (FakeTv fake = FakeTv.builder().powerState("").wakeOnLan(Duration.ZERO).start()) {
            final TvPowerOnResult badConfig = tools(tv(fake, "00:00:5E:00:53"), fake.wolPort(), Duration.ofSeconds(3))
                    .tvPowerOn(null);
            assertThat(badConfig.status()).isEqualTo(TvPowerOnResult.NOT_STARTED);
            assertThat(badConfig.configProblems()).containsExactly(
                    "TV 'qn85c' has an invalid mac: write it as AA:BB:CC:DD:EE:FF or AA-BB-CC-DD-EE-FF.");

            final TvPowerOnResult unknown = tools(tv(fake, FAKE_MAC), fake.wolPort(), Duration.ofSeconds(3))
                    .tvPowerOn("kitchen");
            assertThat(unknown.status()).isEqualTo(TvPowerOnResult.NOT_STARTED);
            assertThat(unknown.message()).contains("No TV matches \"kitchen\"");
            assertNoPacket(fake);
            assertThat(fake.requests()).isEmpty();
        }
    }

    @Test
    @DisplayName("AC5 TV-WOL-R7: a send the JDK refuses gives SEND_FAILED with the error")
    void sendFailed() {
        try (FakeTv fake = FakeTv.builder().powerState("").start()) {
            final TvPowerOnResult result = tools(tv(fake, FAKE_MAC), 0, Duration.ofSeconds(3)).tvPowerOn(null);
            assertThat(result.status()).isEqualTo(TvPowerOnResult.SEND_FAILED);
            assertThat(result.message()).contains("could not send the wake packets to 127.0.0.1", "port 0");
            assertThat(result.hint()).contains("wol-broadcast");
        }
    }
}
