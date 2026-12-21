// The sync contract: JSON DTOs shared by the Android app and the Ktor server, so the two
// can never drift apart. Pure Kotlin/JVM, no Android or Ktor dependencies.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    api(libs.kotlinx.serialization.core)
}
