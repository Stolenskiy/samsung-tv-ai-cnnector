package dev.tvagent.mcp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/** TV Agent MCP server: started by Claude Desktop over stdio (ADR-0003, ADR-0007). */
@SpringBootApplication
@ConfigurationPropertiesScan
public class TvAgentApplication {

    // Implements: FND-MCP-R1
    public static void main(final String[] args) {
        SpringApplication.run(TvAgentApplication.class, args);
    }
}
