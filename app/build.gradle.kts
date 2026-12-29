import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The signing key proves that updates come from you. It is kept outside the project, so it can
// never be uploaded. scripts/create-signing-key.sh makes it.
val keyFolder = File(
    providers.gradleProperty("radKeyFolder").orNull
        ?: "${System.getProperty("user.home")}/.rad-music-player"
)
val keyDetails = Properties().apply {
    val file = File(keyFolder, "keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

android {
    namespace = "com.radmusicplayer"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.radmusicplayer"
        minSdk = 34 // Android 14
        targetSdk = 37
        versionCode = 15
        versionName = "0.7.5"
    }

    val ownKey = if (keyDetails.isEmpty) null else signingConfigs.create("own") {
        storeFile = File(keyFolder, "release.jks")
        storePassword = keyDetails.getProperty("password")
        keyAlias = "rad"
        keyPassword = keyDetails.getProperty("password")
    }

    buildTypes {
        // The everyday version: smaller, faster, and closed to debugging tools.
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = ownKey
        }
        // The version for testing. With the same key, either one can replace the other on the
        // phone without losing playlists or settings.
        debug {
            if (ownKey != null) signingConfig = ownKey
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    testImplementation(libs.junit)
}
