rootProject.name = "tv-agent"

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

include("tv-client", "tv-fake", "mcp-server", "repo-checks")
