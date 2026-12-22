import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

// Real releases: put storeFile, storePassword, keyAlias and keyPassword in app/keystore.properties, which git ignores.
val signing = Properties().apply { rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use(::load) }
// ./gradlew :androidApp:assembleRelease -PapiUrl=https://api.example.com
val apiUrl = providers.gradleProperty("apiUrl").getOrElse("")
require(apiUrl.isEmpty() || apiUrl.startsWith("https://")) { "apiUrl must start with https://" }

android {
    namespace = "com.rollychop.profiles.android"
    compileSdk { version = release(libs.versions.compileSdk.get().toInt()) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "com.rollychop.profiles"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.compileSdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "API_URL", "\"$apiUrl\"")
        // Test builds may talk to a laptop on the same Wi-Fi. Builds with a fixed server only use https.
        manifestPlaceholders["cleartext"] = apiUrl.isEmpty().toString()
    }
    buildFeatures { buildConfig = true; compose = true }
    signingConfigs {
        if (signing.isNotEmpty()) create("release") {
            storeFile = rootProject.file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.activity.compose)
    implementation(libs.compose.ui)
}
