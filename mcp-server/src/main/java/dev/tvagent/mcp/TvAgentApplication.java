package dev.tvagent.mcp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

import java.util.Map;

/** TV Agent MCP server: started by Claude Desktop over stdio (ADR-0003, ADR-0007). */
@SpringBootApplication
@ConfigurationPropertiesScan
public class TvAgentApplication {

    // Implements: FND-MCP-R1, FND-MCP-R2, FND-REG-R3
    public static void main(final String[] args) {
        final SpringApplication application = new SpringApplication(TvAgentApplication.class);
        // Read only the bundled application.yml (it imports TV_AGENT_HOME/config.yml): Claude Desktop
        // may start the server in any directory, and a stray ./application.yml there must not be
        // able to turn the banner on and break the stdout protocol.
        application.setDefaultProperties(Map.of("spring.config.location", "optional:classpath:/"));
        application.run(args);
    }
}
