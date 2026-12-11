import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// local.properties is developer-owned and git-ignored, so it is the right place
// for a personal Soniox token. Drag the result into a release APK and it ships.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}
val localSonioxToken = localProperties.getProperty("soniox.token").orEmpty()
val localGeminiToken = localProperties.getProperty("gemini.token").orEmpty()

// Release signing comes from the same git-ignored file locally, and from
// repository secrets in CI (the workflow writes these keys before building).
val releaseStoreFile = localProperties.getProperty("signing.storeFile").orEmpty()
val releaseStorePassword = localProperties.getProperty("signing.storePassword").orEmpty()
val releaseKeyAlias = localProperties.getProperty("signing.keyAlias").orEmpty()
val releaseKeyPassword = localProperties.getProperty("signing.keyPassword").orEmpty()
val hasReleaseSigning = releaseStoreFile.isNotBlank() &&
    releaseStorePassword.isNotBlank() &&
    releaseKeyAlias.isNotBlank() &&
    releaseKeyPassword.isNotBlank()

android {
    namespace = "com.rebelyell"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.rebelyell"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "1.0"

        vectorDrawables {
            useSupportLibrary = true
        }

        buildConfigField("String", "SONIOX_TOKEN", "\"\"")
        buildConfigField("String", "GEMINI_TOKEN", "\"\"")
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("String", "SONIOX_TOKEN", "\"$localSonioxToken\"")
            buildConfigField("String", "GEMINI_TOKEN", "\"$localGeminiToken\"")
        }
        release {
            isMinifyEnabled = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)

    debugImplementation(libs.androidx.compose.ui.tooling)
}
