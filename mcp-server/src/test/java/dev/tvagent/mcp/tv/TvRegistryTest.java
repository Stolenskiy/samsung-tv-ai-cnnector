package dev.tvagent.mcp.tv;

import dev.tvagent.mcp.config.LoadedConfig;
import dev.tvagent.mcp.config.TvAgentProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TvRegistryTest {

    private static TvAgentProperties.Tv tv(final String id, final String name, final List<String> rooms,
                                           final boolean isDefault) {
        return new TvAgentProperties.Tv(id, name, rooms, "192.0.2.1", null, null, 8001, 8002, isDefault);
    }

    private static TvRegistry registry(final TvAgentProperties.Tv... tvs) {
        return new TvRegistry(LoadedConfig.of(new TvAgentProperties(List.of(tvs), Duration.ofSeconds(1), null, null)));
    }

    private static final TvAgentProperties.Tv QN85C = tv("qn85c", "Samsung QN85C 65", List.of("bedroom", "Спальня"), true);
    private static final TvAgentProperties.Tv NEO = tv("neo-qled-55", "Samsung 55 Neo QLED", List.of(), false);

    @Test
    @DisplayName("FND-MCP-R5: tv argument resolves by id, name or room alias, ignoring case")
    void resolvesByIdNameOrRoom() {
        final TvRegistry registry = registry(QN85C, NEO);
        for (final String argument : List.of("QN85C", "samsung qn85c 65", "спальня", "Bedroom", "  bedroom ")) {
            assertThat(registry.selectOne(argument)).as(argument)
                    .isEqualTo(new TvRegistry.Selection.Selected(List.of(QN85C)));
        }
    }

    @Test
    @DisplayName("FND-MCP-R5: an unknown tv argument fails with the list of configured TVs")
    void unknownTvListsConfiguredTvs() {
        final TvRegistry.Selection selection = registry(QN85C, NEO).selectOne("kitchen");
        assertThat(selection).isInstanceOfSatisfying(TvRegistry.Selection.Failed.class, failed ->
                assertThat(failed.message()).contains("kitchen", "qn85c", "neo-qled-55", "bedroom"));
    }

    @Test
    @DisplayName("FND-MCP-R5: a room shared by two TVs is ambiguous and asks for the id")
    void ambiguousRoom() {
        final TvRegistry registry = registry(tv("a", "A", List.of("kids"), true), tv("b", "B", List.of("kids"), false));
        assertThat(registry.selectOne("kids")).isInstanceOfSatisfying(TvRegistry.Selection.Failed.class,
                failed -> assertThat(failed.message()).contains("several TVs", "a, b"));
    }

    @Test
    @DisplayName("FND-MCP-R6: without tv argument the default TV, or the only TV, is used")
    void defaultRule() {
        assertThat(registry(NEO, QN85C).selectOne(null)).isEqualTo(new TvRegistry.Selection.Selected(List.of(QN85C)));
        assertThat(registry(NEO).selectOne(" ")).isEqualTo(new TvRegistry.Selection.Selected(List.of(NEO)));
        assertThat(registry(NEO, tv("c", "C", List.of(), false)).selectOne(null))
                .isInstanceOf(TvRegistry.Selection.Failed.class);
        assertThat(registry().selectOne(null)).isInstanceOf(TvRegistry.Selection.Failed.class);
    }

    @Test
    @DisplayName("TV-STATUS-R1: status without tv argument selects every TV")
    void statusSelectsAll() {
        assertThat(registry(QN85C, NEO).selectForStatus(null))
                .isEqualTo(new TvRegistry.Selection.Selected(List.of(QN85C, NEO)));
    }

    @Test
    @DisplayName("FND-MCP-R4: duplicate ids, missing id or host and two defaults are reported, not thrown")
    void reportsProblems() {
        final TvRegistry registry = registry(
                tv("qn85c", "A", List.of(), true),
                tv("QN85C", "B", List.of(), true),
                new TvAgentProperties.Tv(null, "C", List.of(), null, null, null, 8001, 8002, false));
        assertThat(registry.problems()).containsExactlyInAnyOrder(
                "Duplicate TV id 'QN85C'.",
                "TV #3 has no id.",
                "TV #3 has no host.",
                "More than one TV is marked default: qn85c, QN85C.");
        assertThat(registry(QN85C, NEO).problems()).isEmpty();
    }

    @Test
    @DisplayName("TV-TOKEN-R3: an id that cannot be a token file name is a configuration problem; ws-port is checked")
    void reportsUnsafeIdAndWsPort() {
        final TvRegistry registry = registry(
                tv("../bedroom", "A", List.of(), true),
                tv("living room", "B", List.of(), false),
                new TvAgentProperties.Tv("kids-tv_2", "C", List.of(), "192.0.2.3", null, null, 8001, 0, false));
        assertThat(registry.problems()).containsExactlyInAnyOrder(
                "TV '../bedroom': the id may contain only letters, digits, '-' and '_' (it names the token file).",
                "TV 'living room': the id may contain only letters, digits, '-' and '_' (it names the token file).",
                "TV 'kids-tv_2' has an invalid ws-port 0.");
    }

    @Test
    @DisplayName("AC1 TV-WOL-R6, AC5 TV-WOL-R2: a malformed mac or wol-broadcast is a configuration problem; "
            + "both MAC forms and a blank broadcast are fine")
    void reportsMalformedMacAndBroadcast() {
        final TvRegistry registry = registry(
                new TvAgentProperties.Tv("a", "A", List.of(), "192.0.2.1", "00:00:5E:00:53:01", null, 8001, 8002, true),
                new TvAgentProperties.Tv("b", "B", List.of(), "192.0.2.2", "00-00-5e-00-53-02", " ", 8001, 8002, false),
                new TvAgentProperties.Tv("c", "C", List.of(), "192.0.2.3", "00005E005303", "192.0.2.255", 8001, 8002, false),
                new TvAgentProperties.Tv("d", "D", List.of(), "192.0.2.4", null, "192.0.2", 8001, 8002, false));
        assertThat(registry.problems()).containsExactlyInAnyOrder(
                "TV 'c' has an invalid mac: write it as AA:BB:CC:DD:EE:FF or AA-BB-CC-DD-EE-FF.",
                "TV 'd' has an invalid wol-broadcast '192.0.2': use an IPv4 address such as 255.255.255.255 or the "
                        + "broadcast address of the TV's subnet.");
        assertThat(registry.all().get(1).wolBroadcast()).isEqualTo("255.255.255.255");
    }
}
