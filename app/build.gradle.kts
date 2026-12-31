import java.util.Properties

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
        val version = Properties().apply { rootProject.file("version.properties").inputStream().use { load(it) } }
        versionCode = version.getProperty("VERSION_CODE").toInt()
        versionName = version.getProperty("VERSION_NAME")

        // "owner/name" on GitHub Actions, for "check for update"; empty elsewhere.
        buildConfigField("String", "ANVO_REPO", "\"${System.getenv("GITHUB_REPOSITORY") ?: ""}\"")

        // Native inference (llama.cpp) runs on arm64 phones only; other ABIs simply have no model engine.
        ndk {
            abiFilters += "arm64-v8a"
        }
        val armArch = (project.findProperty("anvoArmArch") as String?) ?: "armv8.2-a+dotprod+fp16"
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
        // The release key comes from the environment (GitHub secrets in release.yml), never from the repository.
        System.getenv("ANVO_KEYSTORE_FILE")?.let { path ->
            create("release") {
                storeFile = file(path)
                storePassword = System.getenv("ANVO_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANVO_KEY_ALIAS")
                keyPassword = System.getenv("ANVO_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        // CI ships this build to phones. Debuggable apps run Compose far slower, so it is not debuggable.
        debug {
            isDebuggable = false
            buildConfigField("boolean", "DEBUG_KEY", "true")
        }
        release {
            buildConfigField("boolean", "DEBUG_KEY", "false")
            isMinifyEnabled = false
            // Without the key the release APK stays unsigned.
            signingConfig = signingConfigs.findByName("release")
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
    implementation(project(":core"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.security.crypto)
    implementation(libs.kotlinx.coroutines.android)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.pdfbox.android)
    implementation(libs.tesseract)
    testImplementation(libs.junit)
}
