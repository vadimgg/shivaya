package app.chant.aumnamahshivaya.testing

import app.chant.aumnamahshivaya.chant.ChantTimeline
import app.chant.aumnamahshivaya.graphics.AumTuning
import app.chant.aumnamahshivaya.graphics.KailashTuning
import java.io.File

/** The repository's shared/ folder, which Gradle hands the unit tests (app/build.gradle.kts, testOptions). */
internal object Shared {
    private val folder = File(requireNotNull(System.getProperty("shared")) { "Gradle sets the shared folder" })

    fun text(path: String): String = folder.resolve(path).readText()

    fun file(path: String): File = folder.resolve(path)

    /** A recording's timings, as the app loads them: "chant-loop" or "shiva-loop". */
    fun timeline(name: String): ChantTimeline = requireNotNull(ChantTimeline.parse(text("chant-assets/$name.json")))

    val aum: AumTuning get() = requireNotNull(AumTuning.parse(text("chant-assets/aum.json")))

    val kailash: KailashTuning get() = requireNotNull(KailashTuning.parse(text("chant-assets/kailash.json")))
}
