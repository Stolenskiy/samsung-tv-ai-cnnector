package dev.tvagent.tv;

import dev.tvagent.tvfake.FakeTv;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class StatusProbeTest {

    private final StatusProbe probe = new StatusProbe(Duration.ofMillis(800));

    private static TvTarget target(final FakeTv tv) {
        return new TvTarget("fake", tv.host(), tv.restPort());
    }

    @Test
    @DisplayName("TV-STATUS-R3: a TV that answers device info is reachable with its model fields")
    void reachable() {
        try (FakeTv tv = FakeTv.builder().modelName("QE65TEST").modelCode("23_TEST_QTV").name("Bedroom TV")
                .powerState("on").start()) {
            final StatusResult result = probe.probe(target(tv));
            assertThat(result).isInstanceOf(StatusResult.Reachable.class);
            final DeviceInfo info = ((StatusResult.Reachable) result).info();
            assertThat(info.modelName()).isEqualTo("QE65TEST");
            assertThat(info.modelCode()).isEqualTo("23_TEST_QTV");
            assertThat(info.tvName()).isEqualTo("Bedroom TV");
            assertThat(info.os()).isEqualTo("Tizen");
            assertThat(info.apiVersion()).isEqualTo("2.0.25");
            assertThat(info.powerState()).isEqualTo("on");
            assertThat(info.networkType()).isEqualTo("wireless");
            assertThat(info.tokenAuthSupport()).isTrue();
        }
    }

    @Test
    @DisplayName("TV-STATUS-R3: an empty body once (seen on the QN85C) is retried and then succeeds")
    void retriesOnceAfterEmptyBody() {
        try (FakeTv tv = FakeTv.builder().start()) {
            tv.emptyBodyNext(FakeTv.Endpoint.DEVICE_INFO, 1);
            assertThat(probe.probe(target(tv))).isInstanceOf(StatusResult.Reachable.class);
            assertThat(tv.requests()).hasSize(2);
        }
    }

    @Test
    @DisplayName("TV-STATUS-R4: a TV that refuses connections is unreachable with reason REFUSED")
    void refused() {
        final FakeTv tv = FakeTv.builder().start();
        final TvTarget target = target(tv);
        tv.close();
        final StatusResult result = probe.probe(target);
        assertThat(result).isInstanceOfSatisfying(StatusResult.Unreachable.class,
                u -> assertThat(u.reason()).isEqualTo(StatusResult.Reason.REFUSED));
    }

    @Test
    @DisplayName("TV-STATUS-R4: a TV slower than the timeout is unreachable with reason TIMEOUT")
    void timeout() {
        try (FakeTv tv = FakeTv.builder().start()) {
            tv.delay(FakeTv.Endpoint.DEVICE_INFO, Duration.ofSeconds(3));
            final StatusResult result = probe.probe(target(tv));
            assertThat(result).isInstanceOfSatisfying(StatusResult.Unreachable.class, u -> {
                assertThat(u.reason()).isEqualTo(StatusResult.Reason.TIMEOUT);
                assertThat(u.elapsedMillis()).isLessThan(2 * 800 + 1000);
            });
        }
    }

    @Test
    @DisplayName("TV-STATUS-R4: something that is not a Samsung TV is unreachable with reason BAD_RESPONSE")
    void badResponse() {
        try (FakeTv tv = FakeTv.builder().start()) {
            tv.failNext(FakeTv.Endpoint.DEVICE_INFO, 500, 2);
            final StatusResult result = probe.probe(target(tv));
            assertThat(result).isInstanceOfSatisfying(StatusResult.Unreachable.class, u -> {
                assertThat(u.reason()).isEqualTo(StatusResult.Reason.BAD_RESPONSE);
                assertThat(u.detail()).isEqualTo("HTTP 500");
            });
        }
    }

    @Test
    @DisplayName("TV-STATUS-R2: an HTML-escaped TV name (2024 and 2025 models) is decoded")
    void decodesEscapedName() {
        try (FakeTv tv = FakeTv.builder().name("55&quot; Neo QLED &amp; more").start()) {
            final StatusResult result = probe.probe(target(tv));
            assertThat(((StatusResult.Reachable) result).info().tvName()).isEqualTo("55\" Neo QLED & more");
        }
        assertThat(StatusProbe.unescapeHtml("&amp;quot;")).isEqualTo("&quot;");
    }

    @Test
    @DisplayName("TV-STATUS-R4: a malformed host is unreachable with reason UNKNOWN_HOST, not an exception")
    void malformedHost() {
        for (final String host : new String[] {"bad host", "my_tv"}) {
            assertThat(probe.probe(new TvTarget("bad", host, 8001))).as(host)
                    .isInstanceOfSatisfying(StatusResult.Unreachable.class,
                            u -> assertThat(u.reason()).isEqualTo(StatusResult.Reason.UNKNOWN_HOST));
        }
    }

    @Test
    @DisplayName("TV-STATUS-R6: the probe only sends GET /api/v2/")
    void readOnly() {
        try (FakeTv tv = FakeTv.builder().start()) {
            probe.probe(target(tv));
            assertThat(tv.requests()).allSatisfy(r -> {
                assertThat(r.method()).isEqualTo("GET");
                assertThat(r.path()).isEqualTo("/api/v2/");
            });
        }
    }
}
