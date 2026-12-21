package dev.tvagent.mcp.tools;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * Result of {@code tv_power_on}; never contains the MAC address.
 *
 * @param status         ON, ALREADY_ON, NO_RESPONSE, NOT_CONFIGURED, SEND_FAILED, or NOT_STARTED when no
 *                       TV could be chosen
 * @param tv             id of the TV
 * @param message        what happened
 * @param hint           what the user or Claude can do next
 * @param seconds        for ON: seconds from the first wake packet until the TV reported it is on
 * @param configProblems problems that stop TV tools from acting (FND-MCP-R4)
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record TvPowerOnResult(String status, String tv, String message, String hint, Double seconds,
                              List<String> configProblems) {

    public static final String ON = "ON";
    public static final String ALREADY_ON = "ALREADY_ON";
    public static final String NO_RESPONSE = "NO_RESPONSE";
    public static final String NOT_CONFIGURED = "NOT_CONFIGURED";
    public static final String SEND_FAILED = "SEND_FAILED";
    public static final String NOT_STARTED = "NOT_STARTED";

    static TvPowerOnResult of(final String status, final String tv, final String message, final String hint) {
        return new TvPowerOnResult(status, tv, message, hint, null, List.of());
    }
}
