plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.voltlink.companion"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.voltlink.companion"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    // --- Optional release signing -------------------------------------------
    // To ship a release-signed APK, create key.properties (see README) and
    // uncomment this block. For "APK now", debug signing works for sideloading.
    //
    // val keyProps = java.util.Properties()
    // val keyFile = rootProject.file("key.properties")
    // if (keyFile.exists()) keyProps.load(keyFile.inputStream())
    // signingConfigs {
    //     create("release") {
    //         if (keyFile.exists()) {
    //             storeFile = file(keyProps["storeFile"] as String)
    //             storePassword = keyProps["storePassword"] as String
    //             keyAlias = keyProps["keyAlias"] as String
    //             keyPassword = keyProps["keyPassword"] as String
    //         }
    //     }
    // }

    buildTypes {
        release {
            isMinifyEnabled = false
            // signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("androidx.biometric:biometric:1.1.0")

    // --- Scooter engine (GPL-3.0; see NOTICE) ---
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1") // built with Kotlin 1.9 to match this project's compiler
    implementation("dev.mobile:dadb:1.2.10")          // ADB-over-TCP client
    implementation("io.grpc:grpc-okhttp:1.68.2")      // MoveOS diagnostics RPC (port 50005)
    implementation("io.grpc:grpc-stub:1.68.2")
}
