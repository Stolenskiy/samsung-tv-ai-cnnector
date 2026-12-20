package dev.tvagent.repochecks;

import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Checks of the repository itself (F-FND-003). Each method returns every violation it finds
 * (FND-REPO-R9), so one run shows the whole list. Works on any directory laid out like the
 * repository, which lets the tests run it on fixture repositories too.
 */
// Implements: FND-REPO-R9 (every method collects all violations)
final class RepoChecks {

    /** Requirement ID, for example {@code TV-STATUS-R3}. */
    static final Pattern REQUIREMENT_ID = Pattern.compile("\\b[A-Z]{2,6}-[A-Z0-9]{2,12}-R[0-9]+\\b");
    private static final Pattern DEFINITION = Pattern.compile("\\*\\*(" + REQUIREMENT_ID.pattern() + ")\\*\\*");
    private static final Pattern APPROVAL = Pattern.compile("^\\s*(?:-\\s*)?Approval:\\s*(.*)$", Pattern.MULTILINE);
    private static final Set<String> SPEC_OPTIONAL = Set.of("planned", "blocked");
    private static final Set<String> NEEDS_APPROVAL = Set.of("spec-approved", "in-progress", "awaiting-device-check",
            "done");
    private static final String FEATURES = "features.json";
    private static final String SCHEMA = "features.schema.json";

    /** One problem: the file it is in and what is wrong, naming the offending value. */
    record Violation(String file, String message) {
        @Override
        public String toString() {
            return file + ": " + message;
        }
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Path root;
    private final JsonNode features;

    RepoChecks(final Path root) {
        this.root = root.toAbsolutePath().normalize();
        this.features = JSON.readTree(read(this.root.resolve(FEATURES)));
    }

    // Implements: FND-REPO-R1
    List<Violation> schema() {
        // The file's location is passed so the schema's relative $id resolves; nothing is fetched.
        final Path schemaFile = root.resolve(SCHEMA);
        final Schema schema = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                .getSchema(SchemaLocation.of(schemaFile.toUri().toString()), JSON.readTree(read(schemaFile)));
        final List<Violation> found = new ArrayList<>();
        for (final Error error : schema.validate(features)) {
            found.add(new Violation(FEATURES, error.getInstanceLocation() + ": " + error.getMessage()));
        }
        return found;
    }

    // Implements: FND-REPO-R2
    List<Violation> uniqueIdsAndDependencies() {
        final List<Violation> found = new ArrayList<>();
        final Set<String> ids = new HashSet<>();
        for (final JsonNode feature : featureList()) {
            final String id = feature.path("id").asString();
            if (!ids.add(id)) {
                found.add(new Violation(FEATURES, "duplicate feature id " + id));
            }
        }
        for (final JsonNode feature : featureList()) {
            final String id = feature.path("id").asString();
            for (final JsonNode dependency : feature.path("depends_on")) {
                final String target = dependency.asString();
                if (target.equals(id)) {
                    found.add(new Violation(FEATURES, id + " depends on itself"));
                } else if (!ids.contains(target)) {
                    found.add(new Violation(FEATURES, id + " depends on unknown feature " + target));
                }
            }
        }
        return found;
    }

    // Implements: FND-REPO-R3
    List<Violation> specPresence() {
        final List<Violation> found = new ArrayList<>();
        for (final JsonNode feature : featureList()) {
            final String id = feature.path("id").asString();
            final String status = feature.path("status").asString();
            final String spec = specOf(feature);
            if (spec == null) {
                if (!SPEC_OPTIONAL.contains(status)) {
                    found.add(new Violation(FEATURES, id + " has status " + status + " but no spec"));
                }
            } else if (!Files.isRegularFile(root.resolve(spec))) {
                found.add(new Violation(FEATURES, id + " points to missing spec " + spec));
            }
        }
        return found;
    }

