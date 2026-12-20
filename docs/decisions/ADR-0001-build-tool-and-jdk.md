# ADR-0001: Gradle (Kotlin DSL) with wrapper, JDK 25, thin OS scripts

- Status: accepted (user reviewed the architecture, 2026-12-20)
- Date: 2026-12-20
- Deciders: agent, from the kickoff interview ("do as you recommend"; "choose the JDK yourself")

## Context

Multi-module Java project, built on Windows, macOS and Linux (C7). The Stop hook runs verify at
the end of every agent turn, so verify must be fast and must skip work when nothing changed.
Spring Boot 4.2 supports Java 17–27 (system requirements page, checked 2026-12-20); the newest LTS
is Java 25. No build tool is installed globally on the owner's Mac.

## Decision

- Gradle 9.9.4 through the committed wrapper (`gradlew`, `gradlew.bat`), Kotlin DSL, one version
  catalog at `gradle/libs.versions.toml`.
- Java toolchain 25 for all modules. Gradle finds an installed JDK 25; it does not auto-download
  one (no toolchain resolver plugin), because the same JDK must also run the jar for Claude Desktop.
- Gradle build cache and configuration cache on, so an unchanged tree verifies in seconds.
- `scripts/*.sh` and `scripts/*.ps1` are thin wrappers around Gradle tasks; logic that must run on
  every OS lives in Gradle or Java, never only in a shell script.
- Spring Boot 4.2.1 and Spring AI 2.1.1 (built against Boot 4.2.1) as starting versions.

## Alternatives

- Maven: equally familiar, but slower incremental builds and no configuration cache; the fast
  Stop-hook loop matters more here.
- Java 21: installed already, but not the newest LTS; 25 was installed per user instruction.
- Shell-only repo checks (bash + jq): would not run on Windows without extra tools.

## Consequences

- Contributors need JDK 25 installed (README explains per OS); Docker images (stage 3) use a JDK 25
  base image.
- Revisit the versions when a new Spring Boot or Spring AI minor ships; pin exact versions in the
  catalog, never ranges.
