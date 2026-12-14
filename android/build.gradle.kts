plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

// Keep Gradle outputs beside the iOS, preview, and artwork builds.
layout.buildDirectory.set(layout.projectDirectory.dir("../build/android"))

subprojects {
    layout.buildDirectory.set(rootProject.layout.buildDirectory.dir(name))
}
