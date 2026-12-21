package dev.tvagent.mcp.config;

import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.bind.PropertySourcesPlaceholdersResolver;
import org.springframework.boot.context.properties.source.ConfigurationPropertySource;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads {@code TV_AGENT_HOME/config.yml} and binds {@code tv-agent.*} from it and from the
 * environment, where environment variables win (FND-MCP-R3). Malformed YAML and values of the
 * wrong type become problems instead of startup failures, so the tools can report them
 * (FND-MCP-R4).
 */
public final class TvAgentConfigLoader {

    private static final String PREFIX = "tv-agent";
    private static final int MAX_MESSAGE = 600;

    private TvAgentConfigLoader() {
    }

    // Implements: FND-MCP-R3, FND-MCP-R4
    public static LoadedConfig load(final ConfigurableEnvironment environment, final Path configFile) {
        final List<ConfigurationPropertySource> sources = new ArrayList<>();
        ConfigurationPropertySources.get(environment).forEach(sources::add);
        if (Files.isRegularFile(configFile)) {
            try {
                final List<PropertySource<?>> documents =
                        new YamlPropertySourceLoader().load("config.yml", new FileSystemResource(configFile));
                ConfigurationPropertySources.from(documents).forEach(sources::add);
            } catch (final IOException | RuntimeException e) {
                return failed(environment, configFile + " is not valid YAML: " + shorten(e.getMessage()));
            }
        }
        final Binder binder = new Binder(sources, new PropertySourcesPlaceholdersResolver(environment));
        try {
            return LoadedConfig.of(binder.bindOrCreate(PREFIX, TvAgentProperties.class));
        } catch (final BindException e) {
            return failed(environment, describe(e));
        }
    }

    /** No TVs; the timeouts still come from the environment when they bind there. */
    private static LoadedConfig failed(final ConfigurableEnvironment environment, final String problem) {
        return new LoadedConfig(timeoutsFromEnvironment(environment), List.of(problem));
    }

    private static TvAgentProperties timeoutsFromEnvironment(final ConfigurableEnvironment environment) {
        final Binder binder = new Binder(ConfigurationPropertySources.get(environment),
                new PropertySourcesPlaceholdersResolver(environment));
        try {
            final TvAgentProperties bound = binder.bindOrCreate(PREFIX, TvAgentProperties.class);
            return new TvAgentProperties(List.of(), bound.statusTimeout(), bound.pairingTimeout(),
                    bound.powerOnTimeout());
        } catch (final BindException e) {
            return new TvAgentProperties(List.of(), null, null, null);
        }
    }

    private static String describe(final BindException e) {
        final String name = e.getProperty() != null ? e.getProperty().getName().toString() : e.getName().toString();
        final StringBuilder text = new StringBuilder("Invalid value for ").append(name);
        if (e.getProperty() != null) {
            text.append(" ('").append(e.getProperty().getValue()).append("'");
            if (e.getProperty().getOrigin() != null) {
                text.append(", ").append(e.getProperty().getOrigin());
            }
            text.append(')');
        }
        final Throwable cause = NestedExceptionUtils.getMostSpecificCause(e);
        if (cause != e && cause.getMessage() != null) {
            text.append(": ").append(cause.getMessage());
        }
        return shorten(text.toString());
    }

    private static String shorten(final String message) {
        if (message == null) {
            return "unknown error";
        }
        final String oneSpace = message.strip().replaceAll("\\s*\\R\\s*", " ");
        return oneSpace.length() <= MAX_MESSAGE ? oneSpace : oneSpace.substring(0, MAX_MESSAGE) + "…";
    }
}
