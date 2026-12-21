package dev.tvagent.mcp.tools;

import dev.tvagent.mcp.config.TvAgentHome;
import dev.tvagent.mcp.config.TvAgentProperties;
import dev.tvagent.mcp.tv.TvChannels;
import dev.tvagent.mcp.tv.TvRegistry;
import dev.tvagent.tv.StatusProbe;
import dev.tvagent.tv.StatusResult;
import dev.tvagent.tv.TvTarget;
import dev.tvagent.tv.WakeOnLan;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Locale;

/** The {@code tv_power_on} tool (F-TV-002). */
@Component
public class TvPowerOnTools {

    /** How often the TV is asked whether it is on, and how long one answer may take (TV-WOL-R4). */
    static final Duration POLL_INTERVAL = Duration.ofSeconds(1);

    private static final Logger LOG = LoggerFactory.getLogger(TvPowerOnTools.class);

    private final TvRegistry registry;
    private final WakeOnLan wakeOnLan;
    private final TvAgentHome home;
    private final Duration powerOnTimeout;
    private final StatusProbe probe = new StatusProbe(POLL_INTERVAL);

    public TvPowerOnTools(final TvRegistry registry, final WakeOnLan wakeOnLan, final TvAgentProperties properties,
                          final TvAgentHome home) {
        this.registry = registry;
        this.wakeOnLan = wakeOnLan;
        this.home = home;
        this.powerOnTimeout = properties.powerOnTimeout();
    }

