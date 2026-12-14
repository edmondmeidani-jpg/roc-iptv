plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.roc.iptv"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.roc.iptv"
        minSdk = 23
        targetSdk = 34
        // every build on GitHub gets a bigger number, so it installs over the old one
        val run = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0
        versionCode = 1000 + run
        versionName = "1.9.$run"
        buildConfigField("int", "BUILD_NO", run.toString())
    }
    signingConfigs {
        // one fixed key for every build (an update only installs over the app when the key is the same)
        create("roc") {
            System.getenv("ROC_KEYSTORE")?.let { ks ->
                storeFile = file(ks)
                storePassword = System.getenv("ROC_KEY_PASS")
                keyAlias = System.getenv("ROC_KEY_ALIAS") ?: "roc"
                keyPassword = System.getenv("ROC_KEY_PASS")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (System.getenv("ROC_KEYSTORE") != null) signingConfigs.getByName("roc") else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    lint { abortOnError = false; checkReleaseBuilds = false }
    testOptions { unitTests.isIncludeAndroidResources = true; unitTests.all { it.testLogging { showStandardStreams = true } } }
    packaging { resources.excludes += setOf("META-INF/*.kotlin_module", "META-INF/AL2.0", "META-INF/LGPL2.1") }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.02")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    val media3 = "1.10.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-exoplayer-dash:$media3")
    implementation("androidx.media3:media3-datasource-okhttp:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.google.zxing:core:3.5.3")
    // FFmpeg audio decoder (AC3, E-AC3, DTS, …) for boxes that cannot play these sounds themselves
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.9.0+1")

    // pictures of the screens, drawn on the build machine (not in the app)
    testImplementation(composeBom)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
