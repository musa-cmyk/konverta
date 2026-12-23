plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.musacmyk.konverta"
    compileSdk = 35
    // CI passes -PndkVersion=<NDK already on the runner>; Android Studio uses this default.
    ndkVersion = providers.gradleProperty("ndkVersion").getOrElse("27.0.12077973")

    defaultConfig {
        applicationId = "com.musacmyk.konverta"
        minSdk = 26 // Android 8.0
        targetSdk = 35
        // CI sets these from the build number (1.1.<n>); the bell compares them with the newest GitHub release.
        versionCode = providers.gradleProperty("appVersionCode").getOrElse("1").toInt()
        versionName = providers.gradleProperty("appVersion").getOrElse("1.1.0")
        ndk {
            // Real phones (arm64, older 32-bit arm) and the emulator (x86_64).
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    // The "Atur scan" screen is shared with Konverta Desktop.
    sourceSets["main"].java.srcDir(rootProject.file("scanui/src"))

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // One fixed key for every release, so a new APK installs over the old one (Android refuses an update
    // signed with a different key). CI reads it from the repository secrets; without them (a fork, a local
    // build) the APK falls back to the debug key and only installs fresh.
    val releaseKey = System.getenv("KONVERTA_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (releaseKey != null) {
            create("release") {
                storeFile = releaseKey
                storeType = "PKCS12"
                storePassword = System.getenv("KONVERTA_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KONVERTA_KEY_ALIAS") ?: "konverta"
                keyPassword = System.getenv("KONVERTA_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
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
    androidResources {
        noCompress += "traineddata"
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation(project(":core"))

    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Video & audio: Media3 Transformer (M4A, MP4, 720p, compress) uses the phone's own codecs.
    val media3 = "1.5.1"
    implementation("androidx.media3:media3-transformer:$media3")
    implementation("androidx.media3:media3-effect:$media3")
    implementation("androidx.media3:media3-common:$media3")

    // PDF text, merge, split, compress: Apache PDFBox, Android port (Apache 2.0).
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")

    // OCR (scanned PDFs and photos): Tesseract, offline. Models in assets/tessdata.
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")

    // Document camera with live page outline.
    val camerax = "1.4.1"
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    // Pictures: HEIC output and EXIF rotation on Android 8.
    implementation("androidx.heifwriter:heifwriter:1.0.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
}
