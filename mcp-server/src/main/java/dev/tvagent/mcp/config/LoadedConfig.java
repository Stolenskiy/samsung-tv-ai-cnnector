package dev.tvagent.mcp.config;

import java.util.List;

/**
 * The settings read at startup and the problems that kept parts of them from being read
 * (FND-MCP-R4). With a problem, {@code properties} holds the defaults: no TVs.
 *
 * @param properties the bound settings
 * @param problems   loading problems in words for the user, empty when the file was read
 */
public record LoadedConfig(TvAgentProperties properties, List<String> problems) {

    public LoadedConfig {
        problems = List.copyOf(problems);
    }

    /** Settings without loading problems, for tests and defaults. */
    public static LoadedConfig of(final TvAgentProperties properties) {
        return new LoadedConfig(properties, List.of());
    }
}
