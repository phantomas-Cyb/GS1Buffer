import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Pure Kotlin/JVM library: barcode parsing only. Must not depend on Android (PLAN §0.4, §2)
// so it stays fast to test and can become a KMP module later.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation(libs.junit)
}
