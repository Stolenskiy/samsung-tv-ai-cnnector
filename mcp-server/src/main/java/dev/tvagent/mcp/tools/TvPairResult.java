package dev.tvagent.mcp.tools;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * Result of {@code tv_pair}; never contains the token (TV-TOKEN-R2).
 *
 * @param status         PAIRED, UNAUTHORIZED, TIMEOUT, UNREACHABLE, CERTIFICATE_CHANGED, or NOT_STARTED
 *                       when no TV could be chosen
 * @param tv             id of the TV
 * @param message        what happened
 * @param hint           what the user or Claude can do next
 * @param configProblems problems that stop TV tools from acting (FND-MCP-R4)
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record TvPairResult(String status, String tv, String message, String hint, List<String> configProblems) {

    public static final String NOT_STARTED = "NOT_STARTED";
}
