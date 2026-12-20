package dev.tvagent.mcp.tools;

import dev.tvagent.mcp.config.TvAgentHome;
import dev.tvagent.mcp.config.TvAgentProperties;
import dev.tvagent.mcp.tv.TvChannels;
import dev.tvagent.mcp.tv.TvRegistry;
import dev.tvagent.tv.DeviceInfo;
import dev.tvagent.tv.StatusProbe;
import dev.tvagent.tv.StatusResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** The read-only {@code tv_status} tool (F-FND-004). */
@Component
public class TvStatusTools {

    private static final Logger LOG = LoggerFactory.getLogger(TvStatusTools.class);

    private final TvRegistry registry;
    private final StatusProbe probe;
    private final TvAgentHome home;
    private final TvChannels channels;

    public TvStatusTools(final TvRegistry registry, final StatusProbe probe, final TvAgentHome home,
                         final TvChannels channels) {
        this.registry = registry;
        this.probe = probe;
        this.home = home;
        this.channels = channels;
    }

    // Implements: TV-STATUS-R1, TV-STATUS-R7, FND-MCP-R4
    @McpTool(name = "tv_status",
            description = """
                    Shows which of the user's Samsung TVs are configured and reachable on the home network, \
                    with model, power state and response time, and whether TV Agent is paired with each TV \
                    (`paired`; see tv_pair). Read-only: it never changes anything on a TV and never shows a \
                    prompt. Without `tv` it reports every configured TV.""",
            annotations = @McpTool.McpAnnotations(title = "TV status", readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = false))
    public TvStatusReport tvStatus(
            @McpToolParam(description = "Optional TV id, name or room (for example \"bedroom\" or \"спальня\"). "
                    + "Omit to report all TVs.", required = false) final String tv) {
        final String configFile = home.configFile().toString();
        if (!registry.problems().isEmpty()) {
            return new TvStatusReport(configFile, registry.problems(), null,
                    "Fix these problems in the config file, then restart the server (restart Claude Desktop, or start a new Claude Code session).", List.of());
        }
        if (registry.all().isEmpty()) {
            return new TvStatusReport(configFile, List.of(), null,
                    "No TVs are configured. Create " + configFile
                            + " with your TVs (see README.md, section \"Configure your TVs\"), then restart the server (restart Claude Desktop, or start a new Claude Code session).",
                    List.of());
        }
        return switch (registry.selectForStatus(tv)) {
            case TvRegistry.Selection.Failed failed -> new TvStatusReport(configFile, List.of(), failed.message(), null,
                    List.of());
            case TvRegistry.Selection.Selected selected -> new TvStatusReport(configFile, List.of(), null, null,
                    probeAll(selected.tvs()));
        };
    }

    // Implements: TV-STATUS-R5
    private List<TvStatusReport.TvStatus> probeAll(final List<TvAgentProperties.Tv> tvs) {
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            final List<Future<TvStatusReport.TvStatus>> futures = new ArrayList<>();
            for (final TvAgentProperties.Tv tv : tvs) {
                futures.add(executor.submit(() -> statusOf(tv)));
            }
            final List<TvStatusReport.TvStatus> result = new ArrayList<>();
            for (final Future<TvStatusReport.TvStatus> future : futures) {
                result.add(future.get());
            }
            return result;
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while probing TVs", e);
        } catch (final ExecutionException e) {
            throw new IllegalStateException("Probing TVs failed", e.getCause());
        }
    }

    // Implements: TV-STATUS-R2, TV-STATUS-R4, TV-PAIR-R9
    private TvStatusReport.TvStatus statusOf(final TvAgentProperties.Tv tv) {
        final StatusResult result = probe.probe(TvChannels.targetOf(tv));
        final Boolean paired = pairedOf(tv);
        LOG.info("tv_status {}: {}, paired: {}", tv.id(), result, paired);
        return switch (result) {
            case StatusResult.Reachable reachable -> {
                final DeviceInfo info = reachable.info();
                yield new TvStatusReport.TvStatus(tv.id(), tv.name(), tv.rooms(), tv.isDefault(), true, paired, null, null,
                        reachable.elapsedMillis(), info.modelName(), info.modelCode(), info.tvName(), info.os(),
                        info.apiVersion(), info.powerState(), info.networkType(), info.tokenAuthSupport());
            }
            case StatusResult.Unreachable unreachable -> new TvStatusReport.TvStatus(tv.id(), tv.name(), tv.rooms(),
                    tv.isDefault(), false, paired, unreachable.reason() + ": " + unreachable.detail(),
                    hintFor(unreachable.reason()),
                    unreachable.elapsedMillis(), null, null, null, null, null, null, null, null);
        };
    }

    private Boolean pairedOf(final TvAgentProperties.Tv tv) {
        try {
            return channels.isPaired(tv);
        } catch (final UncheckedIOException e) {
            LOG.warn("tv_status {}: {}", tv.id(), e.getMessage());
            return null;
        }
    }

    private static String hintFor(final StatusResult.Reason reason) {
        return switch (reason) {
            case TIMEOUT -> "No answer: the TV is probably off or in deep standby, or the address in config.yml is "
                    + "wrong, or the TV is on a different subnet than this PC.";
            case REFUSED -> "The address answered but refused the connection: the TV may be starting up or off, "
                    + "or the address belongs to another device.";
            case UNKNOWN_HOST -> "The host in config.yml cannot be resolved; use the TV's IP address.";
            case BAD_RESPONSE -> "Something answered at this address, but not a Samsung TV; check the address in "
                    + "config.yml.";
            case IO_ERROR -> "Network error; check that this PC is on the same network as the TV.";
        };
    }
}
