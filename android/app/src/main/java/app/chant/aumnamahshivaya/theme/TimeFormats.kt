package app.chant.aumnamahshivaya.theme

/** A length in whole minutes, as iOS's formatMinutes: "under a minute", "25 min", "1 h 40 min". */
internal fun formatMinutes(seconds: Double): String {
    val m = Math.round(seconds / 60).toInt()
    if (m < 1) return "under a minute"
    if (m < 60) return "$m min"
    val h = m / 60
    val r = m % 60
    return if (r == 0) "$h h" else "$h h $r min"
}

/** Whether a clock shows its hours: always ("0:05:23"), or only from an hour on ("28:14", "1:04:12"). */
internal enum class Hours { ALWAYS, WHEN_NEEDED }

/**
 * A length as a clock shows it: with its hours always, as iOS's `.time(pattern: .hourMinuteSecond)` ("0:05:23", the
 * meditation timer), or only when it has some ("28:14", "1:04:12").
 */
internal fun clock(seconds: Long, hours: Hours): String {
    val h = seconds / 3_600
    val m = (seconds / 60 % 60).toInt()
    val s = (seconds % 60).toInt()
    return if (h > 0 || hours == Hours.ALWAYS) "$h:${twoDigits(m)}:${twoDigits(s)}" else "$m:${twoDigits(s)}"
}

/** A number in two digits at least: "07" for 7. */
internal fun twoDigits(value: Int): String = value.toString().padStart(2, '0')

/** A length as it is spoken, as iOS's `.units(allowed: [.hours, .minutes, .seconds])`: "1 hr, 5 min, 23 sec". */
internal fun spokenDuration(seconds: Long): String {
    val parts = listOf(seconds / 3_600 to "hr", seconds / 60 % 60 to "min", seconds % 60 to "sec")
        .filter { (value, _) -> value > 0 }
        .map { (value, unit) -> "$value $unit" }
    return parts.joinToString(", ").ifEmpty { "0 sec" }
}
