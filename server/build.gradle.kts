// Ktor backend. Run locally with:  ./gradlew :server:run
// Env vars: PORT (default 8080), DATABASE_URL (default: H2 file in server/data/).
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
}

kotlin {
    jvmToolchain(17)
}

application {
    mainClass.set("com.example.tripsplit.server.ApplicationKt")
}

dependencies {
    implementation(project(":sync-api"))

    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.server.status.pages)
    implementation(libs.ktor.server.call.logging)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.h2)
    implementation(libs.logback.classic)

    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.ktor.client.content.negotiation)
    testImplementation(libs.junit)
    testImplementation(libs.truth)
}

tasks.named<JavaExec>("run") {
    // Keep the dev database next to the server module, not wherever Gradle was invoked from.
    workingDir = projectDir
}
