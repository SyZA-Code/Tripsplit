// Pure Kotlin/JVM module: no Android dependencies allowed here.
// Holds the domain models and the money/split/settlement math so it can be
// unit-tested on the plain JVM in milliseconds.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.truth)
}
