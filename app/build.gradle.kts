import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.carnager.squeeze"
    compileSdk = 36
    defaultConfig {
        applicationId = "dev.carnager.squeeze"
        minSdk = 28
        targetSdk = 36
        versionCode = 2
        versionName = "1.0.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    val keys = file("${System.getProperty("user.home")}/.local/android/release-keys/squeeze.properties")
    if (keys.isFile) {
        val signing = Properties().apply { keys.inputStream().use { load(it) } }
        signingConfigs.create("release") {
            storeFile = file(signing.getProperty("SQUEEZE_ANDROID_STORE_FILE"))
            storePassword = signing.getProperty("SQUEEZE_ANDROID_STORE_PASSWORD")
            keyAlias = signing.getProperty("SQUEEZE_ANDROID_KEY_ALIAS")
            keyPassword = signing.getProperty("SQUEEZE_ANDROID_KEY_PASSWORD")
        }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("release")
    }
    buildTypes.getByName("release") {
        isMinifyEnabled = true
        isShrinkResources = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
    }
    // Compress DEX in the standalone APK distributed through F-Droid.
    packaging.dex.useLegacyPackaging = true
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.05.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.0")
    implementation("androidx.media3:media3-transformer:1.8.0")
    implementation("androidx.media3:media3-effect:1.8.0")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
