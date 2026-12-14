plugins {
    id("com.android.application") version "9.4.0"
    // The Compose compiler, at the Kotlin version AGP 9.4 builds with
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10"
}

android {
    namespace = "app.chant.aumnamahshivaya"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.chant.aumnamahshivaya"
        minSdk = 27
        targetSdk = 37
        versionCode = 6
        versionName = "0.1.0-beta.6"
    }

    // Release is shrunk and optimized by R8, so pace and load times are judged on the build people get (Compose is
    // markedly slower unoptimized). Nothing in the app is reflective (enum names are compared, not looked up; Media3,
    // Compose and coroutines ship their own keep rules; the manifest's components are kept by AAPT), so it needs no
    // rules of its own.
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            if (providers.gradleProperty("signReleaseWithDebugKey").orNull == "true") {
                signingConfig = signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    androidResources {
        noCompress += "flac"
        // English only, as iOS: Media3's strings in ~80 other languages stay out
        localeFilters += "en"
    }

    sourceSets.named("main") {
        res.directories.add(rootProject.layout.projectDirectory.dir("../shared/icons").asFile.absolutePath)
        // the skies' GLSL (Kindle.metal's port), read from the assets and compiled at run time (SkyContext)
        assets.directories.add("src/main/shaders")
    }

    // The unit tests read the real timings and tuning from shared/, as iOS's tests read them from the bundle
    testOptions {
        unitTests.all {
            val shared = rootProject.layout.projectDirectory.dir("../shared").asFile
            it.inputs.dir(shared.resolve("chant-assets"))
            it.inputs.dir(shared.resolve("fixtures"))
            it.systemProperty("shared", shared.absolutePath)
        }
    }
}

abstract class StageChantAssets : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val recordings: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val destination: DirectoryProperty

    @get:javax.inject.Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun stage() {
        files.sync {
            from(recordings)
            into(destination)
        }
    }
}

val playbackAssets = tasks.register<StageChantAssets>("stageChantAssets") {
    val names = listOf(
        "chant-loop.flac", "chant-loop.json", "chant-loop-level.json", "shiva-loop.flac", "shiva-loop.json",
        "kailash.json", "aum.json",
        // Kindle's layers of light, its map and marks, and the resting rim (KindleRenderer)
        "awaken-0.png", "awaken-1.png", "awaken-2.png", "awaken-3.png", "awaken-4.png", "awaken-map.png",
        "awaken-marks.png", "awaken-rest.png",
        // Kailash's layers and the storm's atlas with its colour planes (KailashRenderer)
        "kailash-sky.png", "kailash-shiva.png", "kailash-stars.png", "kailash-mountain.png", "kailash-mist.png",
        "kailash-halo.png", "kailash-shiva2.png", "kailash-shiva3.png", "kailash-snow-ridges.png", "kailash-storm.png",
        "kailash-storm-chroma.png",
        // the chant change's snow, its alpha beside its colour (BlizzardPlayback; tools/blizzard_android.py)
        "kailash-blizzard.mp4", "kailash-blizzard-baked.mp4",
    )
    recordings.from(names.map { rootProject.layout.projectDirectory.file("../shared/chant-assets/$it") })
    // the fonts' licences travel with them, as iOS bundles them
    recordings.from(rootProject.layout.projectDirectory.dir("../shared/fonts").asFileTree.matching { include("OFL-*.txt") })
    destination.set(layout.buildDirectory.dir("generated/chantAssets"))
}

/** Both apps' typefaces from shared/fonts, as font resources: Android's names are lower case ("Cinzel-Regular.ttf" is
 *  R.font.cinzel_regular). */
abstract class StageFonts : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val fonts: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val destination: DirectoryProperty

    @get:javax.inject.Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun stage() {
        files.sync {
            from(fonts)
            into(destination.dir("font"))
            rename { it.lowercase().replace('-', '_') }
        }
    }
}

val fontResources = tasks.register<StageFonts>("stageFonts") {
    fonts.from(rootProject.layout.projectDirectory.dir("../shared/fonts").asFileTree.matching { include("*.ttf") })
    destination.set(layout.buildDirectory.dir("generated/chantFonts"))
}

// The theme from shared/theme/tokens.json, written again whenever the JSON changes, as Xcode's Generated target writes
// Tokens.swift (tools/tokens.py writes both; `make test` checks neither was edited by hand)
val repository: Directory = rootProject.layout.projectDirectory.dir("..")
val generateTokens = tasks.register<Exec>("generateTokens") {
    inputs.files(repository.file("shared/theme/tokens.json"), repository.file("tools/tokens.py"))
    outputs.file(layout.projectDirectory.file("src/main/java/app/chant/aumnamahshivaya/theme/Tokens.kt"))
    workingDir(repository)
    commandLine("python3", "tools/tokens.py", "kotlin")
}
// The shaders' constants from shared/chant-assets/aum.json and kailash.json, written again whenever the JSON changes, as
// Xcode's Generated target writes KindleConstants.h and KailashConstants.h (tools/shader_constants.py writes them all;
// `make test` checks none was edited by hand)
val generateShaderConstants = tasks.register<Exec>("generateShaderConstants") {
    inputs.files(
        repository.file("shared/chant-assets/aum.json"), repository.file("shared/chant-assets/kailash.json"),
        repository.file("tools/shader_constants.py"),
    )
    outputs.files(
        layout.projectDirectory.file("src/main/shaders/KindleConstants.glsl"),
        layout.projectDirectory.file("src/main/shaders/KailashConstants.glsl"),
    )
    workingDir(repository)
    commandLine("python3", "tools/shader_constants.py", "glsl")
}
tasks.named("preBuild") { dependsOn(generateTokens, generateShaderConstants) }

androidComponents.onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(playbackAssets, StageChantAssets::destination)
    variant.sources.res?.addGeneratedSourceDirectory(fontResources, StageFonts::destination)
}

dependencies {
    val media3 = "1.11.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-session:$media3")

    // The screens, in Compose (as iOS's in SwiftUI)
    // This BOM supports the SDK platform declared in compileSdk.
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    // The session as state (StateFlow), read by the screens
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    testImplementation("junit:junit:4.13.2")
    // virtual time for what waits (SessionControlsStateTest), at the coroutines' own version
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    // android.jar's org.json is only a stub in JVM tests; the parsers need the real one
    testImplementation("org.json:json:20260814")
}
