import java.io.File

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

// Signed with the same keystore as the main Free Grind Retro app, so the service
// can trust the app by "same signer" without hard-coding a certificate. Falls back
// to the debug key for test builds (then both are debug-signed, still same signer).
val fgKeystore: String? = System.getenv("FG_KEYSTORE")?.takeIf { it.isNotBlank() && File(it).exists() }

android {
    namespace = "org.opengrind.fcm"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.freegrindretro.fcm"
        minSdk = 28
        targetSdk = 36
        versionCode = 15
        versionName = "1.3.7"
    }

    signingConfigs {
        fgKeystore?.let {
            create("release") {
                storeFile = File(it)
                storePassword = System.getenv("FG_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("FG_KEY_ALIAS")
                keyPassword = System.getenv("FG_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = if (fgKeystore != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.firebase.messaging)
}
