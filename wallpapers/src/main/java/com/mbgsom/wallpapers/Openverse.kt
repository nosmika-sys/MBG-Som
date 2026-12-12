package com.mbgsom.wallpapers

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder

/** Openverse: milhões de imagens de uso livre (Flickr, museus, Wikimedia e outros). */
object Openverse {
    suspend fun list(term: String, page: Int, only4k: Boolean, portraitOnly: Boolean): List<Wall> = withContext(Dispatchers.IO) {
        val q = term.ifBlank { "landscape wallpaper" }
        val url = "https://api.openverse.org/v1/images/?q=" + URLEncoder.encode(q, "UTF-8") +
            "&page=" + page + "&page_size=40&size=large&mature=false" +
            if (portraitOnly) "&aspect_ratio=tall" else ""
        val c = Wallhaven.open(url)
        val txt = c.inputStream.bufferedReader().use { it.readText() }
        c.disconnect()
        val arr = JSONObject(txt).optJSONArray("results") ?: return@withContext emptyList()
        val minH = if (only4k) 3840 else 3088
        val out = ArrayList<Wall>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optBoolean("mature")) continue
            val w = o.optInt("width")
            val h = o.optInt("height")
            if (h < minH) continue
            if (portraitOnly && h <= w) continue
            val full = o.optString("url")
            if (full.isBlank()) continue
            out += Wall(
                id = "o_" + o.optString("id"),
                thumb = o.optString("thumbnail").ifBlank { full },
                full = full,
                width = w,
                height = h,
                fileSize = o.optLong("filesize", 0L),
                favorites = 0,
            )
        }
        out
    }
}
