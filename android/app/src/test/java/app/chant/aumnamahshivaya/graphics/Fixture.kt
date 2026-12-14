package app.chant.aumnamahshivaya.graphics

import app.chant.aumnamahshivaya.testing.Shared
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import kotlin.math.abs
import kotlin.math.floor

/**
 * A choreography fixture in shared/fixtures: one row of numbers per sampled moment, named by `fields`, as iOS's
 * Fixture. iOS's tests record them (`make fixtures`, only after the look was changed on purpose); Android's read the
 * same files and compare, which keeps the two apps' curves equal.
 */
internal data class Fixture(
    /** What was sampled, and how, in words. */
    val about: String,
    val fields: List<String>,
    val rows: List<List<Double>>,
) {
    companion object {
        const val TOLERANCE = 1e-6

        /** Checks `sampled` against the saved fixture `name`, field by field. */
        fun check(sampled: Fixture, name: String) {
            val saved = JSONObject(Shared.text("fixtures/$name.json"))
            val fields = saved.getJSONArray("fields").let { a -> List(a.length()) { a.getString(it) } }
            val rows = saved.getJSONArray("rows").let { a ->
                List(a.length()) { r -> a.getJSONArray(r).let { row -> List(row.length()) { row.getDouble(it) } } }
            }
            assertEquals("$name: fields", fields, sampled.fields)
            assertEquals("$name: rows", rows.size, sampled.rows.size)
            val mismatches = mutableListOf<String>()
            for ((r, pair) in rows.zip(sampled.rows).withIndex()) {
                val (a, b) = pair
                for ((f, values) in a.zip(b).withIndex()) {
                    val (x, y) = values
                    if (abs(x - y) > TOLERANCE) {
                        mismatches += "$name row $r (${sampled.fields[0]} ${b[0]}) ${sampled.fields[f]}: saved $x, now $y"
                    }
                }
            }
            if (mismatches.isNotEmpty()) {
                fail((mismatches.take(10) + "$name: ${mismatches.size} values differ").joinToString("\n"))
            }
        }

        /** Moments from 0 up to `end` (inclusive), `step` apart, without accumulating rounding. */
        fun times(through: Double, step: Double): List<Double> = (0..floor(through / step).toInt()).map { it * step }
    }
}
