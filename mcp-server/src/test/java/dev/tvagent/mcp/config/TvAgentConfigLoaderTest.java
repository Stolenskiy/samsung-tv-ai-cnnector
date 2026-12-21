package dev.tvagent.mcp.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TvAgentConfigLoaderTest {

    @TempDir
    Path home;

    private Path config(final String yaml) throws IOException {
        return Files.writeString(home.resolve("config.yml"), yaml);
    }

    private static StandardEnvironment environment(final Map<String, Object> variables) {
        final StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().addFirst(new SystemEnvironmentPropertySource(
                StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, variables));
        return environment;
    }

    @Test
    @DisplayName("FND-MCP-R3, TV-PAIR-R4, TV-WOL-R2, TV-WOL-R4: a valid file binds every field, pairing-timeout, "
            + "power-on-timeout, ws-port and wol-broadcast included")
    void validFile() throws IOException {
        final LoadedConfig loaded = TvAgentConfigLoader.load(environment(Map.of()), config("""
                tv-agent:
                  status-timeout: 2s
                  pairing-timeout: 45s
                  power-on-timeout: 25s
                  tvs:
                    - id: qn85c
                      name: Samsung QN85C
                      rooms: [bedroom, спальня]
                      host: 192.0.2.10
                      mac: "00:00:5E:00:53:01"
                      wol-broadcast: 192.0.2.255
                      rest-port: 8001
                      ws-port: 8443
                      default: true
                """));
        assertThat(loaded.problems()).isEmpty();
        assertThat(loaded.properties().statusTimeout()).isEqualTo(Duration.ofSeconds(2));
        assertThat(loaded.properties().pairingTimeout()).isEqualTo(Duration.ofSeconds(45));
        assertThat(loaded.properties().powerOnTimeout()).isEqualTo(Duration.ofSeconds(25));
        assertThat(loaded.properties().tvs()).containsExactly(new TvAgentProperties.Tv("qn85c", "Samsung QN85C",
                java.util.List.of("bedroom", "спальня"), "192.0.2.10", "00:00:5E:00:53:01", "192.0.2.255", 8001, 8443,
                true));
    }

    @Test
    @DisplayName("FND-MCP-R3: no file gives defaults and no problems")
    void missingFile() {
        final LoadedConfig loaded = TvAgentConfigLoader.load(environment(Map.of()), home.resolve("config.yml"));
        assertThat(loaded.problems()).isEmpty();
        assertThat(loaded.properties().tvs()).isEmpty();
        assertThat(loaded.properties().pairingTimeout()).isEqualTo(Duration.ofSeconds(30));
        assertThat(loaded.properties().statusTimeout()).isEqualTo(Duration.ofSeconds(3));
        assertThat(loaded.properties().powerOnTimeout()).isEqualTo(Duration.ofSeconds(20));
    }

    @Test
    @DisplayName("FND-MCP-R3: an environment variable overrides the file")
    void environmentWins() throws IOException {
        final LoadedConfig loaded = TvAgentConfigLoader.load(environment(Map.of("TV_AGENT_STATUS_TIMEOUT", "5s")),
                config("""
                        tv-agent:
                          status-timeout: 2s
                          tvs:
                            - id: a
                              host: 192.0.2.1
                        """));
        assertThat(loaded.problems()).isEmpty();
        assertThat(loaded.properties().statusTimeout()).isEqualTo(Duration.ofSeconds(5));
        assertThat(loaded.properties().tvs()).extracting(TvAgentProperties.Tv::id).containsExactly("a");
    }

    @Test
    @DisplayName("FND-MCP-R4: malformed YAML is a problem with the file and line, not an exception")
    void malformedYaml() throws IOException {
        final LoadedConfig loaded = TvAgentConfigLoader.load(environment(Map.of("TV_AGENT_STATUS_TIMEOUT", "4s")),
                config("""
                        tv-agent:
                          tvs: [
                            - id: a
                        """));
        assertThat(loaded.problems()).singleElement().asString()
                .contains("config.yml is not valid YAML").contains("line");
        assertThat(loaded.properties().tvs()).isEmpty();
        assertThat(loaded.properties().statusTimeout()).isEqualTo(Duration.ofSeconds(4));
    }

    @Test
    @DisplayName("FND-MCP-R4: a value of the wrong type names the setting and the value")
    void wrongType() throws IOException {
        final LoadedConfig loaded = TvAgentConfigLoader.load(environment(Map.of()), config("""
                tv-agent:
                  tvs:
                    - id: a
                      host: 192.0.2.1
                      rest-port: abc
                """));
        assertThat(loaded.problems()).singleElement().asString()
                .contains("tv-agent.tvs[0].rest-port").contains("abc");
        assertThat(loaded.properties().tvs()).isEmpty();
    }

    @Test
    @DisplayName("FND-MCP-R4: a bad duration in an environment variable is reported too")
    void wrongTypeInEnvironment() throws IOException {
        final LoadedConfig loaded = TvAgentConfigLoader.load(environment(Map.of("TV_AGENT_STATUS_TIMEOUT", "3 sec")),
                config("tv-agent:\n  tvs: []\n"));
        assertThat(loaded.problems()).singleElement().asString().contains("tv-agent.status-timeout").contains("3 sec");
        assertThat(loaded.properties().statusTimeout()).isEqualTo(Duration.ofSeconds(3));
    }
}
