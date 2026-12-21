package dev.tvagent.tv;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Magic packets on a loopback UDP socket (F-TV-002 AC1). MACs are from the documentation range (RFC 7042). */
class WakeOnLanTest {

    private static final byte[] MAC = {0x00, 0x00, 0x5E, 0x00, 0x53, 0x2A};

    @Test
    @DisplayName("AC1 TV-WOL-R1: three packets of 102 bytes (6 x 0xFF, then the MAC 16 times), about 100 ms apart")
    void sendsThreeMagicPackets() throws IOException {
        try (DatagramSocket receiver = new DatagramSocket(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0))) {
            receiver.setSoTimeout(2_000);
            final long start = System.nanoTime();
            new WakeOnLan(receiver.getLocalPort()).send("00:00:5e:00:53:2a", "127.0.0.1");
            final long sendMillis = (System.nanoTime() - start) / 1_000_000;

            final List<byte[]> packets = new ArrayList<>();
            for (int i = 0; i < WakeOnLan.REPEATS; i++) {
                final DatagramPacket packet = new DatagramPacket(new byte[512], 512);
                receiver.receive(packet);
                packets.add(Arrays.copyOf(packet.getData(), packet.getLength()));
            }
            receiver.setSoTimeout(300);
            assertThatThrownBy(() -> receiver.receive(new DatagramPacket(new byte[512], 512)))
                    .as("no fourth packet").isInstanceOf(java.net.SocketTimeoutException.class);

            final byte[] expected = expectedPacket();
            assertThat(packets).hasSize(3).allSatisfy(p -> {
                assertThat(p).hasSize(102);
                assertThat(p).isEqualTo(expected);
            });
            assertThat(sendMillis).as("two 100 ms gaps between three packets").isBetween(190L, 1_000L);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"00:00:5E:00:53:2A", "00-00-5e-00-53-2a", "00:00:5e:00:53:2A", " 00:00:5E:00:53:2A "})
    @DisplayName("AC1 TV-WOL-R6: both MAC forms parse, in any case")
    void acceptsBothForms(final String mac) {
        assertThat(WakeOnLan.isValidMac(mac)).isTrue();
        assertThat(WakeOnLan.magicPacket(mac)).isEqualTo(expectedPacket());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "00:00:5E:00:53", "00:00:5E:00:53:2A:01", "00:00-5E:00:53:2A", "0000.5E00.532A",
            "00005E00532A", "00:00:5E:00:53:2G", "0:0:5E:0:53:2A"})
    @DisplayName("AC1 TV-WOL-R6: any other MAC form is rejected")
    void rejectsOtherForms(final String mac) {
        assertThat(WakeOnLan.isValidMac(mac)).isFalse();
        assertThatThrownBy(() -> WakeOnLan.magicPacket(mac)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("TV-WOL-R2: the broadcast address is an IPv4 address in dotted form")
    void broadcastForms() {
        assertThat(WakeOnLan.isValidBroadcast("255.255.255.255")).isTrue();
        assertThat(WakeOnLan.isValidBroadcast("192.0.2.255")).isTrue();
        assertThat(WakeOnLan.isValidBroadcast(null)).isFalse();
        assertThat(WakeOnLan.isValidBroadcast("192.0.2")).isFalse();
        assertThat(WakeOnLan.isValidBroadcast("192.0.2.256")).isFalse();
        assertThat(WakeOnLan.isValidBroadcast("tv.local")).isFalse();
        assertThat(WakeOnLan.isValidBroadcast("ff02::1")).isFalse();
    }

    @Test
    @DisplayName("TV-WOL-R7: a send the JDK refuses (port 0) throws an IOException")
    void refusedSendThrows() {
        assertThatThrownBy(() -> new WakeOnLan(0).send("00:00:5E:00:53:2A", "127.0.0.1"))
                .isInstanceOf(SocketException.class);
    }

    private static byte[] expectedPacket() {
        final byte[] packet = new byte[102];
        Arrays.fill(packet, 0, 6, (byte) 0xFF);
        for (int i = 0; i < 16; i++) {
            System.arraycopy(MAC, 0, packet, 6 + i * 6, 6);
        }
        return packet;
    }
}
