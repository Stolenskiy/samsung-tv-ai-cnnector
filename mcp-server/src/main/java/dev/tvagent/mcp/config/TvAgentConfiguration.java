package dev.tvagent.mcp.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.ConfigurableEnvironment;

/** Loads the settings once at startup (ADR-0006, ADR-0009). */
@Configuration(proxyBeanMethods = false)
public class TvAgentConfiguration {

    private static final Logger LOG = LoggerFactory.getLogger(TvAgentConfiguration.class);

    @Bean
    LoadedConfig loadedConfig(final ConfigurableEnvironment environment, final TvAgentHome home) {
        final LoadedConfig config = TvAgentConfigLoader.load(environment, home.configFile());
        config.problems().forEach(problem -> LOG.warn("Configuration problem: {}", problem));
        return config;
    }

    @Bean
    TvAgentProperties tvAgentProperties(final LoadedConfig config) {
        return config.properties();
    }
}
