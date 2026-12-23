import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

// Real releases: put storeFile, storePassword, keyAlias and keyPassword in app/keystore.properties, which git ignores.
val signing = Properties().apply { rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use(::load) }
// ./gradlew :androidApp:assembleDirectRelease -PapiUrl=https://api.example.com
// ./gradlew :androidApp:bundlePlayRelease -PapiUrl=https://api.example.com
val apiUrl = providers.gradleProperty("apiUrl").getOrElse("")
// The ad account's app number, from AdMob. Without it the app has the network's sample number and can only show test ads.
// ./gradlew :androidApp:bundlePlayRelease -PadmobAppId=ca-app-pub-…~…
val sampleAds = "ca-app-pub-3940256099942544~3347511713"
val admobAppId = providers.gradleProperty("admobAppId").getOrElse(sampleAds)
require(Regex("ca-app-pub-\\d{16}~\\d{10}").matches(admobAppId)) { "admobAppId must look like ca-app-pub-1234567890123456~1234567890" }
require(apiUrl.isEmpty() || apiUrl.startsWith("https://")) { "apiUrl must start with https://" }

android {
    namespace = "com.rollychop.profiles.android"
    compileSdk { version = release(libs.versions.compileSdk.get().toInt()) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "com.rollychop.profiles"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.compileSdk.get().toInt()
        versionCode = 7
        versionName = "0.7.0"
        buildConfigField("String", "API_URL", "\"$apiUrl\"")
        buildConfigField("String", "ADMOB_APP_ID", "\"$admobAppId\"")
        buildConfigField("boolean", "SAMPLE_ADS", "${admobAppId == sampleAds}")
        manifestPlaceholders["admobAppId"] = admobAppId
        // Test builds may talk to a laptop on the same Wi-Fi. Builds with a fixed server only use https.
        manifestPlaceholders["network"] = if (apiUrl.isEmpty()) "@xml/network_test" else "@xml/network"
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
    // Same app, two ways to reach a phone. Google Play has its own rules about payments and updates.
    flavorDimensions += "channel"
    productFlavors {
        create("direct") { dimension = "channel"; isDefault = true }
        create("play") { dimension = "channel" }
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
    implementation(libs.coroutines.core)
    implementation(libs.ads.google)
    implementation(libs.ads.meta)
    "playImplementation"(libs.play.billing)
    "playImplementation"(libs.play.update)
}

// The Meta bridge still names Google's older ad library. Both together do not build.
configurations.configureEach {
    exclude(group = "com.google.android.gms", module = "play-services-ads")
    exclude(group = "com.google.android.gms", module = "play-services-ads-lite")
}