    // Implements: FND-REPO-R4
    List<Violation> specApproval() {
        final List<Violation> found = new ArrayList<>();
        for (final JsonNode feature : featureList()) {
            final String id = feature.path("id").asString();
            final String status = feature.path("status").asString();
            final String spec = specOf(feature);
            if (!NEEDS_APPROVAL.contains(status) || spec == null || !Files.isRegularFile(root.resolve(spec))) {
                continue;
            }
            final Matcher approval = APPROVAL.matcher(read(root.resolve(spec)));
            if (!approval.find() || !approval.group(1).startsWith("approved-by:")) {
                found.add(new Violation(spec, id + " has status " + status
                        + " but the spec's Approval line does not start with approved-by:"));
            }
        }
        return found;
    }

    // Implements: FND-REPO-R5
    List<Violation> passesMatchesDone() {
        final List<Violation> found = new ArrayList<>();
        for (final JsonNode feature : featureList()) {
            final boolean done = "done".equals(feature.path("status").asString());
            final boolean passes = feature.path("passes").asBoolean(false);
            if (done != passes) {
                found.add(new Violation(FEATURES, feature.path("id").asString() + " has passes=" + passes
                        + " with status " + feature.path("status").asString()));
            }
        }
        return found;
    }

    // Implements: FND-REPO-R6
    List<Violation> testIdsDefined() {
        return undefinedIds("test", false);
    }

    // Implements: FND-REPO-R7
    List<Violation> implementsIdsDefined() {
        return undefinedIds("main", true);
    }

    // Implements: FND-REPO-R8
    List<Violation> uniqueDefinitions() {
        final List<Violation> found = new ArrayList<>();
        for (final Map.Entry<String, Set<String>> entry : definitions().entrySet()) {
            if (entry.getValue().size() > 1) {
                found.add(new Violation(String.join(", ", entry.getValue()),
                        entry.getKey() + " is defined in more than one spec"));
            }
        }
        return found;
    }

    private List<Violation> undefinedIds(final String sourceSet, final boolean implementsOnly) {
        final Set<String> defined = definitions().keySet();
        final List<Violation> found = new ArrayList<>();
        for (final Path file : sourceFiles(sourceSet)) {
            final Set<String> undefined = new LinkedHashSet<>();
            for (final String line : read(file).split("\n", -1)) {
                if (implementsOnly && !line.contains("Implements:")) {
                    continue;
                }
                final Matcher matcher = REQUIREMENT_ID.matcher(line);
                while (matcher.find()) {
                    if (!defined.contains(matcher.group())) {
                        undefined.add(matcher.group());
                    }
                }
            }
            for (final String id : undefined) {
                found.add(new Violation(relative(file), id + " is not defined in any spec under docs/specs"));
            }
        }
        return found;
    }

    /** Requirement ID to the specs (relative paths) that define it in bold. */
    private Map<String, Set<String>> definitions() {
        final Map<String, Set<String>> result = new TreeMap<>();
        final Path specs = root.resolve("docs/specs");
        final Path templates = specs.resolve("_templates");
        for (final Path spec : walk(specs)) {
            if (spec.startsWith(templates) || !spec.toString().endsWith(".md")) {
                continue;
            }
            final Matcher matcher = DEFINITION.matcher(read(spec));
            while (matcher.find()) {
                result.computeIfAbsent(matcher.group(1), key -> new TreeSet<>()).add(relative(spec));
            }
        }
        return result;
    }

    /** Files under {@code <module>/src/<sourceSet>/} for every top-level directory of the root. */
    private List<Path> sourceFiles(final String sourceSet) {
        final List<Path> files = new ArrayList<>();
        try (Stream<Path> modules = Files.list(root)) {
            for (final Path module : modules.filter(Files::isDirectory).sorted().toList()) {
                files.addAll(walk(module.resolve("src").resolve(sourceSet)));
            }
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
        return files;
    }

    private List<JsonNode> featureList() {
        final List<JsonNode> list = new ArrayList<>();
        features.path("features").forEach(list::add);
        return list;
    }

    private static String specOf(final JsonNode feature) {
        final JsonNode spec = feature.path("spec");
        return spec.isString() ? spec.asString() : null;
    }

    private static List<Path> walk(final Path dir) {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> paths = Files.walk(dir)) {
            return paths.filter(Files::isRegularFile).sorted().toList();
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String relative(final Path file) {
        return root.relativize(file).toString().replace('\\', '/');
    }

    private static String read(final Path file) {
        try {
            return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        } catch (final IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
    }
}
