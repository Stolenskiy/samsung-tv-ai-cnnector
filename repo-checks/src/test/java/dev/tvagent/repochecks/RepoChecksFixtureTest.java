package dev.tvagent.repochecks;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * F-FND-003 AC2: each check fails on a fixture repository with deliberate violations and names
 * them. The fixture is built here rather than kept under src/test/resources, because the ID scan
 * (FND-REPO-R6) reads all of src/test and would report the fixture's undefined IDs. For the same
 * reason the fake IDs are assembled from parts and never appear whole in this file.
 */
class RepoChecksFixtureTest {

    private static final String AREA = "ZZ";
    private static final String DEFINED = AREA + "-FIX-R1";
    private static final String DEFINED_TWICE = AREA + "-FIX-R2";
    private static final String UNDEFINED_IN_TEST = AREA + "-MISSING-R1";
    private static final String UNDEFINED_IN_TEST_2 = AREA + "-MISSING-R2";
    private static final String UNDEFINED_IN_MAIN = AREA + "-MISSING-R3";
    private static final String MENTIONED_IN_MAIN = AREA + "-MISSING-R4";

    @TempDir
    static Path root;

    private static RepoChecks checks;

    @BeforeAll
    static void buildFixture() throws IOException {
        Files.copy(Path.of(System.getProperty("repo.root"), "features.schema.json"),
                root.resolve("features.schema.json"));
        write("features.json", """
                {
                  "features": [
                    %s,
                    %s,
                    %s,
                    %s,
                    %s,
                    %s
                  ]
                }
                """.formatted(
                feature("F-FIX-001", "spec-approved", "\"docs/specs/fix/F-FIX-001-draft.md\"", "[]", false),
                feature("F-FIX-002", "spec-draft", "null", "[\"F-FIX-404\", \"F-FIX-002\"]", false),
                feature("F-FIX-003", "spec-draft", "\"docs/specs/fix/F-FIX-003-missing.md\"", "[]", true),
                feature("F-FIX-001", "done", "\"docs/specs/fix/F-FIX-001-draft.md\"", "[]", false),
                feature("F-FIX-005", "planned", "null", "[]", false).replace("\"notes\": \"\"", "\"notes\": 7"),
                feature("F-FIX-006", "spec-approved", "\"docs/specs/fix/F-FIX-006-ok.md\"", "[\"F-FIX-001\"]", false)));
        write("docs/specs/fix/F-FIX-001-draft.md", """
                # F-FIX-001
                - Status: draft
                - Approval: pending
                - **%s** The fixture shall be defined.
                - **%s** Defined here and in another spec.
                """.formatted(DEFINED, DEFINED_TWICE));
        write("docs/specs/fix/F-FIX-006-ok.md", """
                # F-FIX-006
                - Approval: approved-by: fixture, 2026-12-20
                - **%s** Defined a second time.
                """.formatted(DEFINED_TWICE));
        write("docs/specs/_templates/feature-spec.md", "- **" + UNDEFINED_IN_MAIN + "** templates do not count\n");
        write("mod/src/test/java/FixtureTest.java", """
                @DisplayName("%s and %s and %s")
                class FixtureTest {}
                // %s again
                """.formatted(DEFINED, UNDEFINED_IN_TEST, UNDEFINED_IN_TEST_2, UNDEFINED_IN_TEST));
        write("mod/src/main/java/Fixture.java", """
                // Implements: %s, %s
                // %s is mentioned but not implemented here
                class Fixture {}
                """.formatted(DEFINED, UNDEFINED_IN_MAIN, MENTIONED_IN_MAIN));
        checks = new RepoChecks(root);
    }

    private static String feature(final String id, final String status, final String spec, final String dependsOn,
                                  final boolean passes) {
        return """
                {"id": "%s", "title": "Fixture feature", "epic": "E0-fixture", "spec": %s, "status": "%s",
                 "depends_on": %s, "verification": {"automated": null, "on_device": null}, "passes": %s, "notes": ""}"""
                .formatted(id, spec, status, dependsOn, passes);
    }

