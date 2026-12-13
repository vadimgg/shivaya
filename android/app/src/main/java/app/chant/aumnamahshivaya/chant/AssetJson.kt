package app.chant.aumnamahshivaya.chant

import android.content.res.AssetManager
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

/*
 * The app's JSON files from its assets (staged from shared/chant-assets), Android's alone (iOS: Bundle.main.url and
 * JSONDecoder): each reader (AumTuning, KailashTuning, ChantTimeline, LoopLevel) keeps only its fields and checks.
 */

/** Asset `name`, read and its object handed to `read`; null if it is missing, isn't JSON, or `read` finds it malformed. */
internal fun <T : Any> AssetManager.json(name: String, read: (JSONObject) -> T?): T? = try {
    open(name).bufferedReader().use { readJson(it.readText(), read) }
} catch (_: IOException) {
    null
}

/**
 * `text`'s object handed to `read`; null if it isn't JSON, or `read` finds it malformed (a field missing or of another
 * kind, which org.json throws as JSONException, or a check `read` makes).
 */
internal fun <T : Any> readJson(text: String, read: (JSONObject) -> T?): T? = try {
    read(JSONObject(text))
} catch (_: JSONException) {
    null
}

/** A JSON array's numbers. */
internal fun JSONArray.doubles(): List<Double> = List(length()) { getDouble(it) }

/** A JSON array's whole numbers. */
internal fun JSONArray.ints(): List<Int> = List(length()) { getInt(it) }

/**
 * A file read once for the whole app (iOS: a type's `static let current`), by whichever asks first; asked again while
 * it is missing or malformed. Any thread.
 */
internal class ReadOnce<T : Any>(private val read: (AssetManager) -> T?) {
    @Volatile
    private var value: T? = null

    fun get(assets: AssetManager): T? = value ?: read(assets)?.also { value = it }
}
