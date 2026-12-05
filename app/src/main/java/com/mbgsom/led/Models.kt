package com.mbgsom.led

import org.json.JSONArray
import org.json.JSONObject

/** Uma zona da fita. start inclusivo, stop exclusivo. */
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
    val rev: Boolean,
    val mi: Boolean,
    val mw: Int = 0,
    val ms: Boolean = true,
    val mc: Boolean = false,
) {
    val count: Int get() = stop - start
}

data class EffectMeta(
    val id: Int,
    val name: String,
    val audio: Boolean,
    val colors: Int,
    val sxLabel: String,
    val ixLabel: String,
    val category: String,
)

data class DeviceInfo(
    val name: String,
    val fw: String,
    val ledCount: Int,
    val maxZones: Int,
    val mic: Boolean,
    val staIp: String,
)

data class Scene(val id: Int, val name: String)

data class HwCfg(
    val leds: Int,
    val dataPin: Int,
    val order: Int,
    val relayPin: Int,
    val relayHigh: Boolean,
    val mAPerLed: Int,
    val maxmA: Int,
)

data class AudioCfg(
    val type: Int,
    val pinData: Int,
    val pinClk: Int,
    val pinWs: Int,
    val channel: Int,
    val gain: Int,
    val squelch: Int,
    val agc: Boolean,
)

data class WifiCfg(
    val apName: String,
    val apPass: String,
    val staSsid: String,
    val staPass: String,
)

data class FullConfig(val hw: HwCfg, val audio: AudioCfg, val wifi: WifiCfg)

data class AudioLevels(val mic: Boolean, val vol: Float, val bands: List<Float>)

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
    val effects: List<EffectMeta> = emptyList(),
    val scenes: List<Scene> = emptyList(),
    val config: FullConfig? = null,
    val message: String? = null,
    val updating: Boolean = false,
    val updateProgress: Float = 0f,
    val bundledFw: String = "",
    val appVersion: String = "",
    val appLatest: String = "",
    val appDownloading: Boolean = false,
    val appProgress: Float = 0f,
    val panelSupported: Boolean = true,
    val myColorsSupported: Boolean = true,
) {
    val appUpdateAvailable: Boolean
        get() = appLatest.isNotBlank() && AppUpdater.build(appLatest) > AppUpdater.build(appVersion)
    val fwUpdateAvailable: Boolean
        get() = connected && !updating && bundledFw.isNotBlank() && info != null &&
            info.fw != bundledFw && AppUpdater.build(bundledFw) >= AppUpdater.build(info.fw)
    val audioFx: Set<Int> get() = effects.filter { it.audio }.map { it.id }.toSet()
    fun effect(id: Int): EffectMeta? = effects.find { it.id == id }
}

object Parse {

    private fun color(arr: JSONArray?): Int {
        if (arr == null || arr.length() < 3) return android.graphics.Color.BLACK
        return android.graphics.Color.rgb(arr.optInt(0), arr.optInt(1), arr.optInt(2))
    }

    fun zones(state: JSONObject): List<Zone> {
        val arr = state.optJSONArray("zones") ?: return emptyList()
        val list = mutableListOf<Zone>()
        for (i in 0 until arr.length()) {
            val z = arr.optJSONObject(i) ?: continue
            val id = z.optInt("id", i)
            val start = z.optInt("start", 0)
            val count = z.optInt("count", 0)
            val colArr = z.optJSONArray("col")
            val name = z.optString("n", "")
            list.add(
                Zone(
                    id = id,
                    name = if (name.isBlank()) "Zona ${id + 1}" else name,
                    start = start,
                    stop = start + count,
                    on = z.optBoolean("on", true),
                    bri = z.optInt("bri", 255),
                    colors = (0 until 3).map { color(colArr?.optJSONArray(it)) },
                    fx = z.optInt("fx", 0),
                    sx = z.optInt("sx", 128),
                    ix = z.optInt("ix", 128),
                    rev = z.optBoolean("rev", false),
                    mi = z.optBoolean("mi", false),
                    mw = z.optInt("mw", 0),
                    ms = z.optBoolean("ms", true),
                    mc = z.optBoolean("mc", false),
                )
            )
        }
        return list
    }

