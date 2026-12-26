plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.gray.lantern"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.gray.lantern"
        minSdk = 33
        targetSdk = 35
        val run = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = run
        versionName = "4.5.$run"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") } // aubio (native) for the phones that matter
    }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt") } }

    // The release key lives in GitHub secrets (see build.yml). Without it the release APK is built unsigned.
    val keystore = System.getenv("LANTERN_KEYSTORE")
    if (keystore != null) signingConfigs {
        create("lantern") {
            storeFile = file(keystore)
            storeType = "PKCS12"
            storePassword = System.getenv("LANTERN_KEY_PASSWORD")
            keyAlias = System.getenv("LANTERN_KEY_ALIAS") ?: "lantern"
            keyPassword = System.getenv("LANTERN_KEY_PASSWORD")
        }
    }
    buildTypes {
        // what CI ships: R8-shrunk, not debuggable (Compose runs much slower in debug)
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("lantern")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.06.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303") // android.jar's org.json is a stub on the plain JVM
}