    private static void write(final String path, final String content) throws IOException {
        final Path file = root.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    @Test
    @DisplayName("FND-REPO-R1: a schema violation is reported with its location")
    void schema() {
        final List<RepoChecks.Violation> violations = checks.schema();
        assertThat(violations).isNotEmpty().allSatisfy(v -> assertThat(v.file()).isEqualTo("features.json"));
        assertThat(violations).extracting(RepoChecks.Violation::message).anyMatch(m -> m.contains("/features/4/notes"));
    }

    @Test
    @DisplayName("FND-REPO-R2, FND-REPO-R9: duplicate ids, unknown and self dependencies are all reported")
    void idsAndDependencies() {
        assertThat(checks.uniqueIdsAndDependencies()).extracting(RepoChecks.Violation::toString).containsExactly(
                "features.json: duplicate feature id F-FIX-001",
                "features.json: F-FIX-002 depends on unknown feature F-FIX-404",
                "features.json: F-FIX-002 depends on itself");
    }

    @Test
    @DisplayName("FND-REPO-R3: a missing spec and a spec path that does not exist are reported")
    void specPresence() {
        assertThat(checks.specPresence()).extracting(RepoChecks.Violation::message).containsExactly(
                "F-FIX-002 has status spec-draft but no spec",
                "F-FIX-003 points to missing spec docs/specs/fix/F-FIX-003-missing.md");
    }

    @Test
    @DisplayName("FND-REPO-R4: an approved feature whose spec is not approved is reported")
    void specApproval() {
        assertThat(checks.specApproval()).extracting(RepoChecks.Violation::toString).containsExactly(
                "docs/specs/fix/F-FIX-001-draft.md: F-FIX-001 has status spec-approved but the spec's Approval line "
                        + "does not start with approved-by:",
                "docs/specs/fix/F-FIX-001-draft.md: F-FIX-001 has status done but the spec's Approval line "
                        + "does not start with approved-by:");
    }

    @Test
    @DisplayName("FND-REPO-R5: passes without done and done without passes are both reported")
    void passesMatchesDone() {
        assertThat(checks.passesMatchesDone()).extracting(RepoChecks.Violation::message).containsExactly(
                "F-FIX-003 has passes=true with status spec-draft",
                "F-FIX-001 has passes=false with status done");
    }

    @Test
    @DisplayName("FND-REPO-R6, FND-REPO-R9: every undefined ID in test sources is reported once per file")
    void testIdsDefined() {
        assertThat(checks.testIdsDefined()).extracting(RepoChecks.Violation::toString).containsExactly(
                "mod/src/test/java/FixtureTest.java: " + UNDEFINED_IN_TEST + " is not defined in any spec under docs/specs",
                "mod/src/test/java/FixtureTest.java: " + UNDEFINED_IN_TEST_2 + " is not defined in any spec under docs/specs");
    }

    @Test
    @DisplayName("FND-REPO-R7: only IDs in Implements comments of main sources must be defined; templates do not count")
    void implementsIdsDefined() {
        assertThat(checks.implementsIdsDefined()).extracting(RepoChecks.Violation::toString).containsExactly(
                "mod/src/main/java/Fixture.java: " + UNDEFINED_IN_MAIN + " is not defined in any spec under docs/specs");
    }

    @Test
    @DisplayName("FND-REPO-R8: an ID defined in two specs is reported with both files")
    void uniqueDefinitions() {
        assertThat(checks.uniqueDefinitions()).extracting(RepoChecks.Violation::toString).containsExactly(
                "docs/specs/fix/F-FIX-001-draft.md, docs/specs/fix/F-FIX-006-ok.md: " + DEFINED_TWICE
                        + " is defined in more than one spec");
    }
}
