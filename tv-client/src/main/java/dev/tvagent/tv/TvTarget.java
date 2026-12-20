package dev.tvagent.tv;

import java.util.Objects;

/**
 * Network address of one TV as the client needs it. Ports are configurable so tests can point
 * the client at the fake TV.
 *
 * @param id       stable id from the configuration, used in logs
 * @param host     IP address or host name
 * @param restPort port of the plain-HTTP REST API (8001 on real TVs)
 */
public record TvTarget(String id, String host, int restPort) {

    public static final int DEFAULT_REST_PORT = 8001;

    public TvTarget {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(host, "host");
        if (restPort < 1 || restPort > 65_535) {
            throw new IllegalArgumentException("restPort out of range: " + restPort);
        }
    }
}
