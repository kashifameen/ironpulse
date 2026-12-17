plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.ironpulse.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ironpulse.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 21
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

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
            all {
                it.maxHeapSize = "2g"
            }
        }
    }
}

dependencies {
    implementation(project(":shared"))

    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    // WebKit AssetLoader for embedded Clean Cooking 1,418-recipe Halal Meal Prep engine
    implementation("androidx.webkit:webkit:1.12.1")

    // CameraX + Google ML Kit On-Device Barcode & Nutrition Label OCR Scanner
    val cameraXVersion = "1.5.3"
    implementation("androidx.camera:camera-core:$cameraXVersion")
    implementation("androidx.camera:camera-camera2:$cameraXVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraXVersion")
    implementation("androidx.camera:camera-view:$cameraXVersion")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")

    // Coil for animated GIFs, exercise demos & scanned food product photos
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-gif:2.7.0")

    // Networking for self-hosted server sync, Mealie & Open Food Facts API
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // Wear OS Data Layer API for companion phone <-> watch sync
    implementation("com.google.android.gms:play-services-wearable:18.2.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    // Health Connect (steps, heart rate, sleep, weight) & WorkManager background biometrics sync
    implementation("androidx.health.connect:connect-client:1.1.0-beta01")
    implementation("androidx.work:work-runtime-ktx:2.10.5")
    implementation("com.google.guava:guava:33.3.1-android")

    testImplementation("junit:junit:4.13.2")
    testImplementation(composeBom)
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    debugImplementation(composeBom)
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
