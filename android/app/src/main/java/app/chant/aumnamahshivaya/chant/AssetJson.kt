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
 * it is missing or malformed. Any thread: one asking while another reads it waits for that read and gets its value,
 * and once it is read, asking costs a volatile read.
 */
internal class ReadOnce<T : Any>(private val read: (AssetManager) -> T?) {
    @Volatile
    private var value: T? = null

    fun get(assets: AssetManager): T? = value ?: synchronized(this) { value ?: read(assets)?.also { value = it } }
}

/**
 * A tuning file of the app's assets (staged from shared/chant-assets), read once for the whole app (iOS: a type's
 * `static let current`): the companion of the type that holds its numbers extends this with the file's `name` and its
 * `read`, and is asked `current` by whichever needs them first.
 */
internal abstract class TuningFile<T : Any>(private val name: String) {
    private val once = ReadOnce(::load)

    /** The file from the app's assets, read once for the whole app, by whichever asks first; null if missing or malformed. */
    fun current(assets: AssetManager): T? = once.get(assets)

    private fun load(assets: AssetManager): T? = assets.json(name, ::read)

    /** The file's numbers from its `json` text, or null if it is malformed (as iOS's `init(json:)`). */
    fun parse(json: String): T? = readJson(json, ::read)

    /** The file's numbers from its object, or null if it is malformed. */
    protected abstract fun read(file: JSONObject): T?
}
