pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Only for the OCR library (idea 16).
        maven {
            url = uri("https://jitpack.io")
            content { includeGroup("cz.adaptech.tesseract4android") }
        }
    }
}
rootProject.name = "assistant-app"
// Plain Kotlin that the phone and the computer share. No Android in here.
include(":core")
// One build makes one of the two: the phone app (default), or the computer window with -PdesktopOnly=true.
if (providers.gradleProperty("desktopOnly").isPresent) include(":desktop") else include(":app")
