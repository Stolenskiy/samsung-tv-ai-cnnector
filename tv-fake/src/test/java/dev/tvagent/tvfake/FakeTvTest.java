package dev.tvagent.tvfake;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.ConnectException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FakeTvTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    private HttpResponse<String> get(final FakeTv tv, final String path) throws IOException, InterruptedException {
        final HttpRequest request = HttpRequest.newBuilder(URI.create("http://" + tv.host() + ":" + tv.restPort() + path))
                .timeout(Duration.ofSeconds(5)).GET().build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    @DisplayName("FND-FAKE-R1: each fake gets its own ephemeral port and releases it on close")
    void ephemeralPortsAndClose() throws Exception {
        final FakeTv first = FakeTv.builder().start();
        final int port;
        try (FakeTv second = FakeTv.builder().start()) {
            assertThat(first.restPort()).isPositive().isNotEqualTo(second.restPort());
            assertThat(get(second, "/api/v2/").statusCode()).isEqualTo(200);
            port = second.restPort();
        }
        first.close();
        final HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v2/"))
                .timeout(Duration.ofSeconds(2)).GET().build();
        assertThatThrownBy(() -> http.send(request, HttpResponse.BodyHandlers.ofString()))
                .isInstanceOf(ConnectException.class);
    }

    @Test
    @DisplayName("FND-FAKE-R2: device info has the real TV's structure with configured values")
    void deviceInfoShape() throws Exception {
        try (FakeTv tv = FakeTv.builder().modelName("QE99TEST").modelCode("23_TEST").name("Test TV").start()) {
            final HttpResponse<String> response = get(tv, "/api/v2/");
            assertThat(response.statusCode()).isEqualTo(200);
            final JsonNode root = JSON.readTree(response.body());
            final JsonNode device = root.path("device");
            assertThat(device.path("modelName").asString()).isEqualTo("QE99TEST");
            assertThat(device.path("model").asString()).isEqualTo("23_TEST");
            assertThat(device.path("name").asString()).isEqualTo("Test TV");
            for (final String field : List.of("OS", "PowerState", "TokenAuthSupport", "networkType", "wifiMac",
                    "ip", "type", "firmwareVersion")) {
                assertThat(device.has(field)).as(field).isTrue();
            }
            for (final String field : List.of("id", "name", "remote", "type", "uri", "version")) {
                assertThat(root.has(field)).as(field).isTrue();
            }
            assertThat(JSON.readTree(root.path("isSupport").asString()).path("TokenAuthSupport").asString())
                    .isEqualTo("true");
        }
    }

    @Test
    @DisplayName("FND-FAKE-R3: app status for configured apps, Samsung 404 body for unknown ones")
    void appStatus() throws Exception {
        try (FakeTv tv = FakeTv.builder()
                .app("3201907018807", new FakeTv.App("Netflix", true, false, "1.0")).start()) {
            final JsonNode app = JSON.readTree(get(tv, "/api/v2/applications/3201907018807").body());
            assertThat(app.path("id").asString()).isEqualTo("3201907018807");
            assertThat(app.path("name").asString()).isEqualTo("Netflix");
            assertThat(app.path("running").asBoolean()).isTrue();
            assertThat(app.path("visible").asBoolean()).isFalse();
            assertThat(app.path("version").asString()).isEqualTo("1.0");

            final HttpResponse<String> missing = get(tv, "/api/v2/applications/org.tizen.browser");
            assertThat(missing.statusCode()).isEqualTo(404);
            assertThat(missing.body()).isEqualTo("{\"code\":404,\"message\":\"Not found error.\",\"status\":404}");
        }
    }

    @Test
    @DisplayName("FND-FAKE-R4: scripted delay, HTTP 500, empty body once and offline")
    void faults() throws Exception {
        try (FakeTv tv = FakeTv.builder().start()) {
            tv.emptyBodyNext(FakeTv.Endpoint.DEVICE_INFO, 1);
            final HttpResponse<String> empty = get(tv, "/api/v2/");
            assertThat(empty.statusCode()).isEqualTo(200);
            assertThat(empty.body()).isEmpty();
            assertThat(get(tv, "/api/v2/").body()).contains("\"device\"");

            tv.failNext(FakeTv.Endpoint.DEVICE_INFO, 500, 1);
            assertThat(get(tv, "/api/v2/").statusCode()).isEqualTo(500);
            assertThat(get(tv, "/api/v2/").statusCode()).isEqualTo(200);

            tv.delay(FakeTv.Endpoint.DEVICE_INFO, Duration.ofMillis(400));
            final long start = System.nanoTime();
            get(tv, "/api/v2/");
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThanOrEqualTo(Duration.ofMillis(400));

            tv.goOffline();
            assertThatThrownBy(() -> get(tv, "/api/v2/")).isInstanceOf(ConnectException.class);
        }
    }

    @Test
    @DisplayName("FND-FAKE-R5: every request is recorded in order")
    void requestLog() throws Exception {
        try (FakeTv tv = FakeTv.builder().start()) {
            get(tv, "/api/v2/");
            get(tv, "/api/v2/applications/123?x=1");
            assertThat(tv.requests()).extracting(FakeTv.RecordedRequest::method, FakeTv.RecordedRequest::path,
                            FakeTv.RecordedRequest::query)
                    .containsExactly(
                            org.assertj.core.groups.Tuple.tuple("GET", "/api/v2/", null),
                            org.assertj.core.groups.Tuple.tuple("GET", "/api/v2/applications/123", "x=1"));
        }
    }

    @Test
    @DisplayName("F-TV-002 plan step 2: an offline fake comes on after a magic packet for its wifiMac, not for another MAC")
    void wakesOnMagicPacket() throws Exception {
        try (FakeTv tv = FakeTv.builder().device("wifiMac", "00:00:5E:00:53:01").powerState("")
                .wakeOnLan(Duration.ofMillis(300)).start()) {
            tv.goOffline();
            sendTo(tv, magicPacket("00005E005302"));
            Thread.sleep(600);
            assertThatThrownBy(() -> get(tv, "/api/v2/")).isInstanceOf(ConnectException.class);

            sendTo(tv, magicPacket("00005E005301"));
            Thread.sleep(150);
            assertThatThrownBy(() -> get(tv, "/api/v2/")).as("still booting").isInstanceOf(ConnectException.class);
            Thread.sleep(600);
            final JsonNode device = JSON.readTree(get(tv, "/api/v2/").body()).path("device");
            assertThat(device.path("PowerState").asString()).isEqualTo("on");
            assertThat(tv.wolPackets()).hasSize(2).allSatisfy(p -> assertThat(p).hasSize(102));
        }
    }

    @Test
    @DisplayName("F-TV-002 plan step 2: a fake in standby (online, PowerState \"\") reports on after a magic packet")
    void standbyReportsOnAfterMagicPacket() throws Exception {
        try (FakeTv tv = FakeTv.builder().powerState("").wakeOnLan(Duration.ofMillis(100)).start()) {
            assertThat(JSON.readTree(get(tv, "/api/v2/").body()).path("device").path("PowerState").asString()).isEmpty();
            sendTo(tv, magicPacket("00005E005300"));
            Thread.sleep(500);
            assertThat(JSON.readTree(get(tv, "/api/v2/").body()).path("device").path("PowerState").asString())
                    .isEqualTo("on");
        }
    }

    private static byte[] magicPacket(final String macHex) {
        final byte[] mac = HexFormat.of().parseHex(macHex);
        final byte[] packet = new byte[102];
        Arrays.fill(packet, 0, 6, (byte) 0xFF);
        for (int i = 0; i < 16; i++) {
            System.arraycopy(mac, 0, packet, 6 + i * 6, 6);
        }
        return packet;
    }

    private static void sendTo(final FakeTv tv, final byte[] packet) throws IOException {
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.send(new DatagramPacket(packet, packet.length, InetAddress.getLoopbackAddress(), tv.wolPort()));
        }
    }
}
