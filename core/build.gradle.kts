import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

// The shared logic: a plain JVM library, so anything that needs Android fails to compile here.
// Its tests stay with the app's for now.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.withType<KotlinCompile> {
    kotlinOptions.jvmTarget = "17"
}
