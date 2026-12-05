package com.mbgsom.led

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class WledViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("mbg", Context.MODE_PRIVATE)
    private val binder = WifiBinder(app)
    private val api = WledApi { binder.network }

    private val _state = MutableStateFlow(
        UiState(
            host = prefs.getString("host", "4.3.2.1") ?: "4.3.2.1",
            bundledFw = runCatching {
                app.assets.open("firmware_version.txt").bufferedReader().use { it.readText().trim() }
            }.getOrDefault(""),
            appVersion = AppUpdater.currentVersion(app),
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _levels = MutableStateFlow(AudioLevels(false, 0f, emptyList()))
    val levels: StateFlow<AudioLevels> = _levels.asStateFlow()

    private val pending = mutableMapOf<String, Job>()
    private var lastSend = 0L
    private var lastScan = 0L

    init {
        api.host = _state.value.host
        binder.start()
        viewModelScope.launch {
            while (isActive) {
                checkAppUpdateNow()
                delay(if (_state.value.appLatest.isBlank()) 30_000L else 5 * 60_000L)
            }
        }
        viewModelScope.launch {
            while (isActive) {
                if (_state.value.updating) {
                    delay(1000)
                    continue
                }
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

    // ---------------- leitura ----------------

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            fullRefresh()
        }
    }

    private suspend fun fullRefresh() {
        try {
            val info = Parse.info(api.info())
            val st = api.state()
            val effects = Parse.effects(api.effects())
            val scenes = runCatching { Parse.scenes(api.scenes()) }.getOrDefault(emptyList())
            val cfg = runCatching { Parse.config(api.config()) }.getOrNull()
            _state.update {
                it.copy(
                    connected = true,
                    busy = false,
                    error = null,
                    info = info,
                    on = st.optBoolean("on", false),
                    bri = st.optInt("bri", 128),
                    zones = Parse.zones(st),
                panelSupported = st.optJSONArray("zones")?.optJSONObject(0)?.has("mw") == true,
                myColorsSupported = st.optJSONArray("zones")?.optJSONObject(0)?.has("mc") == true,
                    effects = effects,
                    scenes = scenes,
                    config = cfg,
                )
            }
        } catch (e: Exception) {
            _state.update {
                it.copy(connected = false, busy = false, error = "Sem conexão com ${it.host}")
            }
        }
    }

    private suspend fun lightRefresh() {
        if (pending.values.any { it.isActive }) return
        if (System.currentTimeMillis() - lastSend < 2500) return
        try {
            val st = api.state()
            if (pending.values.any { it.isActive }) return
            applyState(st)
        } catch (e: Exception) {
            _state.update { it.copy(connected = false, error = "Sem conexão com ${it.host}") }
        }
    }

    private fun applyState(st: JSONObject) {
        _state.update {
            it.copy(
                connected = true,
                on = st.optBoolean("on", it.on),
                bri = st.optInt("bri", it.bri),
                zones = Parse.zones(st),
                panelSupported = st.optJSONArray("zones")?.optJSONObject(0)?.has("mw") == true,
                myColorsSupported = st.optJSONArray("zones")?.optJSONObject(0)?.has("mc") == true,
            )
        }
    }

    /** Medidor do microfone (a tela de Som chama isso em loop). */
    suspend fun pollAudio() {
        if (!_state.value.connected) return
        runCatching { Parse.audio(api.audio()) }.getOrNull()?.let { _levels.value = it }
    }

    // ---------------- envio ----------------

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

    private fun zone(id: Int): Zone? = _state.value.zones.find { it.id == id }

    private fun changeZone(
        id: Int,
        key: String,
        delayMs: Long,
        local: (Zone) -> Zone,
        json: JSONObject.() -> Unit,
    ) {
        _state.update { s -> s.copy(zones = s.zones.map { if (it.id == id) local(it) else it }) }
        send("z$id-$key", delayMs) {
            val o = JSONObject().put("id", id)
            o.json()
            JSONObject().put("zones", JSONArray().put(o))
        }
    }

    fun setPower(on: Boolean) {
        _state.update { it.copy(on = on) }
        send("power") { JSONObject().put("on", on) }
    }

    fun setBri(v: Int) {
        _state.update { it.copy(bri = v) }
        send("bri", 50) { JSONObject().put("bri", v) }
    }

    fun zoneOn(id: Int, on: Boolean) =
        changeZone(id, "on", 0, { it.copy(on = on) }) { put("on", on) }

    fun zoneBri(id: Int, v: Int) =
        changeZone(id, "bri", 50, { it.copy(bri = v) }) { put("bri", v) }

    fun zoneFx(id: Int, fx: Int) =
        changeZone(id, "fx", 0, { it.copy(fx = fx) }) { put("fx", fx) }

    fun zoneSpeed(id: Int, v: Int) =
        changeZone(id, "sx", 50, { it.copy(sx = v) }) { put("sx", v) }

    fun zoneIntensity(id: Int, v: Int) =
        changeZone(id, "ix", 50, { it.copy(ix = v) }) { put("ix", v) }

    fun zoneReverse(id: Int, v: Boolean) =
        changeZone(id, "rev", 0, { it.copy(rev = v) }) { put("rev", v) }

    fun zoneMirror(id: Int, v: Boolean) =
        changeZone(id, "mi", 0, { it.copy(mi = v) }) { put("mi", v) }

    fun zonePanel(id: Int, cols: Int) =
        changeZone(id, "mw", 0, { it.copy(mw = cols) }) { put("mw", cols) }

    fun zoneMyColors(id: Int, v: Boolean) =
        changeZone(id, "mc", 0, { it.copy(mc = v) }) { put("mc", v) }

    fun zoneSnake(id: Int, v: Boolean) =
        changeZone(id, "ms", 0, { it.copy(ms = v) }) { put("ms", v) }

    fun zoneColor(id: Int, slot: Int, color: Int) {
        changeZone(id, "col", 50, { z ->
            z.copy(colors = z.colors.toMutableList().also { it[slot] = color })
        }) {
            val z = zone(id)
            if (z != null) put("col", Parse.zoneJson(z).getJSONArray("col"))
        }
    }

    // ---------------- zonas: criar / mudar / apagar ----------------

    /** Manda a lista inteira de zonas (ids viram a posição na lista). */
    private fun replaceZones(list: List<Zone>, okMsg: String? = null) {
        viewModelScope.launch {
            val sorted = list.filter { it.count > 0 }.sortedBy { it.start }
            val arr = JSONArray()
            sorted.forEachIndexed { i, z -> arr.put(Parse.zoneJson(z, i)) }
            try {
                lastSend = System.currentTimeMillis()
                val st = api.sendState(JSONObject().put("replace", arr))
                applyState(st)
                if (okMsg != null) _state.update { it.copy(message = okMsg) }
            } catch (e: Exception) {
                _state.update { it.copy(message = "Não consegui atualizar as zonas") }
            }
        }
    }

    /**
     * Tira de cima da faixa [start, stop) as outras zonas: some se ficar coberta,
     * é cortada se encostar, e vira duas se a faixa nova cair no meio dela.
     */
    private fun withoutOverlap(others: List<Zone>, start: Int, stop: Int): List<Zone> {
        val out = mutableListOf<Zone>()
        for (z in others) {
            if (z.stop <= start || z.start >= stop) {
                out.add(z)
                continue
            }
            if (z.start < start) out.add(z.copy(stop = start))
            if (z.stop > stop) out.add(z.copy(id = -1, start = stop, name = if (z.start < start) "${z.name} 2" else z.name))
        }
        return out
    }

    private fun newZone(name: String, start: Int, stop: Int) = Zone(
        id = -1, name = name, start = start, stop = stop, on = true, bri = 255,
        colors = listOf(
            android.graphics.Color.rgb(255, 0, 0),
            android.graphics.Color.rgb(0, 255, 0),
            android.graphics.Color.rgb(0, 0, 255),
        ),
        fx = 0, sx = 128, ix = 128, rev = false, mi = false,
    )

    fun addZone(name: String, start: Int, stop: Int) {
        val s = _state.value
        val max = s.info?.maxZones ?: 12
        val list = withoutOverlap(s.zones, start, stop) + newZone(name, start, stop)
        if (list.size > max) {
            _state.update { it.copy(message = "Limite de $max zonas") }
            return
        }
        replaceZones(list, "Zona \"$name\" criada")
    }

    fun zoneSetup(id: Int, name: String, start: Int, stop: Int) {
        val s = _state.value
        val me = s.zones.find { it.id == id } ?: return
        val others = s.zones.filter { it.id != id }
        val list = withoutOverlap(others, start, stop) + me.copy(name = name, start = start, stop = stop)
        if (list.size > (s.info?.maxZones ?: 12)) {
            _state.update { it.copy(message = "Limite de zonas atingido") }
            return
        }
        replaceZones(list)
    }

    fun deleteZone(id: Int) {
        replaceZones(_state.value.zones.filter { it.id != id })
    }

    fun splitEqual(n: Int) {
        val s = _state.value
        val total = s.info?.ledCount ?: 0
        if (total <= 0 || n < 1) return
        val count = minOf(n, total, s.info?.maxZones ?: 12)
        val base = s.zones.firstOrNull()
        val list = (0 until count).map { i ->
            val st = i * total / count
            val en = (i + 1) * total / count
            (base?.copy(id = -1, start = st, stop = en, name = "Zona ${i + 1}") ?: newZone("Zona ${i + 1}", st, en))
        }
        replaceZones(list, "Fita dividida em $count zonas")
    }

    // ---------------- cenas ----------------

    private fun scenesCall(json: JSONObject, okMsg: String?, reloadState: Boolean = false) {
        viewModelScope.launch {
            try {
                val list = Parse.scenes(api.sendScenes(json))
                _state.update { it.copy(scenes = list, message = okMsg ?: it.message) }
                if (reloadState) applyState(api.state())
            } catch (e: Exception) {
                _state.update { it.copy(message = "Não consegui falar com o controlador") }
            }
        }
    }

    fun applyScene(id: Int) = scenesCall(JSONObject().put("action", "apply").put("id", id), null, true)

    fun saveScene(name: String) =
        scenesCall(JSONObject().put("action", "save").put("name", name), "Cena \"$name\" salva")

    fun overwriteScene(scene: Scene) = scenesCall(
        JSONObject().put("action", "save").put("id", scene.id).put("name", scene.name),
        "Cena \"${scene.name}\" atualizada",
    )

    fun deleteScene(id: Int) = scenesCall(JSONObject().put("action", "delete").put("id", id), null)

    // ---------------- configurações ----------------

    private fun sendConfig(json: JSONObject, okMsg: String) {
        viewModelScope.launch {
            try {
                val r = api.sendConfig(json)
                val reboot = r.optBoolean("reboot", false)
                _state.update {
                    it.copy(message = if (reboot) "$okMsg — controlador reiniciando…" else okMsg)
                }
                if (reboot) {
                    _state.update { it.copy(connected = false) }
                    delay(4000)
                }
                fullRefresh()
            } catch (e: Exception) {
                _state.update { it.copy(message = "Não consegui salvar") }
            }
        }
    }

    fun saveAudioLevels(gain: Int, squelch: Int, agc: Boolean) {
        val a = _state.value.config?.audio ?: return
        sendConfig(
            JSONObject().put("audio", Parse.audioJson(a.copy(gain = gain, squelch = squelch, agc = agc))),
            "Ajustes do microfone salvos",
        )
    }

    fun saveMicHardware(a: AudioCfg) =
        sendConfig(JSONObject().put("audio", Parse.audioJson(a)), "Microfone configurado")

    fun saveHardware(h: HwCfg) =
        sendConfig(JSONObject().put("hw", Parse.hwJson(h)), "Configuração da fita salva")

    fun saveWifi(w: WifiCfg) =
        sendConfig(JSONObject().put("wifi", Parse.wifiJson(w)), "Wi-Fi salvo")

    fun factoryReset() {
        viewModelScope.launch {
            try {
                api.factoryReset()
                _state.update { it.copy(connected = false, message = "Controlador voltando ao padrão…") }
            } catch (e: Exception) {
                _state.update { it.copy(message = "Não consegui resetar") }
            }
        }
    }

    // ---------------- atualização do app ----------------

    private var lastAppCheck = 0L

    private suspend fun checkAppUpdateNow(): String? {
        lastAppCheck = System.currentTimeMillis()
        val v = AppUpdater.latestVersion(getApplication())
        if (v != null) _state.update { it.copy(appLatest = v) }
        return v
    }

    /** Chamado quando o app volta pra frente da tela. */
    fun checkAppUpdate() {
        if (System.currentTimeMillis() - lastAppCheck < 10_000L) return
        viewModelScope.launch { checkAppUpdateNow() }
    }

    /** Botão "Procurar atualização" na tela Config. */
    fun checkAppUpdateManual() {
        viewModelScope.launch {
            val v = checkAppUpdateNow()
            val s = _state.value
            _state.update {
                it.copy(
                    message = when {
                        v == null -> "Sem internet pra procurar. Use dados móveis ou o Wi-Fi de casa."
                        s.appUpdateAvailable -> "App novo disponível: $v"
                        else -> "O app já está na versão mais nova (${s.appVersion})"
                    }
                )
            }
        }
    }

    fun updateApp() {
        val ctx = getApplication<Application>()
        if (_state.value.appDownloading) return
        if (!AppUpdater.canInstall(ctx)) {
            _state.update { it.copy(message = "Permita \"Instalar apps desconhecidos\" e toque em Atualizar de novo") }
            AppUpdater.openInstallPermission(ctx)
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(appDownloading = true, appProgress = 0f) }
            try {
                val f = AppUpdater.download(ctx) { p -> _state.update { it.copy(appProgress = p) } }
                _state.update { it.copy(appDownloading = false) }
                AppUpdater.install(ctx, f)
            } catch (e: Exception) {
                _state.update { it.copy(appDownloading = false, message = "Não consegui baixar. Precisa de internet (dados móveis ou Wi-Fi de casa).") }
            }
        }
    }

    // ---------------- atualização do firmware ----------------

    fun updateFirmware() {
        if (_state.value.updating) return
        viewModelScope.launch {
            val data = withContext(Dispatchers.IO) {
                runCatching { getApplication<Application>().assets.open("firmware.bin").use { it.readBytes() } }.getOrNull()
            }
            if (data == null) {
                _state.update { it.copy(message = "Esse app não tem firmware embutido") }
                return@launch
            }
            _state.update { it.copy(updating = true, updateProgress = 0f) }
            val target = _state.value.bundledFw
            var ok = false
            var why = ""
            for (attempt in 1..3) {
                var sent = 0f
                try {
                    ok = api.uploadFirmware(data) { p -> sent = p; _state.update { it.copy(updateProgress = p) } }
                    if (!ok) why = "o controlador recusou o arquivo"
                } catch (e: Exception) {
                    why = when (e) {
                        is java.net.SocketTimeoutException -> "o controlador não respondeu"
                        is java.net.ConnectException -> "não conectou"
                        else -> "a conexão caiu"
                    }
                }
                // Mesmo sem resposta, se o arquivo foi todo enviado o controlador pode já ter instalado.
                // Confere a versão depois que ele reiniciar.
                if (!ok && sent >= 0.99f && target.isNotBlank()) {
                    _state.update { it.copy(message = "Arquivo enviado. Conferindo se o controlador reiniciou…") }
                    ok = waitForVersion(target, 35_000L)
                }
                if (ok) break
                if (attempt < 3) {
                    _state.update { it.copy(updateProgress = 0f, message = "Falhou ($why). Tentando de novo… ($attempt/3)") }
                    delay(4000)
                }
            }
            _state.update {
                it.copy(
                    updating = false,
                    connected = if (ok) false else it.connected,
                    message = if (ok) "Firmware atualizado! Reiniciando o controlador…" else "A atualização falhou ($why). Conecte o celular direto na rede MBG-Som-LED, troque o IP para 4.3.2.1 e tente de novo.",
                )
            }
            if (ok) {
                delay(5000)
                fullRefresh()
            }
        }
    }

    private suspend fun waitForVersion(target: String, timeoutMs: Long): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            delay(2500)
            val fw = runCatching { Parse.info(api.info()).fw }.getOrNull()
            if (fw == target) return true
        }
        return false
    }

    // ---------------- conexão ----------------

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
            _state.update { it.copy(message = "Não achei o controlador nessa rede Wi-Fi") }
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
