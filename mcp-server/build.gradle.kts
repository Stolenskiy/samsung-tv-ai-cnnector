import org.apache.tools.ant.filters.ReplaceTokens

// Spring Boot MCP server (ADR-0003). Built as mcp-server/build/libs/tv-agent.jar.
plugins {
    alias(libs.plugins.spring.boot)
}

dependencies {
    implementation(platform(libs.spring.ai.bom))
    implementation(project(":tv-client"))
    implementation(libs.spring.ai.starter.mcp.server)
    testImplementation(project(":tv-fake"))
    testImplementation(libs.spring.boot.starter.test)
}

tasks.processResources {
    val serverVersion = project.version.toString()
    inputs.property("serverVersion", serverVersion)
    filesMatching("application.yml") {
        filter<ReplaceTokens>("tokens" to mapOf("serverVersion" to serverVersion))
    }
}

tasks.jar {
    enabled = false
}

val bootJarFile = tasks.bootJar.flatMap { it.archiveFile }
tasks.bootJar {
    archiveFileName.set("tv-agent.jar")
}

tasks.test {
    // stdio integration tests start the real jar (F-FND-004 AC1).
    dependsOn(tasks.bootJar)
    // Local copies: lambdas must not capture the script object (configuration cache).
    val jarPath = bootJarFile.map { it.asFile.absolutePath }
    inputs.file(bootJarFile).withPropertyName("serverJar").withPathSensitivity(PathSensitivity.NONE)
    jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-Dtvagent.jar=" + jarPath.get()) })
    // Tests never touch the user's real ~/.tv-agent.
    val testHome = layout.buildDirectory.dir("tv-agent-home-test")
    doFirst { environment("TV_AGENT_HOME", testHome.get().asFile.absolutePath) }
}

val java25 = javaToolchains.launcherFor {
    languageVersion.set(JavaLanguageVersion.of(25))
}

// Implements: FND-REG-R2 (F-FND-005). Start the jar over stdio with the user's real config and call tv_status.
tasks.register<JavaExec>("smoke") {
    group = "verification"
    description = "Starts tv-agent.jar over stdio and calls tv_status for the configured TVs (read-only)."
    dependsOn(tasks.bootJar)
    javaLauncher.set(java25)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.tvagent.mcp.smoke.SmokeCheck")
    val javaPath = java25.map { it.executablePath.asFile.absolutePath }
    val jarPath = bootJarFile.map { it.asFile.absolutePath }
    argumentProviders.add(CommandLineArgumentProvider { listOf(javaPath.get(), jarPath.get()) })
    outputs.upToDateWhen { false }
}

// Implements: FND-REG-R1 (F-FND-005). Print the claude_desktop_config.json entry with absolute paths.
tasks.register("claudeDesktopConfig") {
    group = "help"
    description = "Prints the mcpServers entry for Claude Desktop."
    dependsOn(tasks.bootJar)
    val javaPath = java25.map { it.executablePath.asFile.absolutePath }
    val jarPath = bootJarFile.map { it.asFile.absolutePath }
    doLast {
        fun esc(value: String) = value.replace("\\", "\\\\").replace("\"", "\\\"")
        println(
            """
            |{
            |  "mcpServers": {
            |    "tv-agent": {
            |      "command": "${esc(javaPath.get())}",
            |      "args": ["-jar", "${esc(jarPath.get())}"]
            |    }
            |  }
            |}
            """.trimMargin()
        )
    }
}
