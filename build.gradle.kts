// Settings shared by every part of the project.
buildscript {
    dependencies {
        // Keeps Android's built-in Kotlin on the same version as the Compose plugin.
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
