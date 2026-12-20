package dev.tvagent.mcp.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.context.properties.bind.Name;

import java.time.Duration;
import java.util.List;

/**
 * Settings under {@code tv-agent} in {@code TV_AGENT_HOME/config.yml} or environment variables
 * (ADR-0006). Semantic validation (ids, hosts, defaults) is done by
 * {@link dev.tvagent.mcp.tv.TvRegistry}, so those problems never stop the server (FND-MCP-R4).
 * Malformed YAML or a value of the wrong type still fails startup; {@code scripts/init.sh} shows
 * the error.
 *
 * @param tvs           the TVs of the household
 * @param statusTimeout timeout of one status probe
 */
// Implements: FND-MCP-R3
@ConfigurationProperties("tv-agent")
public record TvAgentProperties(@DefaultValue List<Tv> tvs, @DefaultValue("3s") Duration statusTimeout) {

    public TvAgentProperties {
        tvs = tvs == null ? List.of() : List.copyOf(tvs);
        statusTimeout = statusTimeout == null ? Duration.ofSeconds(3) : statusTimeout;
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
     * @param isDefault whether this TV is used when a tool gets no {@code tv} argument
     */
    public record Tv(String id, String name, @DefaultValue List<String> rooms, String host, String mac,
                     @DefaultValue("8001") int restPort, @Name("default") @DefaultValue("false") boolean isDefault) {

        public Tv {
            rooms = rooms == null ? List.of() : List.copyOf(rooms);
        }
    }
}
