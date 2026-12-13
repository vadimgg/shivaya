// Keep Gradle outputs beside the iOS, preview, and artwork builds.
layout.buildDirectory.set(layout.projectDirectory.dir("../build/android"))

subprojects {
    layout.buildDirectory.set(rootProject.layout.buildDirectory.dir(name))
}
