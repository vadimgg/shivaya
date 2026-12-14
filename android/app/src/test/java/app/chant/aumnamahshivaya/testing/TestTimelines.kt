package app.chant.aumnamahshivaya.testing

import app.chant.aumnamahshivaya.chant.ChantTimeline

/** Small timelines whose numbers are easy to follow: two Aum recitations a 32.25 s pass, one Shiva round of six words. */
internal object TestTimelines {
    val aum = requireNotNull(
        ChantTimeline.parse("""{"duration": 32.25, "repeats": true, "cycles": [[2, 4, 7, 12], [17, 20, 22, 28]]}"""),
    )

    val shiva = requireNotNull(
        ChantTimeline.parse(
            """{"duration": 20, "repeats": true, "rounds": [[0, 20]],
               "shivas": [${(0 until 6).joinToString { "[${0.9 + 2 * it}, ${1.5 + 2 * it}]" }}],
               "chant": [[0.9, 11.5]], "swell": {"rate": 20}}""",
        ),
    )
}
