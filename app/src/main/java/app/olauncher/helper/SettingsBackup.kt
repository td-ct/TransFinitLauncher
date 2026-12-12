package app.olauncher.helper

import org.json.JSONArray
import org.json.JSONObject

object SettingsBackup {

    const val VERSION = 1

    private const val KEY_VERSION = "version"
    private const val KEY_ENTRIES = "entries"
    private const val KEY_TYPE = "t"
    private const val KEY_VALUE = "v"

    private const val TYPE_STRING = "s"
    private const val TYPE_INT = "i"
    private const val TYPE_LONG = "l"
    private const val TYPE_FLOAT = "f"
    private const val TYPE_BOOLEAN = "b"
    private const val TYPE_STRING_SET = "ss"

    fun encode(entries: Map<String, Any?>): String {
        val encoded = JSONObject()
        entries.forEach { (key, value) ->
            val entry = encodeValue(value) ?: return@forEach
            encoded.put(key, entry)
        }
        return JSONObject()
            .put(KEY_VERSION, VERSION)
            .put(KEY_ENTRIES, encoded)
            .toString()
    }

    fun decode(json: String): Map<String, Any?>? {
        return try {
            val root = JSONObject(json)
            val entries = root.optJSONObject(KEY_ENTRIES) ?: return null
            val decoded = mutableMapOf<String, Any?>()
            entries.keys().forEach { key ->
                val value = decodeValue(entries.optJSONObject(key)) ?: return@forEach
                decoded[key] = value
            }
            decoded
        } catch (e: Exception) {
            null
        }
    }

    private fun encodeValue(value: Any?): JSONObject? = when (value) {
        is String -> JSONObject().put(KEY_TYPE, TYPE_STRING).put(KEY_VALUE, value)
        is Int -> JSONObject().put(KEY_TYPE, TYPE_INT).put(KEY_VALUE, value)
        is Long -> JSONObject().put(KEY_TYPE, TYPE_LONG).put(KEY_VALUE, value)
        is Float -> JSONObject().put(KEY_TYPE, TYPE_FLOAT).put(KEY_VALUE, value.toDouble())
        is Boolean -> JSONObject().put(KEY_TYPE, TYPE_BOOLEAN).put(KEY_VALUE, value)
        is Set<*> -> JSONObject()
            .put(KEY_TYPE, TYPE_STRING_SET)
            .put(KEY_VALUE, JSONArray(value.filterIsInstance<String>().toList()))

        else -> null
    }

    private fun decodeValue(entry: JSONObject?): Any? {
        if (entry == null) return null
        return when (entry.optString(KEY_TYPE)) {
            TYPE_STRING -> entry.optString(KEY_VALUE)
            TYPE_INT -> entry.optInt(KEY_VALUE)
            TYPE_LONG -> entry.optLong(KEY_VALUE)
            TYPE_FLOAT -> entry.optDouble(KEY_VALUE, 0.0).toFloat()
            TYPE_BOOLEAN -> entry.optBoolean(KEY_VALUE)
            TYPE_STRING_SET -> {
                val array = entry.optJSONArray(KEY_VALUE) ?: JSONArray()
                (0 until array.length()).mapNotNull { array.optString(it) }.toSet()
            }

            else -> null
        }
    }
}
