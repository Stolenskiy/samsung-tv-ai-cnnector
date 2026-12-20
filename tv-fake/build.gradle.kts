// In-process fake Samsung TV for tests (ADR-0008).
// Implements: FND-FAKE-R6 (main code uses the JDK only; other modules use it as a test dependency).
dependencies {
    testImplementation(libs.jackson.databind)
}
