package dev.tvagent.mcp.config;

import dev.tvagent.tv.WakeOnLan;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.context.properties.bind.Name;

import java.time.Duration;
import java.util.List;

/**
 * Settings under {@code tv-agent} in {@code TV_AGENT_HOME/config.yml} or environment variables
 * (ADR-0006, ADR-0009), bound by {@link TvAgentConfigLoader}. No problem in them stops the
 * server: the loader reports malformed YAML and wrong types, {@link dev.tvagent.mcp.tv.TvRegistry}
 * reports ids, hosts and defaults (FND-MCP-R4).
 *
 * @param tvs            the TVs of the household
 * @param statusTimeout  timeout of one status probe
 * @param pairingTimeout how long {@code tv_pair} waits for the user to accept the prompt (TV-PAIR-R4)
 * @param powerOnTimeout how long {@code tv_power_on} waits for the TV to report it is on (TV-WOL-R4)
 */
// Implements: FND-MCP-R3, TV-WOL-R4
public record TvAgentProperties(@DefaultValue List<Tv> tvs, @DefaultValue("3s") Duration statusTimeout,
                                @DefaultValue("30s") Duration pairingTimeout,
                                @DefaultValue("20s") Duration powerOnTimeout) {

    public TvAgentProperties {
        tvs = tvs == null ? List.of() : List.copyOf(tvs);
        statusTimeout = statusTimeout == null ? Duration.ofSeconds(3) : statusTimeout;
        pairingTimeout = pairingTimeout == null ? Duration.ofSeconds(30) : pairingTimeout;
        powerOnTimeout = powerOnTimeout == null ? Duration.ofSeconds(20) : powerOnTimeout;
    }

    /**
     * One TV.
     *
     * @param id        short stable id used in tool calls and logs
     * @param name      free-text name
     * @param rooms     room aliases the user may say
     * @param host      IP address or host name
     * @param mac          MAC address for Wake-on-LAN (the {@code wifiMac} of the TV's device info);
     *                     without it {@code tv_power_on} cannot work (TV-WOL-R5)
     * @param wolBroadcast where the Wake-on-LAN packets go; blank means {@code 255.255.255.255} (TV-WOL-R2)
     * @param restPort     REST API port, 8001 on real TVs
     * @param wsPort       remote-control channel port (TLS WebSocket), 8002 on real TVs
     * @param isDefault    whether this TV is used when a tool gets no {@code tv} argument
     */
    public record Tv(String id, String name, @DefaultValue List<String> rooms, String host, String mac,
                     String wolBroadcast, @DefaultValue("8001") int restPort, @DefaultValue("8002") int wsPort,
                     @Name("default") @DefaultValue("false") boolean isDefault) {

        // Implements: TV-WOL-R2
        public Tv {
            rooms = rooms == null ? List.of() : List.copyOf(rooms);
            wolBroadcast = wolBroadcast == null || wolBroadcast.isBlank() ? WakeOnLan.DEFAULT_BROADCAST
                    : wolBroadcast.strip();
        }
    }
}
