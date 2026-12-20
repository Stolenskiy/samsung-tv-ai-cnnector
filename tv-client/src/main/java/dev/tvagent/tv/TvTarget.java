package dev.tvagent.tv;

import java.util.Objects;

/**
 * Network address of one TV as the client needs it. Ports are configurable so tests can point
 * the client at the fake TV.
 *
 * @param id       stable id from the configuration, used in logs and as the token file name
 * @param host     IP address or host name
 * @param restPort port of the plain-HTTP REST API (8001 on real TVs)
 * @param wsPort   port of the TLS remote-control channel (8002 on real TVs)
 */
public record TvTarget(String id, String host, int restPort, int wsPort) {

    public static final int DEFAULT_REST_PORT = 8001;
    public static final int DEFAULT_WS_PORT = 8002;

    public TvTarget {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(host, "host");
        checkPort("restPort", restPort);
        checkPort("wsPort", wsPort);
    }

    /** A target with the default remote-channel port. */
    public TvTarget(final String id, final String host, final int restPort) {
        this(id, host, restPort, DEFAULT_WS_PORT);
    }

    /** The host as it goes into a URI: IPv6 addresses in brackets. */
    public String uriHost() {
        return host.indexOf(':') >= 0 && !host.startsWith("[") ? "[" + host + "]" : host;
    }

    private static void checkPort(final String name, final int port) {
        if (port < 1 || port > 65_535) {
            throw new IllegalArgumentException(name + " out of range: " + port);
        }
    }
}
