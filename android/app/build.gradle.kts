plugins {
    alias(libs.plugins.android.application)
    // The Compose compiler, at the Kotlin version AGP 9.4 builds with
    alias(libs.plugins.kotlin.compose)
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

/** Copies files into a generated directory (optionally under a subdirectory, optionally with lower-case snake names),
 *  removing whatever else is there. */
abstract class StageFiles : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val sources: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val destination: DirectoryProperty

    /** The folder inside [destination] the files go to; none puts them directly in it. */
    @get:Input
    @get:Optional
    abstract val subdirectory: Property<String>

    /** Android's resource names: lower case, with "_" for "-" ("Cinzel-Regular.ttf" is R.font.cinzel_regular). */
    @get:Input
    abstract val resourceNames: Property<Boolean>

    @get:javax.inject.Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun stage() {
        val lowerSnake = resourceNames.get()
        files.sync {
            from(sources)
            into(subdirectory.map { destination.dir(it).get() }.orElse(destination.get()))
            if (lowerSnake) rename { it.lowercase().replace('-', '_') }
        }
    }
}

val playbackAssets = tasks.register<StageFiles>("stageChantAssets") {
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
    sources.from(names.map { rootProject.layout.projectDirectory.file("../shared/chant-assets/$it") })
    // the fonts' licences travel with them, as iOS bundles them
    sources.from(rootProject.layout.projectDirectory.dir("../shared/fonts").asFileTree.matching { include("OFL-*.txt") })
    resourceNames.set(false)
    destination.set(layout.buildDirectory.dir("generated/chantAssets"))
}

/** Both apps' typefaces from shared/fonts, as font resources */
val fontResources = tasks.register<StageFiles>("stageFonts") {
    sources.from(rootProject.layout.projectDirectory.dir("../shared/fonts").asFileTree.matching { include("*.ttf") })
    subdirectory.set("font")
    resourceNames.set(true)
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
    variant.sources.assets?.addGeneratedSourceDirectory(playbackAssets, StageFiles::destination)
    variant.sources.res?.addGeneratedSourceDirectory(fontResources, StageFiles::destination)
}

dependencies {
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)

    // The screens, in Compose (as iOS's in SwiftUI)
    // This BOM supports the SDK platform declared in compileSdk.
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.compose)
    // The session as state (StateFlow), read by the screens
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    // virtual time for what waits (SessionControlsStateTest), at the coroutines' own version
    testImplementation(libs.kotlinx.coroutines.test)
    // android.jar's org.json is only a stub in JVM tests; the parsers need the real one
    testImplementation(libs.json)
}
