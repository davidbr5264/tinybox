plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.tinybox"
    compileSdk = 35
    // Matches the engine's NDK so the native libraries are stripped by the same toolchain.
    ndkVersion = "29.0.13846066"

    defaultConfig {
        applicationId = "com.example.tinybox"
        minSdk = 26
        // Intentionally kept at 28 for maximum compatibility with Android 10 (EMUI 10.1)
        // hidden-API behavior inside Bcore virtualization hooks.
        targetSdk = 28
        // CI sets these so every build/tag is distinguishable and upgradable; local builds use the defaults.
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionName = if (System.getenv("GITHUB_REF_TYPE") == "tag") {
            System.getenv("GITHUB_REF_NAME")?.removePrefix("v") ?: "0.1.0"
        } else {
            "0.1.0"
        }

        // The UI is English-only; drop the translations that AppCompat and friends ship.
        // (resourceConfigurations is the long-standing API; it works on every AGP 8.x.)
        resourceConfigurations += listOf("en")
    }

    // One APK per CPU type plus a universal one. The Huawei Y6p's installer rejected an arm64-only
    // build ("not compatible with your device's CPU"): the phone runs a 32-bit userspace even though
    // its CPU is 64-bit capable, so it needs the armeabi-v7a APK (or the universal one). Per-ABI APKs
    // are smaller because they carry only one set of the engine's native libraries.
    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a")
            isUniversalApk = true
        }
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("KEYSTORE_PATH")
            if (!keystorePath.isNullOrBlank()) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // R8 shrinks code + resources. Bcore reflection hooks are protected in proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            val hasKeystore = !System.getenv("KEYSTORE_PATH").isNullOrBlank()
            signingConfig = if (hasKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        // Bcore is compiled for Java 21; the host follows so both use one toolchain (JDK 21).
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    kotlinOptions {
        jvmTarget = "21"
    }

    lint {
        disable += "ExpiredTargetSdkVersion"
    }

    // The bundled microG APKs are already compressed. Storing them as-is skips a pointless second
    // deflate at build time and lets the installer stream them straight out of the APK.
    androidResources {
        noCompress += "apk"
    }

    packaging {
        // Bcore loads its native libraries from the extracted lib directory.
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    testImplementation("junit:junit:4.13.2")

    implementation(project(":Bcore"))
}
