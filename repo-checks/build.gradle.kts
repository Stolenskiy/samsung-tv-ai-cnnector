// Checks of the repository itself (F-FND-003, F-FND-001 Stop hook). Tests only.
dependencies {
    testImplementation(libs.jackson.databind)
    testImplementation(libs.json.schema.validator)
}

tasks.test {
    // Local copy: lambdas must not capture the script object (configuration cache).
    val repoRoot = rootDir
    inputs.files(
        fileTree(repoRoot) {
            include("features.json", "features.schema.json", "docs/specs/**", "*/src/**", "scripts/**")
            exclude("**/build/**")
        }
    ).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("repositoryFiles")
    jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-Drepo.root=" + repoRoot.absolutePath) })
}
