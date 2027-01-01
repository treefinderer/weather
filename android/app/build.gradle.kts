plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The expected values shared with the website's tests (spec 0013).
val parityFixture = rootDir.resolve("../tests/fixtures/android-parity.json")
val websiteConfig = rootDir.resolve("../config.js")
val websitePage = rootDir.resolve("../index.html")
val websiteStyle = rootDir.resolve("../style.css")
val websiteWebcam = rootDir.resolve("../assets/feature-webcam.svg")

/** Packs the website's Welcome pictures, so the repo has them once. */
abstract class CopyShots : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val shots: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val assets: DirectoryProperty

    @get:Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun copy() {
        files.sync {
            from(shots) { into("shots") }
            into(assets)
        }
    }
}

val copyShots = tasks.register<CopyShots>("copyShots") {
    shots.from(rootDir.resolve("../assets/shots/hero-1920.jpg"), fileTree(rootDir.resolve("../assets/shots")) { include("feature-*-1280.jpg") })
}

androidComponents {
    onVariants { it.sources.assets?.addGeneratedSourceDirectory(copyShots, CopyShots::assets) }
}

android {
    namespace = "io.github.treefinderer.weather"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.treefinderer.weather"
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "0.2.0"
        testInstrumentationRunner = "io.github.treefinderer.weather.FakeBackendRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // The fake backend serves both the unit tests and the UI tests.
    sourceSets {
        listOf("test", "androidTest").forEach { getByName(it).kotlin.directories.add("src/sharedTest/kotlin") }
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }

    testOptions.unitTests.all { test ->
        test.inputs.files(parityFixture, websiteConfig, websitePage, websiteStyle, websiteWebcam)
        test.systemProperty("parityFixture", parityFixture.path)
        test.systemProperty("websiteConfig", websiteConfig.path)
        test.systemProperty("websitePage", websitePage.path)
        test.systemProperty("websiteStyle", websiteStyle.path)
        test.systemProperty("websiteWebcam", websiteWebcam.path)
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.navigation.compose)
    implementation(libs.supabase.auth)
    implementation(libs.supabase.postgrest)
    implementation(libs.supabase.storage)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.ktor)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.ktor.client.mock)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    // Compose brings an older Espresso, which doesn't run on Android 16 and later.
    androidTestImplementation(libs.androidx.test.espresso)
}
