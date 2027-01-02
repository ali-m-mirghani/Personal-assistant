import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

// The computer window (Windows first). Built only with -PdesktopOnly=true.
plugins {
    alias(libs.plugins.kotlin.jvm)
    id("org.jetbrains.compose") version "1.6.11"
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.withType<KotlinCompile> {
    kotlinOptions.jvmTarget = "17"
}

// The same Compose compiler the phone app uses: it is the one that matches our Kotlin.
compose {
    kotlinCompilerPlugin.set(libs.versions.composeCompiler.map { "androidx.compose.compiler:compiler:$it" })
}

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    // Draws the pairing code.
    implementation("com.google.zxing:core:3.5.3")
}

// The flower and the icons are drawn by the phone's own files: one drawing, two screens.
val phoneDrawing by tasks.registering(Sync::class) {
    from(rootProject.file("app/src/main/java/com/personal/assistant/ui")) { include("AnvoMark.kt", "LineIcons.kt") }
    into(layout.buildDirectory.dir("phone-drawing"))
}
kotlin.sourceSets.named("main") { kotlin.srcDir(phoneDrawing) }

// The window reads its version number from the same single file as the phone.
tasks.processResources {
    from(rootProject.file("version.properties"))
    from(rootProject.file("app/src/main/res/font")) { into("font") }
}

compose.desktop {
    application {
        mainClass = "com.personal.assistant.desktop.MainKt"
        nativeDistributions {
            packageName = "Anvo"
            // Arabic names of days and months are not in the default Java runtime.
            modules("jdk.localedata", "jdk.httpserver", "jdk.crypto.ec")
            // The model engine (llama-server) is put here by the Windows build and shipped beside the app.
            appResourcesRootDir.set(layout.projectDirectory.dir("resources"))
        }
    }
}