    fun zoneJson(z: Zone, id: Int = z.id): JSONObject {
        val cols = JSONArray()
        z.colors.forEach { c ->
            cols.put(
                JSONArray().put(android.graphics.Color.red(c))
                    .put(android.graphics.Color.green(c))
                    .put(android.graphics.Color.blue(c))
            )
        }
        return JSONObject()
            .put("id", id)
            .put("n", z.name)
            .put("start", z.start)
            .put("count", z.count)
            .put("fx", z.fx)
            .put("sx", z.sx)
            .put("ix", z.ix)
            .put("bri", z.bri)
            .put("on", z.on)
            .put("rev", z.rev)
            .put("mi", z.mi)
            .put("mw", z.mw)
            .put("ms", z.ms)
            .put("mc", z.mc)
            .put("col", cols)
    }

    fun effects(arr: JSONArray): List<EffectMeta> = (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        EffectMeta(
            id = o.optInt("id", i),
            name = o.optString("name", "Efeito $i"),
            audio = o.optBoolean("audio", false),
            colors = o.optInt("colors", 1),
            sxLabel = o.optString("sx", "Velocidade"),
            ixLabel = o.optString("ix", "Intensidade"),
            category = o.optString("cat", "").ifBlank { if (o.optBoolean("audio", false)) "Música" else "Outros" },
        )
    }

    fun info(o: JSONObject) = DeviceInfo(
        name = o.optString("name", "MBG Som LED"),
        fw = o.optString("fw", "?"),
        ledCount = o.optInt("leds", 0),
        maxZones = o.optInt("maxZones", 12),
        mic = o.optBoolean("mic", false),
        staIp = o.optString("staIp", ""),
    )

    fun scenes(arr: JSONArray): List<Scene> = (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        Scene(o.optInt("id"), o.optString("name", "Cena"))
    }.sortedBy { it.id }

    fun config(o: JSONObject): FullConfig {
        val h = o.optJSONObject("hw") ?: JSONObject()
        val a = o.optJSONObject("audio") ?: JSONObject()
        val w = o.optJSONObject("wifi") ?: JSONObject()
        return FullConfig(
            hw = HwCfg(
                leds = h.optInt("leds", 60),
                dataPin = h.optInt("dataPin", 16),
                order = h.optInt("order", 0),
                relayPin = h.optInt("relayPin", 12),
                relayHigh = h.optBoolean("relayHigh", true),
                mAPerLed = h.optInt("mAPerLed", 15),
                maxmA = h.optInt("maxmA", 4000),
            ),
            audio = AudioCfg(
                type = a.optInt("type", 1),
                pinData = a.optInt("pinData", 32),
                pinClk = a.optInt("pinClk", 15),
                pinWs = a.optInt("pinWs", -1),
                channel = a.optInt("channel", 0),
                gain = a.optInt("gain", 40),
                squelch = a.optInt("squelch", 10),
                agc = a.optBoolean("agc", true),
            ),
            wifi = WifiCfg(
                apName = w.optString("apName", "MBG-Som-LED"),
                apPass = w.optString("apPass", ""),
                staSsid = w.optString("staSsid", ""),
                staPass = w.optString("staPass", ""),
            ),
        )
    }

    fun audio(o: JSONObject): AudioLevels {
        val b = o.optJSONArray("bands")
        val bands = if (b == null) emptyList() else (0 until b.length()).map { b.optDouble(it, 0.0).toFloat() }
        return AudioLevels(o.optBoolean("mic", false), o.optDouble("vol", 0.0).toFloat(), bands)
    }

    fun hwJson(h: HwCfg) = JSONObject()
        .put("leds", h.leds).put("dataPin", h.dataPin).put("order", h.order)
        .put("relayPin", h.relayPin).put("relayHigh", h.relayHigh)
        .put("mAPerLed", h.mAPerLed).put("maxmA", h.maxmA)

    fun audioJson(a: AudioCfg) = JSONObject()
        .put("type", a.type).put("pinData", a.pinData).put("pinClk", a.pinClk).put("pinWs", a.pinWs)
        .put("channel", a.channel).put("gain", a.gain).put("squelch", a.squelch).put("agc", a.agc)

    fun wifiJson(w: WifiCfg) = JSONObject()
        .put("apName", w.apName).put("apPass", w.apPass)
        .put("staSsid", w.staSsid).put("staPass", w.staPass)
}
