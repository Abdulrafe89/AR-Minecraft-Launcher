import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val localSecrets = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) file.inputStream().use(::load)
}

android {
    namespace = "com.abdulrafe89.arminecraftlauncher"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.abdulrafe89.arminecraftlauncher"
        minSdk = 26
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild { cmake { cppFlags += "-std=c++17" } }
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "MICROSOFT_CLIENT_ID", "\"${localSecrets.getProperty("MICROSOFT_CLIENT_ID", "")}\"")
    }
    buildFeatures { buildConfig = true }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(project(":launcher-core"))
    implementation(project(":version-manager"))
    implementation(project(":downloads"))
    implementation(project(":auth"))
    implementation(project(":runtime"))
    implementation(project(":renderer"))
}
