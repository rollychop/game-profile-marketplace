import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.compose)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.serialization)
}

kotlin {
    androidLibrary {
        namespace = "com.rollychop.profiles.shared"
        compileSdk { version = release(libs.versions.compileSdk.get().toInt()) { minorApiLevel = 1 } }
        minSdk = libs.versions.minSdk.get().toInt()
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
        androidResources { enable = true }
    }
    // Desktop is only here to draw screenshots quickly, without an emulator.
    jvm { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { it.binaries.framework { baseName = "Shared"; isStatic = true } }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.animation)
            implementation(libs.compose.ui)
            implementation(libs.compose.resources)
            implementation(libs.coil.compose)
            implementation(libs.coil.ktor)
            implementation(libs.ktor.core)
            implementation(libs.serialization.json)
            implementation(libs.coroutines.core)
        }
        androidMain.dependencies { implementation(libs.ktor.okhttp); implementation(libs.activity.compose) }
        iosMain.dependencies { implementation(libs.ktor.darwin) }
        jvmMain.dependencies { implementation(libs.ktor.okhttp); implementation(compose.desktop.currentOs); implementation(libs.coroutines.swing) }
        jvmTest.dependencies { implementation(kotlin("test")); implementation(libs.compose.uiTest) }
    }
}

compose.resources { packageOfResClass = "com.rollychop.profiles.shared" }

tasks.withType<Test>().configureEach {
    // -Pshots=/some/folder writes the screens there as PNG files.
    providers.gradleProperty("shots").orNull?.let { systemProperty("shots", it); outputs.upToDateWhen { false } }
    providers.gradleProperty("server").orNull?.let { systemProperty("server", it); outputs.upToDateWhen { false } }
    systemProperty("java.awt.headless", "true")
    maxHeapSize = "1500m"
    setForkEvery(1)
    maxParallelForks = 2
}
