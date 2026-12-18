plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.ironpulse.wear"
    compileSdk = 35

    defaultConfig {
        // Must match mobile applicationId for Wear Data Layer communication
        applicationId = "com.ironpulse.app"
        minSdk = 30
        targetSdk = 35
        versionCode = 19
        versionName = "3.11.0"
    }

    signingConfigs {
        val ksPath = System.getenv("IRONPULSE_KEYSTORE_PATH")
        if (!ksPath.isNullOrBlank() && file(ksPath).exists()) {
            create("ironpulse") {
                storeFile = file(ksPath)
                storePassword = System.getenv("IRONPULSE_KEYSTORE_PASS")
                keyAlias = System.getenv("IRONPULSE_KEY_ALIAS") ?: "ironpulse"
                keyPassword = System.getenv("IRONPULSE_KEY_PASS")
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        val persistentSigning = signingConfigs.findByName("ironpulse")
        debug {
            if (persistentSigning != null) {
                signingConfig = persistentSigning
            }
        }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            if (persistentSigning != null) {
                signingConfig = persistentSigning
            }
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
    }
}

dependencies {
    implementation(project(":shared"))

    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")

    // Jetpack Compose for Wear OS
    implementation("androidx.wear.compose:compose-material:1.4.0")
    implementation("androidx.wear.compose:compose-foundation:1.4.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")

    // Wear OS Data Layer API
    implementation("com.google.android.gms:play-services-wearable:18.2.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    // Wear Tile ("Next: <routine>")
    implementation("androidx.wear.tiles:tiles:1.4.1")
    implementation("androidx.wear.protolayout:protolayout:1.2.1")
    implementation("androidx.concurrent:concurrent-futures:1.1.0")

    testImplementation("junit:junit:4.13.2")
}
