package dev.tvagent.mcp.config;

import dev.tvagent.tv.StatusProbe;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires the plain-Java TV client into Spring. */
@Configuration(proxyBeanMethods = false)
public class TvClientConfiguration {

    @Bean
    StatusProbe statusProbe(final TvAgentProperties properties) {
        return new StatusProbe(properties.statusTimeout());
    }
}
