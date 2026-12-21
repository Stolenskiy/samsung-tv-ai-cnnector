package dev.tvagent.tv;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.time.Duration;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * Wake-on-LAN magic packets over UDP broadcast. A TV in standby that does not answer the local API
 * can only be woken this way from the PC (F-TV-002). Never logs the MAC address.
 */
public final class WakeOnLan {

    /** UDP port the packets go to (TV-WOL-R1). */
    public static final int DEFAULT_PORT = 9;
    /** Broadcast address used when a TV has no {@code wol-broadcast} (TV-WOL-R2). */
    public static final String DEFAULT_BROADCAST = "255.255.255.255";
    /** 6 bytes {@code 0xFF}, then the 6-byte MAC 16 times. */
    public static final int PACKET_LENGTH = 102;
    /** How many packets one wake sends. */
    public static final int REPEATS = 3;
    /** Pause between two packets. */
    public static final Duration GAP = Duration.ofMillis(100);

    private static final System.Logger LOG = System.getLogger(WakeOnLan.class.getName());
    private static final Pattern MAC = Pattern.compile("[0-9A-Fa-f]{2}([:-])(?:[0-9A-Fa-f]{2}\\1){4}[0-9A-Fa-f]{2}");
    private static final Pattern DOTTED_IPV4 = Pattern.compile("\\d{1,3}(?:\\.\\d{1,3}){3}");

    private final int port;

    /**
     * @param port UDP port to send to: {@link #DEFAULT_PORT} for TVs, another one in tests (the JDK
     *             refuses to send to port 0)
     */
    public WakeOnLan(final int port) {
        if (port < 0 || port > 65_535) {
            throw new IllegalArgumentException("port out of range: " + port);
        }
        this.port = port;
    }

    /** Whether {@code mac} is {@code AA:BB:CC:DD:EE:FF} or {@code AA-BB-CC-DD-EE-FF}, in any case. */
    // Implements: TV-WOL-R6
    public static boolean isValidMac(final String mac) {
        return mac != null && MAC.matcher(mac.strip()).matches();
    }

    /** Whether {@code address} is an IPv4 address in dotted form {@code a.b.c.d}. */
    // Implements: TV-WOL-R2
    public static boolean isValidBroadcast(final String address) {
        if (address == null || !DOTTED_IPV4.matcher(address.strip()).matches()) {
            return false;
        }
        try {
            Inet4Address.ofLiteral(address.strip());
            return true;
        } catch (final IllegalArgumentException e) {
            return false;
        }
    }

    /** The magic packet for {@code mac}; see {@link #isValidMac}. */
    // Implements: TV-WOL-R1
    public static byte[] magicPacket(final String mac) {
        if (!isValidMac(mac)) {
            throw new IllegalArgumentException("not a MAC address in the form AA:BB:CC:DD:EE:FF or AA-BB-CC-DD-EE-FF");
        }
        final byte[] address = HexFormat.of().parseHex(mac.strip().replace(":", "").replace("-", ""));
        final byte[] packet = new byte[PACKET_LENGTH];
        for (int i = 0; i < 6; i++) {
            packet[i] = (byte) 0xFF;
        }
        for (int copy = 0; copy < 16; copy++) {
            System.arraycopy(address, 0, packet, 6 + copy * address.length, address.length);
        }
        return packet;
    }

    /**
     * Sends {@link #REPEATS} magic packets for {@code mac} to {@code broadcast}, {@link #GAP} apart.
     *
     * @throws IllegalArgumentException when {@code mac} or {@code broadcast} is malformed
     * @throws IOException              when the operating system refuses to send
     */
    // Implements: TV-WOL-R1
    public void send(final String mac, final String broadcast) throws IOException {
        if (!isValidBroadcast(broadcast)) {
            throw new IllegalArgumentException("not an IPv4 address in dotted form: " + broadcast);
        }
        final byte[] packet = magicPacket(mac);
        final InetAddress address = Inet4Address.ofLiteral(broadcast.strip());
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setBroadcast(true);
            for (int i = 0; i < REPEATS; i++) {
                if (i > 0) {
                    pause();
                }
                socket.send(new DatagramPacket(packet, packet.length, address, port));
            }
        }
        LOG.log(System.Logger.Level.DEBUG, "Sent {0} magic packets to {1}:{2}", REPEATS, broadcast, port);
    }

    private static void pause() throws InterruptedIOException {
        try {
            Thread.sleep(GAP);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("interrupted between magic packets");
        }
    }
}
