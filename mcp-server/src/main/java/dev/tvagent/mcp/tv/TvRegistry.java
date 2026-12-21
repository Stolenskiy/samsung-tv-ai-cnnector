package dev.tvagent.mcp.tv;

import dev.tvagent.mcp.config.LoadedConfig;
import dev.tvagent.mcp.config.TvAgentProperties;
import dev.tvagent.tv.TokenStore;
import dev.tvagent.tv.WakeOnLan;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The configured TVs and the rules for choosing one (ADR-0006). Configuration problems are
 * collected, not thrown, so the server always starts and tools can explain them (FND-MCP-R4).
 */
@Component
public class TvRegistry {

    /** Result of choosing TVs for a tool call. */
    public sealed interface Selection {

        /** The TVs the call applies to (one, or all for {@code tv_status} without argument). */
        record Selected(List<TvAgentProperties.Tv> tvs) implements Selection {
        }

        /** Nothing could be chosen; {@code message} explains why for Claude and the user. */
        record Failed(String message) implements Selection {
        }
    }

    private final List<TvAgentProperties.Tv> tvs;
    private final List<String> problems;

    public TvRegistry(final LoadedConfig config) {
        this.tvs = List.copyOf(config.properties().tvs());
        final List<String> all = new ArrayList<>(config.problems());
        all.addAll(validate(this.tvs));
        this.problems = List.copyOf(all);
    }

    public List<TvAgentProperties.Tv> all() {
        return tvs;
    }

    /** Problems in the configuration; while not empty, TV tools report them instead of acting. */
    public List<String> problems() {
        return problems;
    }

    /**
     * Choice for {@code tv_status}: every TV when {@code tvArgument} is blank, otherwise the
     * resolved TV.
     */
    public Selection selectForStatus(final String tvArgument) {
        if (isBlank(tvArgument)) {
            return new Selection.Selected(tvs);
        }
        return resolve(tvArgument);
    }

    /**
     * Choice for tools that act on one TV: the resolved TV, or without argument the default TV
     * (or the only TV).
     */
    // Implements: FND-MCP-R6
    public Selection selectOne(final String tvArgument) {
        if (!isBlank(tvArgument)) {
            return resolve(tvArgument);
        }
        if (tvs.isEmpty()) {
            return new Selection.Failed("No TVs are configured.");
        }
        if (tvs.size() == 1) {
            return new Selection.Selected(List.of(tvs.getFirst()));
        }
        final List<TvAgentProperties.Tv> defaults = tvs.stream().filter(TvAgentProperties.Tv::isDefault).toList();
        if (defaults.size() == 1) {
            return new Selection.Selected(defaults);
        }
        return new Selection.Failed("Several TVs are configured and not exactly one is marked default; "
                + "say which TV to use. " + describeAll());
    }

    // Implements: FND-MCP-R5
    private Selection resolve(final String tvArgument) {
        final String wanted = normalize(tvArgument);
        final List<Function<TvAgentProperties.Tv, List<String>>> levels = List.of(
                tv -> List.of(nullToEmpty(tv.id())),
                tv -> List.of(nullToEmpty(tv.name())),
                TvAgentProperties.Tv::rooms);
        for (final Function<TvAgentProperties.Tv, List<String>> level : levels) {
            final List<TvAgentProperties.Tv> matches = tvs.stream()
                    .filter(tv -> level.apply(tv).stream().map(TvRegistry::normalize).anyMatch(wanted::equals))
                    .toList();
            if (matches.size() == 1) {
                return new Selection.Selected(matches);
            }
            if (matches.size() > 1) {
                return new Selection.Failed("\"" + tvArgument + "\" matches several TVs ("
                        + matches.stream().map(TvAgentProperties.Tv::id).collect(Collectors.joining(", "))
                        + "); use the TV id. " + describeAll());
            }
        }
        return new Selection.Failed("No TV matches \"" + tvArgument + "\". " + describeAll());
    }

    /** One line per TV: id, name and rooms, for error messages. */
    public String describeAll() {
        if (tvs.isEmpty()) {
            return "No TVs are configured.";
        }
        return "Configured TVs: " + tvs.stream()
                .map(tv -> tv.id() + " (" + nullToEmpty(tv.name())
                        + (tv.rooms().isEmpty() ? "" : "; rooms: " + String.join(", ", tv.rooms()))
                        + (tv.isDefault() ? "; default" : "") + ")")
                .collect(Collectors.joining(", ")) + ".";
    }

    // Implements: FND-MCP-R4, TV-TOKEN-R3, TV-WOL-R2, TV-WOL-R6
    private static List<String> validate(final List<TvAgentProperties.Tv> tvs) {
        final List<String> found = new ArrayList<>();
        final Set<String> ids = new HashSet<>();
        for (int i = 0; i < tvs.size(); i++) {
            final TvAgentProperties.Tv tv = tvs.get(i);
            final String label = isBlank(tv.id()) ? "TV #" + (i + 1) : "TV '" + tv.id() + "'";
            if (isBlank(tv.id())) {
                found.add(label + " has no id.");
            } else if (!TokenStore.isValidId(tv.id())) {
                found.add(label + ": the id may contain only letters, digits, '-' and '_' (it names the token file).");
            } else if (!ids.add(normalize(tv.id()))) {
                found.add("Duplicate TV id '" + tv.id() + "'.");
            }
            if (isBlank(tv.host())) {
                found.add(label + " has no host.");
            }
            if (tv.restPort() < 1 || tv.restPort() > 65_535) {
                found.add(label + " has an invalid rest-port " + tv.restPort() + ".");
            }
            if (tv.wsPort() < 1 || tv.wsPort() > 65_535) {
                found.add(label + " has an invalid ws-port " + tv.wsPort() + ".");
            }
            if (!isBlank(tv.mac()) && !WakeOnLan.isValidMac(tv.mac())) {
                found.add(label + " has an invalid mac: write it as AA:BB:CC:DD:EE:FF or AA-BB-CC-DD-EE-FF.");
            }
            if (!WakeOnLan.isValidBroadcast(tv.wolBroadcast())) {
                found.add(label + " has an invalid wol-broadcast '" + tv.wolBroadcast() + "': use an IPv4 address "
                        + "such as 255.255.255.255 or the broadcast address of the TV's subnet.");
            }
        }
        final List<String> defaults = tvs.stream().filter(TvAgentProperties.Tv::isDefault)
                .map(tv -> nullToEmpty(tv.id())).toList();
        if (defaults.size() > 1) {
            found.add("More than one TV is marked default: " + String.join(", ", defaults) + ".");
        }
        return found;
    }

    private static String normalize(final String value) {
        return value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
    }

    private static boolean isBlank(final String value) {
        return value == null || value.isBlank();
    }

    private static String nullToEmpty(final String value) {
        return value == null ? "" : value;
    }
}
