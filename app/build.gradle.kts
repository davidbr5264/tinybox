plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.tinybox"
    compileSdk = 34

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

        ndk {
            // Keep APK lean for Huawei Y6p (64-bit ARM). Add "armeabi-v7a" only if needed.
            abiFilters += listOf("arm64-v8a")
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
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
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

    // Uncomment once you add the Bcore module directory from a BlackBox fork:
    // implementation(project(":Bcore"))
}
