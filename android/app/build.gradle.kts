import java.util.Properties

plugins {
    id("com.android.application")
}

// Bản build từ GitHub không có key: repo public nên ai cũng tải được APK. Khi đó nhập key trong app.
val mapsApiKey: String = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use(::load)
}.getProperty("MAPS_API_KEY", "")

android {
    namespace = "dev.zeppmotonav"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.zeppmotonav"
        minSdk = 29
        targetSdk = 36
        versionCode = 2
        versionName = "0.2.0"
        multiDexEnabled = true
        buildConfigField("String", "MAPS_API_KEY", "\"$mapsApiKey\"")
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

configurations.configureEach {
    // Navigation SDK đã gồm sẵn Maps SDK.
    if (name == "implementation") exclude(group = "com.google.android.gms", module = "play-services-maps")
}

dependencies {
    implementation(project(":core"))
    implementation("com.google.android.libraries.navigation:navigation:8.1.0")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
}
