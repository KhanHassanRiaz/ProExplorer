import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

val uploadSigningFile = rootProject.file("keystore.properties")
val uploadSigningProperties = Properties().apply {
    if (uploadSigningFile.exists()) uploadSigningFile.inputStream().use { input -> load(input) }
}

android {
    namespace = "com.accessiblemap"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.accessiblemap"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            if (uploadSigningFile.exists()) {
                signingConfig = signingConfigs.create("upload") {
                    storeFile = rootProject.file(uploadSigningProperties.getProperty("storeFile"))
                    storePassword = uploadSigningProperties.getProperty("storePassword")
                    keyAlias = uploadSigningProperties.getProperty("keyAlias")
                    keyPassword = uploadSigningProperties.getProperty("keyPassword")
                }
            }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = false
    }
    androidResources {
        noCompress += listOf("json", "geojson")
    }
    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.maplibre.android)
    testImplementation("junit:junit:4.13.2")
}
