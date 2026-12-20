package dev.tvagent.mcp.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.file.Path;

/** The local home directory {@code TV_AGENT_HOME} (default {@code ~/.tv-agent}), ADR-0006. */
@Component
public class TvAgentHome {

    private final Path root;

    public TvAgentHome(@Value("${TV_AGENT_HOME:${user.home}/.tv-agent}") final String root) {
        this.root = Path.of(root).toAbsolutePath().normalize();
    }

    public Path root() {
        return root;
    }

    public Path configFile() {
        return root.resolve("config.yml");
    }

    /** Pairing tokens, one file per TV (TV-TOKEN-R1); agents are denied reading it. */
    public Path secretsDir() {
        return root.resolve("secrets");
    }
}
