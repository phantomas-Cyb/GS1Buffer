import com.android.build.api.artifact.SingleArtifact
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import javax.xml.parsers.DocumentBuilderFactory

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    id("com.google.devtools.ksp")
    alias(libs.plugins.androidx.room)
}

android {
    namespace = "com.example.parsley"
    compileSdk = 36

    defaultConfig {
        // Own id since Phase 5 (owner decision, PLAN.md §11.1): Parsley installs next to the
        // old GS1 Buffer app (com.example.gs1buffer) instead of replacing it. The two apps do
        // not share data; the old app keeps its scans until it is uninstalled.
        applicationId = "dev.phantomas.parsley"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
}

room {
    // Exported schemas are committed so every future version can ship a real migration + test.
    schemaDirectory("$projectDir/schemas")
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // Barcode parsing (pure Kotlin/JVM module)
    implementation(project(":parser"))

    // Core + Compose
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)

    // ViewModel (Compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    // Room
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    // lifecycle 2.10 pulls kotlinx-serialization 1.7.3, but room-testing 2.8.4 (schema reader) is
    // built against 1.8.1 and the test APK must use the app's versions -> AbstractMethodError in
    // MigrationTest. Drop this once a dependency update brings >= 1.8.1 on its own.
    implementation(platform(libs.kotlinx.serialization.bom))

    // Tests
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    // DataStore (preferences)
    implementation(libs.androidx.datastore.preferences)

    // Navigation
    implementation(libs.androidx.navigation.compose)

    // Icons
    implementation(libs.androidx.compose.material.icons.extended)

    // lang
    implementation(libs.androidx.appcompat)
}

// ---------------------------------------------------------------------------------------------
// Offline guarantee (PLAN §7.1): fail the build if a merged manifest (ours + every library's)
// requests network access. Registered for every variant and wired into `check`.
// ---------------------------------------------------------------------------------------------

abstract class VerifyNoNetworkPermissionsTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mergedManifest: RegularFileProperty

    @get:Input
    abstract val forbiddenPermissions: ListProperty<String>

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun verify() {
        val androidNs = "http://schemas.android.com/apk/res/android"
        val doc = DocumentBuilderFactory.newInstance()
            .apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(mergedManifest.get().asFile)

        val requested = listOf("uses-permission", "uses-permission-sdk-23").flatMap { tag ->
            val nodes = doc.getElementsByTagName(tag)
            (0 until nodes.length).map { i ->
                (nodes.item(i) as org.w3c.dom.Element).getAttributeNS(androidNs, "name")
            }
        }
        val found = requested.filter { it in forbiddenPermissions.get() }.distinct()

        if (found.isNotEmpty()) {
            throw GradleException(
                "Parsley must stay offline, but the merged manifest " +
                    "${mergedManifest.get().asFile} requests: ${found.joinToString()}. " +
                    "Find the dependency that adds it (see the manifest merger report) and remove it."
            )
        }
        report.get().asFile.writeText("OK: none of ${forbiddenPermissions.get()} requested.\n")
    }
}

androidComponents {
    onVariants { variant ->
        val name = variant.name.replaceFirstChar { it.uppercase() }
        val verify = tasks.register<VerifyNoNetworkPermissionsTask>("verify${name}NoNetworkPermissions") {
            group = "verification"
            description = "Fails if the merged ${variant.name} manifest requests network permissions."
            mergedManifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
            forbiddenPermissions.set(
                listOf(
                    "android.permission.INTERNET",
                    "android.permission.ACCESS_NETWORK_STATE",
                )
            )
            report.set(layout.buildDirectory.file("reports/no-network/${variant.name}.txt"))
        }
        tasks.named("check") { dependsOn(verify) }
    }
}
