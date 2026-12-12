package com.mbgsom.wallpapers

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Wallpapers salvos com o ♥. */
object Favorites {
    private const val KEY = "favorites"

    fun all(p: SharedPreferences): List<Wall> {
        val arr = runCatching { JSONArray(p.getString(KEY, "[]")) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            Wall(
                o.optString("id"), o.optString("thumb"), o.optString("full"),
                o.optInt("w"), o.optInt("h"), o.optLong("size"), 0, o.optInt("mode"),
            )
        }
    }

    fun isFav(p: SharedPreferences, id: String) = all(p).any { it.id == id }

    /** Liga/desliga o favorito. Devolve o novo estado. */
    fun toggle(p: SharedPreferences, w: Wall): Boolean {
        val list = all(p).toMutableList()
        val had = list.removeAll { it.id == w.id }
        if (!had) list.add(0, w)
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("thumb", it.thumb).put("full", it.full)
                .put("w", it.width).put("h", it.height).put("size", it.fileSize).put("mode", it.mode))
        }
        p.edit().putString(KEY, arr.toString()).apply()
        return !had
    }
}
