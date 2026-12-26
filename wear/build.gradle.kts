import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Same release key as the phone app (see app/build.gradle.kts). The phone and the watch must share
// the application ID and the signing key, or the Wearable Data Layer will not connect them.
val signingProps = Properties().apply {
    val f = file(System.getenv("STEADY_SIGNING") ?: "${System.getProperty("user.home")}/.android-keys/mpe-instruments.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.patrickreynolds.steady.wear"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.patrickreynolds.steady"   // same as the phone app, for the Data Layer later
        minSdk = 30          // Wear OS 3, the oldest the Galaxy Watch 5 Pro ran
        targetSdk = 35
        versionCode = 4
        versionName = "0.2.2"
    }
    signingConfigs {
        if (signingProps.isNotEmpty()) create("release") {
            storeFile = file(signingProps.getProperty("storeFile"))
            storePassword = signingProps.getProperty("storePassword")
            keyAlias = signingProps.getProperty("keyAlias")
            keyPassword = signingProps.getProperty("keyPassword")
        }
    }
    buildTypes {
        // Debug uses the release key too, so the test build can update in place to the release build
        // later, and adb run-as can still pull the heart records off the watch while testing.
        debug {
            signingConfig = signingConfigs.findByName("release") ?: signingConfig
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.wear.compose:compose-material:1.4.1")
    implementation("androidx.wear.compose:compose-foundation:1.4.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.health:health-services-client:1.1.0")
    // Health Services returns Guava futures; it already brings Guava at run time, this lets us compile against it.
    implementation("com.google.guava:guava:32.0.1-android")
    // Samsung Health Sensor SDK, for beat-to-beat intervals (sleep HRV). Samsung's licence: not in the
    // repo. Download it (WATCH.md) and put samsung-health-sensor-api.aar in wear/libs/.
    implementation(files("libs/samsung-health-sensor-api.aar"))
    testImplementation("junit:junit:4.13.2")
}
