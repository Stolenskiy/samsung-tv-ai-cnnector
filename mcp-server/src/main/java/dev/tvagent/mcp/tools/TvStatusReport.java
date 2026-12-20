package dev.tvagent.mcp.tools;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Result of {@code tv_status}.
 *
 * @param configFile     where the server reads the TV list from
 * @param configProblems problems that stop TV tools from acting (FND-MCP-R4)
 * @param error          why no TV was selected (unknown {@code tv} argument)
 * @param message        guidance when there is nothing to report (no TVs configured)
 * @param tvs            one entry per selected TV
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record TvStatusReport(String configFile, List<String> configProblems, String error, String message,
                             List<TvStatus> tvs) {

    /**
     * Status of one TV (TV-STATUS-R2). Device fields are present only when reachable; reason and
     * hint only when not. {@code paired} comes from the token store (TV-PAIR-R9); it is absent when
     * the store cannot be read.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TvStatus(
            String id,
            String name,
            List<String> rooms,
            @JsonProperty("default") boolean isDefault,
            boolean reachable,
            Boolean paired,
            String reason,
            String hint,
            Long responseTimeMs,
            String modelName,
            String modelCode,
            String tvName,
            String os,
            String apiVersion,
            String powerState,
            String networkType,
            Boolean tokenAuthSupport) {
    }
}
