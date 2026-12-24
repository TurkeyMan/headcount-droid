import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The interface: screens, theme and the Android pieces the core needs from the device.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// A release is signed with the project's own key where the build is given one, so each version can replace the last
// on a phone. The key is never in the repository: the build is told where the file is and what opens it. Without
// one a release build comes out unsigned, and a debug build is signed with whatever key the machine has.
val keystore: String? = System.getenv("HEADCOUNT_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }

android {
    namespace = "io.github.turkeyman.headcount"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.turkeyman.headcount"
        minSdk = 26
        targetSdk = 36
        // A release is numbered by the tag it is built from; any other build is the version being worked towards.
        versionCode = System.getenv("HEADCOUNT_VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = System.getenv("HEADCOUNT_VERSION")?.takeIf { it.isNotBlank() } ?: "0.1.0"
    }

    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = file(keystore)
            storePassword = System.getenv("HEADCOUNT_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("HEADCOUNT_KEY_ALIAS")
            keyPassword = System.getenv("HEADCOUNT_KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
}
