package app.chant.aumnamahshivaya.chant

/**
 * The chants the app offers, named as iOS's Chant: `key` is its raw value ("aumNamahShivaya", as the session plan's keys
 * spell it), `latin` its name in carved capitals, `devanagari` its name in Devanagari, beneath, `title` its name on the
 * lock screen, and `recording` the name shared by the lossless loop and its cue file in the assets.
 */
internal enum class Chant(
    val key: String,
    val latin: String,
    val devanagari: String,
    val title: String,
    val recording: String,
) {
    AUM_NAMAH_SHIVAYA("aumNamahShivaya", "AUM NAMAH SHIVAYA", "ॐ नमः शिवाय", "Aum Namah Shivaya", "chant-loop"),
    SHIVA_SHIVA("shivaShiva", "SHIVA SHIVA", "शिव शिव", "Shiva Shiva", "shiva-loop");

    val recordingFile: String get() = "$recording.flac"
    val timingFile: String get() = "$recording.json"

    /** The voice's loudness through the loop (LoopLevel), where there is one: Aum Namah Shivaya's. */
    val levelFile: String get() = "$recording-level.json"

    companion object {
        /** "round" or "rounds", as iOS's Chant.roundUnit. */
        fun roundUnit(count: Int): String = if (count == 1) "round" else "rounds"
    }

    /** The chant a tap on the name switches to. */
    val other: Chant
        get() = when (this) {
            AUM_NAMAH_SHIVAYA -> SHIVA_SHIVA
            SHIVA_SHIVA -> AUM_NAMAH_SHIVAYA
        }
}
