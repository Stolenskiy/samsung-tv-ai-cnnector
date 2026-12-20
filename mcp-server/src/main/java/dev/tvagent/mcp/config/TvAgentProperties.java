package dev.tvagent.mcp.config;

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
 */
// Implements: FND-MCP-R3
public record TvAgentProperties(@DefaultValue List<Tv> tvs, @DefaultValue("3s") Duration statusTimeout,
                                @DefaultValue("30s") Duration pairingTimeout) {

    public TvAgentProperties {
        tvs = tvs == null ? List.of() : List.copyOf(tvs);
        statusTimeout = statusTimeout == null ? Duration.ofSeconds(3) : statusTimeout;
        pairingTimeout = pairingTimeout == null ? Duration.ofSeconds(30) : pairingTimeout;
    }

    /**
     * One TV.
     *
     * @param id        short stable id used in tool calls and logs
     * @param name      free-text name
     * @param rooms     room aliases the user may say
     * @param host      IP address or host name
     * @param mac       MAC address for Wake-on-LAN (optional until power-on exists)
     * @param restPort  REST API port, 8001 on real TVs
     * @param wsPort    remote-control channel port (TLS WebSocket), 8002 on real TVs
     * @param isDefault whether this TV is used when a tool gets no {@code tv} argument
     */
    public record Tv(String id, String name, @DefaultValue List<String> rooms, String host, String mac,
                     @DefaultValue("8001") int restPort, @DefaultValue("8002") int wsPort,
                     @Name("default") @DefaultValue("false") boolean isDefault) {

        public Tv {
            rooms = rooms == null ? List.of() : List.copyOf(rooms);
        }
    }
}
