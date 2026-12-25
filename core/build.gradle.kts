import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

kotlin {
    compilerOptions { jvmTarget = JvmTarget.JVM_21 }
}

dependencies {
    api(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}

tasks.test {
    // Thousands of whole games are played by the tests.
    // Each test class gets a process of its own, two at a time.
    maxParallelForks = 2
    setForkEvery(1)
    maxHeapSize = "512m"
    testLogging { events("failed"); showStandardStreams = true }
}
