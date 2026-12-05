import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    kotlin("android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.nitrean.stitchyaid"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.nitrean.stitchyaid"
        minSdk = 26
        targetSdk = 35
        // CI passes a growing build number so each release counts as an update.
        versionCode = System.getenv("STITCHY_VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = System.getenv("STITCHY_VERSION_NAME") ?: "1.1"
    }

    // One shared key, kept in the repo, so every build (local or CI) is signed the
    // same way and a new APK installs over the old one. Changing the key would
    // stop updates installing over the app already on people's tablets.
    signingConfigs {
        getByName("debug") {
            storeFile = file("stitchy-debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        // The published app is a release build: not debuggable (Play Protect treats
        // debuggable sideloaded apps with extra suspicion), signed with the same key.
        release {
            isMinifyEnabled = false
            isDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }

    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":core"))

    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    // Reads the text of PDF patterns, to find their colour key (Apache 2.0).
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