    // Implements: TV-WOL-R8
    @McpTool(name = "tv_power_on",
            description = """
                    Turns on one of the user's Samsung TVs from standby with Wake-on-LAN. If the TV already \
                    reports that it is on, nothing is sent (ALREADY_ON). Otherwise it sends the wake packets \
                    and waits until the TV reports that it is on, for up to the power-on timeout (20 seconds \
                    unless `power-on-timeout` is set in config.yml). Returns ON (with the seconds it took), \
                    ALREADY_ON, NO_RESPONSE, NOT_CONFIGURED (no MAC address in config.yml), SEND_FAILED or \
                    NOT_STARTED, with a hint. ON means the TV reports power state "on"; the server cannot see \
                    the screen, so ask the user when the picture matters.""",
            annotations = @McpTool.McpAnnotations(title = "Turn on a TV", readOnlyHint = false,
                    destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public TvPowerOnResult tvPowerOn(
            @McpToolParam(description = "Optional TV id, name or room (for example \"bedroom\" or \"спальня\"). "
                    + "Omit to use the default TV.", required = false) final String tv) {
        if (!registry.problems().isEmpty()) {
            return new TvPowerOnResult(TvPowerOnResult.NOT_STARTED, null, "The configuration has problems.",
                    "Fix these problems in " + home.configFile() + ", then restart the server (restart Claude "
                            + "Desktop, or start a new Claude Code session).", null, registry.problems());
        }
        final TvPowerOnResult result = switch (registry.selectOne(tv)) {
            case TvRegistry.Selection.Failed failed ->
                    TvPowerOnResult.of(TvPowerOnResult.NOT_STARTED, null, failed.message(), null);
            case TvRegistry.Selection.Selected selected -> powerOn(selected.tvs().getFirst());
        };
        LOG.info("tv_power_on {}: {} ({})", result.tv(), result.status(), result.message());
        return result;
    }

    // Implements: TV-WOL-R3, TV-WOL-R5, TV-WOL-R7
    private TvPowerOnResult powerOn(final TvAgentProperties.Tv tv) {
        final TvTarget target = TvChannels.targetOf(tv);
        final StatusResult before = probe.probeOnce(target);
        if (isOn(before)) {
            return TvPowerOnResult.of(TvPowerOnResult.ALREADY_ON, tv.id(),
                    label(tv) + " already reports that it is on; no wake packet was sent.", null);
        }
        if (tv.mac() == null || tv.mac().isBlank()) {
            return TvPowerOnResult.of(TvPowerOnResult.NOT_CONFIGURED, tv.id(),
                    label(tv) + " has no mac in config.yml, so it cannot be woken.",
                    "Add `mac` for this TV in " + home.configFile() + ": it is the `wifiMac` field of the TV's "
                            + "device info (http://" + target.uriHost() + ":" + target.restPort()
                            + "/api/v2/, read while the TV answers), then restart the server.");
        }
        final long start = System.nanoTime();
        try {
            wakeOnLan.send(tv.mac(), tv.wolBroadcast());
        } catch (final IOException e) {
            return TvPowerOnResult.of(TvPowerOnResult.SEND_FAILED, tv.id(),
                    "This PC could not send the wake packets to " + tv.wolBroadcast() + ": " + messageOf(e),
                    "Check that this PC is connected to the home network, and that wol-broadcast in config.yml "
                            + "(default 255.255.255.255) is the broadcast address of the TV's network.");
        }
        return waitUntilOn(tv, target, start, before);
    }

    // Implements: TV-WOL-R4
    private TvPowerOnResult waitUntilOn(final TvAgentProperties.Tv tv, final TvTarget target, final long start,
                                        final StatusResult before) {
        final long deadline = start + powerOnTimeout.toNanos();
        StatusResult last = before;
        for (int poll = 1; ; poll++) {
            final long next = start + POLL_INTERVAL.toNanos() * poll;
            if (next > deadline || !sleepUntil(next)) {
                break;
            }
            last = probe.probeOnce(target);
            if (isOn(last)) {
                final double seconds = Math.round((System.nanoTime() - start) / 100_000_000.0) / 10.0;
                return new TvPowerOnResult(TvPowerOnResult.ON, tv.id(), label(tv) + " is on: it reported power "
                        + "state \"on\" " + seconds + " s after the wake packets. The picture may take a few more "
                        + "seconds.", null, seconds, List.of());
            }
        }
        return TvPowerOnResult.of(TvPowerOnResult.NO_RESPONSE, tv.id(),
                "Sent the wake packets, but " + label(tv) + " did not report that it is on within "
                        + powerOnTimeout.toSeconds() + " s; last check: " + describe(last) + ".",
                "Ask the user whether the TV turned on. If not: on the TV, \"Power On with Mobile\" (or a similar "
                        + "network standby setting) must be on; a TV on Wi-Fi may not wake from deep standby after "
                        + "a long time off; the mac in config.yml must be the TV's wifiMac; this PC must be on the "
                        + "same network as the TV (or wol-broadcast must be the broadcast address of the TV's "
                        + "subnet).");
    }

    private static boolean isOn(final StatusResult result) {
        return result instanceof StatusResult.Reachable reachable
                && "on".equals(nullToEmpty(reachable.info().powerState()).strip().toLowerCase(Locale.ROOT));
    }

    private static String describe(final StatusResult result) {
        return switch (result) {
            case StatusResult.Reachable reachable -> "the TV answered with power state \""
                    + nullToEmpty(reachable.info().powerState()) + "\", not \"on\"";
            case StatusResult.Unreachable unreachable -> "the TV did not answer (" + unreachable.reason() + ": "
                    + unreachable.detail() + ")";
        };
    }

    /** Sleeps until {@code nanoTime}; false when interrupted. */
    private static boolean sleepUntil(final long nanoTime) {
        final long wait = nanoTime - System.nanoTime();
        if (wait <= 0) {
            return true;
        }
        try {
            Thread.sleep(Duration.ofNanos(wait));
            return true;
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static String label(final TvAgentProperties.Tv tv) {
        return tv.name() == null || tv.name().isBlank() ? tv.id() : tv.name() + " (" + tv.id() + ")";
    }

    private static String messageOf(final IOException e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    private static String nullToEmpty(final String value) {
        return value == null ? "" : value;
    }
}
