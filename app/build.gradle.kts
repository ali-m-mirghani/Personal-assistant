plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.personal.assistant"
    compileSdk = 34
    // Must equal NDK_VERSION in .github/workflows/build.yml (installed there with sdkmanager).
    ndkVersion = "26.1.10909125"

    defaultConfig {
        applicationId = "com.personal.assistant"
        minSdk = 26
        targetSdk = 34
        versionCode = 11
        versionName = "0.10.0"

        // Native inference (llama.cpp) runs on arm64 phones only; other ABIs simply have no model engine.
        ndk {
            abiFilters += "arm64-v8a"
        }
        val armArch = (project.findProperty("anvoArmArch") as String?) ?: "armv8.2-a+dotprod"
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_static", "-DANVO_ARM_ARCH=$armArch")
            }
        }
        // Kept in sync with the compiler flag above so NativeLlama can refuse CPUs that would crash.
        buildConfigField("boolean", "ANVO_REQUIRES_DOTPROD", armArch.contains("dotprod").toString())
    }

    // One fixed debug key, so every CI build can update the installed app without uninstalling.
    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = libs.versions.composeCompiler.get()
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.security.crypto)
    implementation(libs.kotlinx.coroutines.android)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    testImplementation(libs.junit)
}
