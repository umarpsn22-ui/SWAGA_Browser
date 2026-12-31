plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.swaga.browser"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.swaga.browser"
        minSdk = 26
        targetSdk = 35
        versionCode = 18
        versionName = "0.1.12-beta"
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    signingConfigs {
        create("swagaRelease") {
            val storePath = System.getenv("SWAGA_KEYSTORE_PATH")
            val storePass = System.getenv("SWAGA_KEYSTORE_PASSWORD")
            val alias = System.getenv("SWAGA_KEY_ALIAS")
            val keyPass = System.getenv("SWAGA_KEY_PASSWORD")
            if (!storePath.isNullOrBlank() && !storePass.isNullOrBlank() && !alias.isNullOrBlank() && !keyPass.isNullOrBlank()) {
                storeFile = file(storePath)
                storePassword = storePass
                keyAlias = alias
                keyPassword = keyPass
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (System.getenv("SWAGA_KEYSTORE_PATH").isNullOrBlank()) {
                signingConfigs.getByName("debug") // Compile-check only; CI must not publish this as an update.
            } else signingConfigs.getByName("swagaRelease")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    implementation("org.mozilla.geckoview:geckoview:139.0.20250609112858")
    implementation("com.wireguard.android:tunnel:1.0.20260102")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
}
