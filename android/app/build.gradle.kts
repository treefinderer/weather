plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The expected values shared with the website's tests (spec 0013).
val parityFixture = rootDir.resolve("../tests/fixtures/android-parity.json")
val websiteConfig = rootDir.resolve("../config.js")

android {
    namespace = "io.github.treefinderer.weather"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.treefinderer.weather"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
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
        test.inputs.files(parityFixture, websiteConfig)
        test.systemProperty("parityFixture", parityFixture.path)
        test.systemProperty("websiteConfig", websiteConfig.path)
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
    implementation(libs.ktor.client.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    // Compose brings an older Espresso, which doesn't run on Android 16 and later.
    androidTestImplementation(libs.androidx.test.espresso)
}
