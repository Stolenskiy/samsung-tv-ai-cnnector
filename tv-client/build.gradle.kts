// Samsung local API client. Plain Java: no Spring (ADR-0002).
dependencies {
    implementation(libs.jackson.databind)
    testImplementation(project(":tv-fake"))
}
