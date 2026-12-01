package com.mbgsom.led

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class WledViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("mbg", Context.MODE_PRIVATE)
    private val binder = WifiBinder(app)
    private val api = WledApi { binder.network }

    private val _state = MutableStateFlow(
        UiState(host = prefs.getString("host", "4.3.2.1") ?: "4.3.2.1")
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val pending = mutableMapOf<String, Job>()
    private var lastSend = 0L
    private var lastScan = 0L

    init {
        api.host = _state.value.host
        binder.start()
        viewModelScope.launch {
            while (isActive) {
                if (!_state.value.connected) {
                    fullRefresh()
                    if (!_state.value.connected && !_state.value.scanning &&
                        System.currentTimeMillis() - lastScan > 20000
                    ) {
                        scanNow()
                    }
                } else {
                    lightRefresh()
                }
                delay(if (_state.value.connected) 8000L else 3000L)
            }
        }
    }

    override fun onCleared() {
        binder.stop()
        super.onCleared()
    }

    // ---------- leitura ----------

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            fullRefresh()
        }
    }

    private suspend fun fullRefresh() {
        try {
            val all = api.all()
            val st = all.getJSONObject("state")
            val info = Parse.info(all.getJSONObject("info"))
            val effects = Parse.names(all.optJSONArray("effects"))
            val palettes = Parse.names(all.optJSONArray("palettes"))
            val (audioFx, hiddenFx) = Parse.fxFlags(runCatching { api.fxdata() }.getOrNull())
            val scenes = runCatching { Parse.scenes(api.presets()) }.getOrDefault(emptyList())
            val audio = runCatching { Parse.audio(api.cfg()) }.getOrNull()
            _state.update {
                it.copy(
                    connected = true,
                    busy = false,
                    error = null,
                    on = st.optBoolean("on", false),
                    bri = st.optInt("bri", 128),
                    zones = Parse.zones(st),
                    info = info,
                    effects = effects,
                    palettes = palettes,
                    audioFx = audioFx,
                    hiddenFx = hiddenFx,
                    scenes = scenes,
                    audio = audio,
                )
            }
        } catch (e: Exception) {
            _state.update {
                it.copy(connected = false, busy = false, error = "Sem conexão com ${it.host}")
            }
        }
    }

    /** Atualiza só o estado, sem atropelar o que o usuário está mexendo. */
    private suspend fun lightRefresh() {
        if (pending.values.any { it.isActive }) return
        if (System.currentTimeMillis() - lastSend < 2500) return
        try {
            val st = api.state()
            if (pending.values.any { it.isActive }) return
            _state.update {
                it.copy(
                    connected = true,
                    on = st.optBoolean("on", it.on),
                    bri = st.optInt("bri", it.bri),
                    zones = Parse.zones(st),
                )
            }
        } catch (e: Exception) {
            _state.update { it.copy(connected = false, error = "Sem conexão com ${it.host}") }
        }
    }

    private suspend fun reloadScenes() {
        val scenes = runCatching { Parse.scenes(api.presets()) }.getOrNull() ?: return
        _state.update { it.copy(scenes = scenes) }
    }

    // ---------- envio ----------

    private fun send(key: String, delayMs: Long = 0L, build: () -> JSONObject) {
        pending[key]?.cancel()
        pending[key] = viewModelScope.launch {
            if (delayMs > 0) delay(delayMs)
            lastSend = System.currentTimeMillis()
            try {
                api.sendState(build())
            } catch (e: Exception) {
                _state.update { it.copy(message = "Não consegui enviar pro controlador") }
            }
        }
    }

    private fun seg(id: Int, block: JSONObject.() -> Unit): JSONObject {
        val s = JSONObject().put("id", id)
        s.block()
        return JSONObject().put("seg", JSONArray().put(s))
    }

    private fun zone(id: Int): Zone? = _state.value.zones.find { it.id == id }

    private fun changeZone(
        id: Int,
        key: String,
        delayMs: Long,
        local: (Zone) -> Zone,
        json: JSONObject.() -> Unit,
    ) {
        _state.update { s -> s.copy(zones = s.zones.map { if (it.id == id) local(it) else it }) }
        send("z$id-$key", delayMs) { seg(id, json) }
    }

    fun setPower(on: Boolean) {
        _state.update { it.copy(on = on) }
        send("power") { JSONObject().put("on", on) }
    }

    fun setBri(v: Int) {
        _state.update { it.copy(bri = v) }
        send("bri", 60) { JSONObject().put("bri", v).put("on", true) }
    }

    fun zoneOn(id: Int, on: Boolean) =
        changeZone(id, "on", 0, { it.copy(on = on) }) { put("on", on) }

    fun zoneBri(id: Int, v: Int) =
        changeZone(id, "bri", 60, { it.copy(bri = v) }) { put("bri", v) }

    fun zoneFx(id: Int, fx: Int) =
        changeZone(id, "fx", 0, { it.copy(fx = fx) }) { put("fx", fx) }

    fun zoneSpeed(id: Int, v: Int) =
        changeZone(id, "sx", 60, { it.copy(sx = v) }) { put("sx", v) }

    fun zoneIntensity(id: Int, v: Int) =
        changeZone(id, "ix", 60, { it.copy(ix = v) }) { put("ix", v) }

    fun zonePalette(id: Int, pal: Int) =
        changeZone(id, "pal", 0, { it.copy(pal = pal) }) { put("pal", pal) }

    fun zoneReverse(id: Int, v: Boolean) =
        changeZone(id, "rev", 0, { it.copy(rev = v) }) { put("rev", v) }

    fun zoneMirror(id: Int, v: Boolean) =
        changeZone(id, "mi", 0, { it.copy(mi = v) }) { put("mi", v) }

    fun zoneColor(id: Int, slot: Int, color: Int) {
        changeZone(id, "col", 60, { z ->
            z.copy(colors = z.colors.toMutableList().also { it[slot] = color })
        }) {
            val cols = JSONArray()
            (zone(id)?.colors ?: listOf(color, 0, 0)).forEach { c ->
                cols.put(
                    JSONArray()
                        .put(android.graphics.Color.red(c))
                        .put(android.graphics.Color.green(c))
                        .put(android.graphics.Color.blue(c))
                )
            }
            put("col", cols)
        }
    }

    /**
     * Ajusta as outras zonas pra não ficarem por cima da faixa [start, stop):
     * zona coberta inteira some, zona que encosta é cortada, e zona que fica dos
     * dois lados vira duas (a parte da direita ganha um id novo com os mesmos ajustes).
     */
    private fun fixOverlaps(
        start: Int,
        stop: Int,
        excludeId: Int,
        freeIds: MutableList<Int>,
    ): List<JSONObject> {
        val out = mutableListOf<JSONObject>()
        for (z in _state.value.zones) {
            if (z.id == excludeId) continue
            if (z.stop <= start || z.start >= stop) continue // não encosta
            val keepLeft = z.start < start
            val keepRight = z.stop > stop
            when {
                !keepLeft && !keepRight ->
                    out.add(JSONObject().put("id", z.id).put("stop", 0))
                keepLeft && !keepRight ->
                    out.add(JSONObject().put("id", z.id).put("start", z.start).put("stop", start))
                !keepLeft && keepRight ->
                    out.add(JSONObject().put("id", z.id).put("start", stop).put("stop", z.stop))
                else -> {
                    out.add(JSONObject().put("id", z.id).put("start", z.start).put("stop", start))
                    val rightId = freeIds.removeFirstOrNull()
                    if (rightId != null) out.add(copyOf(z, rightId, stop, z.stop, "${z.name} 2"))
                }
            }
        }
        return out
    }

    private fun copyOf(z: Zone, id: Int, start: Int, stop: Int, name: String): JSONObject {
        val cols = JSONArray()
        z.colors.forEach { c ->
            cols.put(
                JSONArray().put(android.graphics.Color.red(c))
                    .put(android.graphics.Color.green(c))
                    .put(android.graphics.Color.blue(c))
            )
        }
        return JSONObject().put("id", id).put("start", start).put("stop", stop).put("n", name)
            .put("on", z.on).put("bri", z.bri).put("fx", z.fx).put("sx", z.sx).put("ix", z.ix)
            .put("pal", z.pal).put("rev", z.rev).put("mi", z.mi).put("col", cols)
    }

    private fun freeIds(): MutableList<Int> {
        val s = _state.value
        val used = s.zones.map { it.id }.toSet()
        return (0 until (s.info?.maxSeg ?: 16)).filter { it !in used }.toMutableList()
    }

    /** Nome e tamanho. start inclusivo, stop exclusivo. */
    fun zoneSetup(id: Int, name: String, start: Int, stop: Int) {
        viewModelScope.launch {
            val free = freeIds()
            val arr = JSONArray()
            fixOverlaps(start, stop, id, free).forEach { arr.put(it) }
            arr.put(JSONObject().put("id", id).put("n", name).put("start", start).put("stop", stop))
            try {
                lastSend = System.currentTimeMillis()
                api.sendState(JSONObject().put("seg", arr))
                delay(400)
                fullRefresh()
            } catch (e: Exception) {
                _state.update { it.copy(message = "Não consegui mudar a zona") }
            }
        }
    }

    fun addZone(name: String, start: Int, stop: Int) {
        viewModelScope.launch {
            val max = _state.value.info?.maxSeg ?: 16
            val free = freeIds()
            val newId = free.removeFirstOrNull()
            if (newId == null) {
                _state.update { it.copy(message = "Limite de $max zonas atingido") }
                return@launch
            }
            val arr = JSONArray()
            fixOverlaps(start, stop, -1, free).forEach { arr.put(it) }
            arr.put(
                JSONObject().put("id", newId).put("start", start).put("stop", stop)
                    .put("n", name).put("on", true).put("bri", 255)
            )
            try {
                lastSend = System.currentTimeMillis()
                api.sendState(JSONObject().put("seg", arr))
                delay(400)
                fullRefresh()
                _state.update { it.copy(message = "Zona \"$name\" criada") }
            } catch (e: Exception) {
                _state.update { it.copy(message = "Não consegui criar a zona") }
            }
        }
    }

    fun deleteZone(id: Int) {
        viewModelScope.launch {
            try {
                api.sendState(seg(id) { put("stop", 0) })
                delay(300)
                fullRefresh()
            } catch (e: Exception) {
                _state.update { it.copy(message = "Não consegui apagar a zona") }
            }
        }
    }

    /** Divide a fita inteira em N zonas iguais (apaga as outras). */
    fun splitEqual(n: Int) {
        viewModelScope.launch {
            val s = _state.value
            val total = s.info?.ledCount ?: 0
            if (total <= 0 || n < 1) return@launch
            val count = n.coerceAtMost(minOf(total, s.info?.maxSeg ?: 16))
            val arr = JSONArray()
            for (i in 0 until count) {
                arr.put(
                    JSONObject()
                        .put("id", i)
                        .put("start", i * total / count)
                        .put("stop", (i + 1) * total / count)
                        .put("n", "Zona ${i + 1}")
                        .put("on", true)
                )
            }
            s.zones.filter { it.id >= count }.forEach {
                arr.put(JSONObject().put("id", it.id).put("stop", 0))
            }
            try {
                api.sendState(JSONObject().put("seg", arr))
                delay(300)
                fullRefresh()
                _state.update { it.copy(message = "Fita dividida em $count zonas") }
            } catch (e: Exception) {
                _state.update { it.copy(message = "Não consegui dividir a fita") }
            }
        }
    }

    // ---------- cenas (presets do WLED) ----------

    fun applyScene(id: Int) {
        viewModelScope.launch {
            try {
                api.sendState(JSONObject().put("ps", id))
                delay(400)
                fullRefresh()
            } catch (e: Exception) {
                _state.update { it.copy(message = "Não consegui aplicar a cena") }
            }
        }
    }

    fun saveScene(name: String) {
        viewModelScope.launch {
            val used = _state.value.scenes.map { it.id }.toSet()
            val id = (1..250).firstOrNull { it !in used } ?: return@launch
            try {
                api.sendState(
                    JSONObject().put("psave", id).put("n", name).put("ib", true).put("sb", true)
                )
                delay(700)
                reloadScenes()
                _state.update { it.copy(message = "Cena \"$name\" salva") }
            } catch (e: Exception) {
                _state.update { it.copy(message = "Não consegui salvar a cena") }
            }
        }
    }

    fun overwriteScene(scene: Scene) {
        viewModelScope.launch {
            try {
                api.sendState(
                    JSONObject().put("psave", scene.id).put("n", scene.name)
                        .put("ib", true).put("sb", true)
                )
                delay(700)
                reloadScenes()
                _state.update { it.copy(message = "Cena \"${scene.name}\" atualizada") }
            } catch (e: Exception) {
                _state.update { it.copy(message = "Não consegui salvar a cena") }
            }
        }
    }

    fun deleteScene(id: Int) {
        viewModelScope.launch {
            try {
                api.sendState(JSONObject().put("pdel", id))
                delay(500)
                reloadScenes()
            } catch (e: Exception) {
                _state.update { it.copy(message = "Não consegui apagar a cena") }
            }
        }
    }

    // ---------- microfone ----------

    fun saveAudio(a: AudioSettings) {
        viewModelScope.launch {
            try {
                // Lê a config inteira do microfone e devolve completa (só muda o necessário),
                // pra não resetar os pinos do microfone.
                val cfg = api.cfg()
                val ar = cfg.optJSONObject("um")?.optJSONObject("AudioReactive")
                if (ar == null) {
                    _state.update { it.copy(message = "Esse firmware não tem o módulo de som") }
                    return@launch
                }
                ar.put("enabled", a.enabled)
                val conf = ar.optJSONObject("config") ?: JSONObject().also { ar.put("config", it) }
                conf.put("gain", a.gain)
                conf.put("squelch", a.squelch)
                conf.put("AGC", a.agc)
                api.sendCfg(JSONObject().put("um", JSONObject().put("AudioReactive", ar)))
                _state.update { it.copy(audio = a, message = "Ajustes do microfone salvos") }
            } catch (e: Exception) {
                _state.update { it.copy(message = "Não consegui salvar os ajustes do microfone") }
            }
        }
    }

    // ---------- conexão ----------

    fun scan() {
        viewModelScope.launch { scanNow(manual = true) }
    }

    private suspend fun scanNow(manual: Boolean = false) {
        if (_state.value.scanning) return
        lastScan = System.currentTimeMillis()
        _state.update { it.copy(scanning = true) }
        val found = runCatching { Discovery.find(binder.localIpv4(), binder.network) }.getOrNull()
        _state.update { it.copy(scanning = false) }
        if (found != null) {
            if (found != _state.value.host) {
                prefs.edit().putString("host", found).apply()
                api.host = found
                _state.update { it.copy(host = found, message = "Controlador encontrado em $found") }
            }
            fullRefresh()
        } else if (manual) {
            _state.update { it.copy(message = "Não achei nenhum WLED nessa rede Wi-Fi") }
        }
    }

    fun setHost(host: String) {
        val h = host.trim().removePrefix("http://").removeSuffix("/")
        if (h.isBlank()) return
        prefs.edit().putString("host", h).apply()
        api.host = h
        _state.update { it.copy(host = h, connected = false, busy = true) }
        viewModelScope.launch { fullRefresh() }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }
}
