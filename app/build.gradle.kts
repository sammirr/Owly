plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Version comes from the CI build number (GitHub Actions sets GITHUB_RUN_NUMBER).
// Locally it is 0. The same N is used as the release tag (v1.0.N).
val runNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "0").toInt()

android {
    namespace = "com.owly.kids"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.owly.kids"
        minSdk = 24
        targetSdk = 34
        versionCode = runNumber
        versionName = "1.0.$runNumber"
    }

    signingConfigs {
        // The key is not stored in the repo. On CI a keystore coming from GitHub
        // Secrets is used so every build is signed with the same key (so updates
        // install over each other without a "signature mismatch"). Locally, if the
        // secret is missing, Gradle uses its own default debug key.
        getByName("debug") {
            val ksPath = System.getenv("OWLY_KEYSTORE_PATH")
            if (ksPath != null && file(ksPath).exists()) {
                storeFile = file(ksPath)
                storePassword = System.getenv("OWLY_STORE_PASSWORD")
                keyAlias = System.getenv("OWLY_KEY_ALIAS")
                keyPassword = System.getenv("OWLY_KEY_PASSWORD")
            }
        }
        // Release uses the SAME keystore secrets as debug, so release APKs install
        // over earlier (debug-signed) ones without a signature mismatch.
        create("release") {
            val ksPath = System.getenv("OWLY_KEYSTORE_PATH")
            if (ksPath != null && file(ksPath).exists()) {
                storeFile = file(ksPath)
                storePassword = System.getenv("OWLY_STORE_PASSWORD")
                keyAlias = System.getenv("OWLY_KEY_ALIAS")
                keyPassword = System.getenv("OWLY_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // Keep minify OFF: R8/proguard would risk stripping Compose/accessibility
            // classes used reflectively and break the anti-tamper service.
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Sign release with the stable keystore when available, otherwise fall
            // back to the debug key so the APK is still signed and installable.
            val ksPath = System.getenv("OWLY_KEYSTORE_PATH")
            signingConfig = if (ksPath != null && file(ksPath).exists())
                signingConfigs.getByName("release")
            else
                signingConfigs.getByName("debug")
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
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.google.android.material:material:1.12.0")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
}

// build: stable signing key via GitHub Secrets
