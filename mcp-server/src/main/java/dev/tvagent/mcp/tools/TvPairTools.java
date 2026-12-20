package dev.tvagent.mcp.tools;

import dev.tvagent.mcp.config.TvAgentHome;
import dev.tvagent.mcp.config.TvAgentProperties;
import dev.tvagent.mcp.tv.TvChannels;
import dev.tvagent.mcp.tv.TvRegistry;
import dev.tvagent.tv.ChannelFailure;
import dev.tvagent.tv.PairingResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.util.List;

/** The {@code tv_pair} tool (F-TV-001). */
@Component
public class TvPairTools {

    private static final Logger LOG = LoggerFactory.getLogger(TvPairTools.class);

    private final TvRegistry registry;
    private final TvChannels channels;
    private final TvAgentHome home;

    public TvPairTools(final TvRegistry registry, final TvChannels channels, final TvAgentHome home) {
        this.registry = registry;
        this.channels = channels;
        this.home = home;
    }

    // Implements: TV-PAIR-R7
    @McpTool(name = "tv_pair",
            description = """
                    Pairs TV Agent with one of the user's Samsung TVs, so that the tools that control a TV \
                    can use it. The first pairing, and any pairing with `reset`, shows an allow/deny prompt on \
                    the TV screen. Before calling, tell the user that a prompt will appear on that TV and that \
                    they must accept it with the TV remote within the pairing timeout (30 seconds unless \
                    `pairing-timeout` is set in config.yml). A TV that is already \
                    paired connects without a prompt. Use `reset: true` only when the result was \
                    CERTIFICATE_CHANGED and the user confirms the TV was replaced or reset. Returns PAIRED, \
                    UNAUTHORIZED, TIMEOUT, UNREACHABLE, CERTIFICATE_CHANGED or NOT_STARTED, with a hint.""",
            annotations = @McpTool.McpAnnotations(title = "Pair with a TV", readOnlyHint = false,
                    destructiveHint = false, idempotentHint = false, openWorldHint = false))
    public TvPairResult tvPair(
            @McpToolParam(description = "Optional TV id, name or room (for example \"bedroom\" or \"спальня\"). "
                    + "Omit to use the default TV.", required = false) final String tv,
            @McpToolParam(description = "Forget the stored pairing and pair from scratch (the TV shows its prompt "
                    + "again). Default false.", required = false) final Boolean reset) {
        if (!registry.problems().isEmpty()) {
            return new TvPairResult(TvPairResult.NOT_STARTED, null, "The configuration has problems.",
                    "Fix these problems in " + home.configFile() + ", then restart the server (restart Claude "
                            + "Desktop, or start a new Claude Code session).", registry.problems());
        }
        return switch (registry.selectOne(tv)) {
            case TvRegistry.Selection.Failed failed -> new TvPairResult(TvPairResult.NOT_STARTED, null,
                    failed.message(), null, List.of());
            case TvRegistry.Selection.Selected selected -> pair(selected.tvs().getFirst(), Boolean.TRUE.equals(reset));
        };
    }

    private TvPairResult pair(final TvAgentProperties.Tv tv, final boolean reset) {
        final boolean wasPaired = !reset && channels.isPaired(tv);
        final PairingResult result = channels.pair(tv, reset);
        final TvPairResult answer = switch (result) {
            case PairingResult.Paired paired -> new TvPairResult("PAIRED", tv.id(),
                    paired.tokenIssued() || !wasPaired
                            ? "Paired with " + label(tv) + ". TV Agent can now control this TV."
                            : "Already paired with " + label(tv) + ": the TV accepted the stored token without a prompt.",
                    null, List.of());
            case PairingResult.Failed failed -> new TvPairResult(failed.failure().name(), tv.id(),
                    failed.detail(), hintFor(failed.failure()), List.of());
        };
        LOG.info("tv_pair {}: {} ({})", tv.id(), answer.status(), answer.message());
        return answer;
    }

    private static String label(final TvAgentProperties.Tv tv) {
        return tv.name() == null || tv.name().isBlank() ? tv.id() : tv.name() + " (" + tv.id() + ")";
    }

    // Implements: TV-PAIR-R3, TV-PAIR-R4, TV-PAIR-R6
    private static String hintFor(final ChannelFailure failure) {
        return switch (failure) {
            case UNAUTHORIZED -> "The TV did not allow TV Agent. Ask the user to accept the prompt on the TV with the "
                    + "remote, or to allow \"TV Agent\" in the TV's Device Connection Manager (Settings > General > "
                    + "External Device Manager), then call tv_pair again.";
            case TIMEOUT -> "Nobody accepted the prompt in time; it may still be on the TV screen. Ask the user to "
                    + "accept it or close it, then call tv_pair again.";
            case UNREACHABLE -> "The TV's remote-control port did not answer. Check with tv_status that the TV is on "
                    + "and reachable; ws-port in config.yml must be the TV's secure port (8002).";
            case CERTIFICATE_CHANGED -> "The TV presented a different certificate than when it was paired. If the TV "
                    + "was replaced or reset, call tv_pair with reset: true (a prompt appears on the TV). Otherwise "
                    + "another device may be answering at this address; check the host in config.yml.";
        };
    }
}
