plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.devonhope.nudgeband"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.devonhope.nudgeband"
        minSdk = 26
        targetSdk = 35
        // Release builds get these from the tag (release.yml); local and CI builds stay 0.1.0.
        versionCode = System.getenv("NUDGEBAND_VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = System.getenv("NUDGEBAND_VERSION_NAME") ?: "0.1.0"
    }

    // Release signing key from the environment (GitHub secrets in release.yml). Never commit a key.
    val keystore = System.getenv("NUDGEBAND_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = keystore
                storePassword = System.getenv("NUDGEBAND_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("NUDGEBAND_KEY_ALIAS")
                keyPassword = System.getenv("NUDGEBAND_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        // Test builds install beside the signed release (own app id and name), so a PR's APK can
        // be tried without uninstalling the release. They don't share its pairing or settings.
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = false
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        abortOnError = true
        warningsAsErrors = false
        // The app talks to the band only; no need to nag about newer library versions in CI.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }
}

dependencies {
    implementation(project(":protocol"))

    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    // Band firmware over Bluetooth (MCUmgr / MCUboot), Nordic's nRF Connect Device Manager, Apache 2.0.
    // 2.5.x is the newest built with Kotlin 2.1 (this app compiles with 2.0.21; 3.x needs 2.4).
    implementation("no.nordicsemi.android:mcumgr-ble:3.4.1")

    testImplementation("junit:junit:4.13.2")
}
