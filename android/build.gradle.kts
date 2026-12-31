// AGP 9 compiles Kotlin itself; the classpath entry only raises it to the version supabase-kt is built with.
buildscript {
    dependencies {
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
