package app.videotranscript

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** A saved piece of text that is placed before the transcript when copying. */
data class Prefix(
    val id: String,
    val name: String,
    val text: String,
)

class PrefixStore(context: Context) {

    private val prefs = context.getSharedPreferences("prefixes", Context.MODE_PRIVATE)

    fun load(): List<Prefix> {
        val raw = prefs.getString(KEY_LIST, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                Prefix(o.getString("id"), o.getString("name"), o.getString("text"))
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun save(list: List<Prefix>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("name", it.name).put("text", it.text))
        }
        prefs.edit().putString(KEY_LIST, arr.toString()).apply()
    }

    fun defaultId(): String? = prefs.getString(KEY_DEFAULT, null)

    fun setDefaultId(id: String?) {
        prefs.edit().apply {
            if (id == null) remove(KEY_DEFAULT) else putString(KEY_DEFAULT, id)
        }.apply()
    }

    fun aiId(): String? = prefs.getString(KEY_AI, null)

    fun setAiId(id: String) {
        prefs.edit().putString(KEY_AI, id).apply()
    }

    private companion object {
        const val KEY_LIST = "list"
        const val KEY_DEFAULT = "default_id"
        const val KEY_AI = "ai_id"
    }
}
