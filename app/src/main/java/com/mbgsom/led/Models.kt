package com.mbgsom.led

import org.json.JSONArray
import org.json.JSONObject

/** Uma zona = um segmento do WLED. start inclusivo, stop exclusivo (igual ao WLED). */
data class Zone(
    val id: Int,
    val name: String,
    val start: Int,
    val stop: Int,
    val on: Boolean,
    val bri: Int,
    val colors: List<Int>,
    val fx: Int,
    val sx: Int,
    val ix: Int,
    val pal: Int,
    val rev: Boolean,
    val mi: Boolean,
)

data class DeviceInfo(
    val name: String,
    val version: String,
    val ledCount: Int,
    val maxSeg: Int,
)

data class Scene(val id: Int, val name: String)

data class AudioSettings(
    val enabled: Boolean,
    val gain: Int,
    val squelch: Int,
    val agc: Int,
)

data class UiState(
    val host: String = "4.3.2.1",
    val connected: Boolean = false,
    val busy: Boolean = false,
    val scanning: Boolean = false,
    val error: String? = null,
    val on: Boolean = false,
    val bri: Int = 128,
    val zones: List<Zone> = emptyList(),
    val info: DeviceInfo? = null,
    val effects: List<String> = emptyList(),
    val palettes: List<String> = emptyList(),
    val audioFx: Set<Int> = emptySet(),
    val hiddenFx: Set<Int> = emptySet(),
    val scenes: List<Scene> = emptyList(),
    val audio: AudioSettings? = null,
    val message: String? = null,
)

object Parse {

    private fun color(arr: JSONArray?): Int {
        if (arr == null || arr.length() < 3) return android.graphics.Color.BLACK
        return android.graphics.Color.rgb(arr.optInt(0), arr.optInt(1), arr.optInt(2))
    }

    fun zones(state: JSONObject): List<Zone> {
        val segs = state.optJSONArray("seg") ?: return emptyList()
        val list = mutableListOf<Zone>()
        for (i in 0 until segs.length()) {
            val s = segs.optJSONObject(i) ?: continue
            val stop = s.optInt("stop", 0)
            if (stop <= 0) continue
            val id = s.optInt("id", i)
            val colArr = s.optJSONArray("col")
            val cols = (0 until 3).map { idx -> color(colArr?.optJSONArray(idx)) }
            val rawName = s.optString("n", "")
            list.add(
                Zone(
                    id = id,
                    name = if (rawName.isBlank()) "Zona ${id + 1}" else rawName,
                    start = s.optInt("start", 0),
                    stop = stop,
                    on = s.optBoolean("on", true),
                    bri = s.optInt("bri", 255),
                    colors = cols,
                    fx = s.optInt("fx", 0),
                    sx = s.optInt("sx", 128),
                    ix = s.optInt("ix", 128),
                    pal = s.optInt("pal", 0),
                    rev = s.optBoolean("rev", false),
                    mi = s.optBoolean("mi", false),
                )
            )
        }
        return list
    }

    fun names(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { arr.optString(it, "") }
    }

    fun info(info: JSONObject): DeviceInfo {
        val leds = info.optJSONObject("leds")
        return DeviceInfo(
            name = info.optString("name", "WLED"),
            version = info.optString("ver", "?"),
            ledCount = leds?.optInt("count", 0) ?: 0,
            maxSeg = leds?.optInt("maxseg", 16) ?: 16,
        )
    }

    /**
     * /json/fxdata: cada efeito tem "sliders;cores;paleta;flags;...".
     * Flags: '1' = 1D, '2' = 2D, 'v' = reage ao volume, 'f' = reage a frequências.
     * Retorna (efeitos de música, efeitos só-2D que não servem pra fita).
     */
    fun fxFlags(fxdata: JSONArray?): Pair<Set<Int>, Set<Int>> {
        if (fxdata == null) return emptySet<Int>() to emptySet<Int>()
        val audio = mutableSetOf<Int>()
        val only2d = mutableSetOf<Int>()
        for (i in 0 until fxdata.length()) {
            val parts = fxdata.optString(i, "").split(";")
            if (parts.size >= 4) {
                val flags = parts[3]
                if (flags.contains('v') || flags.contains('f')) audio.add(i)
                if (flags.contains('2') && !flags.contains('1')) only2d.add(i)
            }
        }
        return audio to only2d
    }

    fun scenes(presets: JSONObject): List<Scene> {
        val out = mutableListOf<Scene>()
        val keys = presets.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val id = k.toIntOrNull() ?: continue
            if (id == 0) continue
            val p = presets.optJSONObject(k) ?: continue
            val n = p.optString("n", "")
            out.add(Scene(id, if (n.isBlank()) "Cena $id" else n))
        }
        return out.sortedBy { it.id }
    }

    fun audio(cfg: JSONObject): AudioSettings? {
        val ar = cfg.optJSONObject("um")?.optJSONObject("AudioReactive") ?: return null
        val conf = ar.optJSONObject("config")
        return AudioSettings(
            enabled = ar.optBoolean("enabled", false),
            gain = conf?.optInt("gain", 60) ?: 60,
            squelch = conf?.optInt("squelch", 10) ?: 10,
            agc = conf?.optInt("AGC", 0) ?: 0,
        )
    }
}
