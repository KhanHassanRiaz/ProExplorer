import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

val uploadSigningFile = rootProject.file("keystore.properties")
val uploadSigningProperties = Properties().apply {
    if (uploadSigningFile.exists()) uploadSigningFile.inputStream().use { input -> load(input) }
}

// Every release build takes the next number from version.txt. Commit that file after
// uploading, so the number never goes back (Play refuses a versionCode it has seen).
abstract class NextVersionTask : DefaultTask() {
    @get:Internal abstract val counter: RegularFileProperty
    @get:OutputFile abstract val number: RegularFileProperty

    @TaskAction
    fun next() {
        val n = counter.get().asFile.readText().trim().toInt() + 1
        counter.get().asFile.writeText("$n\n")
        number.get().asFile.writeText("$n")
    }
}

val nextVersion = tasks.register<NextVersionTask>("nextVersion") {
    counter.set(rootProject.layout.projectDirectory.file("version.txt"))
    number.set(layout.buildDirectory.file("version/number.txt"))
    outputs.upToDateWhen { false }
    mustRunAfter("testDebugUnitTest") // failed tests do not use up a number
}

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        val number = nextVersion.flatMap { it.number }.map { it.asFile.readText().toInt() }
        variant.outputs.forEach { output ->
            output.versionCode.set(number)
            output.versionName.set(number.map { "1.0.$it" })
        }
    }
}

// A release is only built when the tests pass, and each bundle is also kept under its version.
tasks.matching { it.name == "bundleRelease" || it.name == "assembleRelease" }.configureEach {
    dependsOn("testDebugUnitTest")
}

val keepBundle = tasks.register<Copy>("keepBundle") {
    val number = layout.buildDirectory.file("version/number.txt")
    from(layout.buildDirectory.file("outputs/bundle/release/app-release.aab"))
    into(rootProject.layout.projectDirectory.dir("releases"))
    rename { "ProExplorer-1.0.${number.get().asFile.readText()}.aab" }
}

tasks.matching { it.name == "bundleRelease" }.configureEach { finalizedBy(keepBundle) }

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
