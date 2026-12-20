// Shared conventions for all modules (ADR-0001): Java 25 toolchain, JUnit 5 platform,
// versions aligned through the Spring Boot BOM (a version platform only; libraries stay free
// of Spring at runtime).
plugins {
    alias(libs.plugins.spring.boot) apply false
}

val bootBom = libs.spring.boot.bom
val junitJupiter = libs.junit.jupiter
val junitLauncher = libs.junit.platform.launcher
val assertj = libs.assertj.core

subprojects {
    group = "dev.tvagent"
    version = "0.1.0"

    apply(plugin = "java")

    extensions.configure<JavaPluginExtension> {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(25))
        }
    }

    dependencies {
        "implementation"(platform(bootBom))
        "testImplementation"(junitJupiter)
        "testImplementation"(assertj)
        "testRuntimeOnly"(junitLauncher)
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.compilerArgs.addAll(listOf("-Xlint:all,-serial,-processing", "-parameters"))
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        testLogging {
            events("failed")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }
}
