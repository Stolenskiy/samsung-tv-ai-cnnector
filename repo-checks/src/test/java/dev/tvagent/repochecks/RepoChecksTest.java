package dev.tvagent.repochecks;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** F-FND-003 AC1: every check passes on the repository as it is. */
class RepoChecksTest {

    private static RepoChecks checks;

    @BeforeAll
    static void loadRepository() {
        final String root = System.getProperty("repo.root");
        assertThat(root).as("system property repo.root (set by Gradle)").isNotBlank();
        checks = new RepoChecks(Path.of(root));
    }

    private static void assertNone(final List<RepoChecks.Violation> violations) {
        assertThat(violations).as("violations").isEmpty();
    }

    @Test
    @DisplayName("FND-REPO-R1: features.json matches features.schema.json")
    void schema() {
        assertNone(checks.schema());
    }

    @Test
    @DisplayName("FND-REPO-R2: feature ids are unique and depends_on names existing features")
    void idsAndDependencies() {
        assertNone(checks.uniqueIdsAndDependencies());
    }

    @Test
    @DisplayName("FND-REPO-R3: features past planned have a spec, and spec paths exist")
    void specPresence() {
        assertNone(checks.specPresence());
    }

    @Test
    @DisplayName("FND-REPO-R4: approved and later features point to approved specs")
    void specApproval() {
        assertNone(checks.specApproval());
    }

    @Test
    @DisplayName("FND-REPO-R5: passes is true exactly when status is done")
    void passesMatchesDone() {
        assertNone(checks.passesMatchesDone());
    }

    @Test
    @DisplayName("FND-REPO-R6: requirement IDs in test sources are defined in specs")
    void testIdsDefined() {
        assertNone(checks.testIdsDefined());
    }

    @Test
    @DisplayName("FND-REPO-R7: requirement IDs in Implements comments are defined in specs")
    void implementsIdsDefined() {
        assertNone(checks.implementsIdsDefined());
    }

    @Test
    @DisplayName("FND-REPO-R8: each requirement ID is defined in only one spec")
    void uniqueDefinitions() {
        assertNone(checks.uniqueDefinitions());
    }
}
