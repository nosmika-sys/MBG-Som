package com.mbgsom.led.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import com.mbgsom.led.AudioCfg
import com.mbgsom.led.HwCfg
import com.mbgsom.led.WifiCfg
import android.provider.Settings
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mbgsom.led.Scene
import com.mbgsom.led.UiState
import com.mbgsom.led.WledViewModel

// ---------------- Cenas ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScenesScreen(s: UiState, vm: WledViewModel) {
    var showSave by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<Scene?>(null) }
    var toOverwrite by remember { mutableStateOf<Scene?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Button(onClick = { showSave = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Salvar o que está aceso agora como cena")
            }
        }
        item {
            Text(
                "Uma cena guarda todas as zonas (cores, efeitos, brilho e tamanhos). " +
                    "Toque pra aplicar. Ela fica salva no controlador.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (s.scenes.isEmpty()) {
            item {
                Text("Nenhuma cena salva ainda.", modifier = Modifier.padding(top = 24.dp))
            }
        }
        items(s.scenes, key = { it.id }) { sc ->
            Card(onClick = { vm.applyScene(sc.id) }, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(sc.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { toOverwrite = sc }) {
                        Icon(Icons.Filled.Refresh, "Atualizar com o que está aceso")
                    }
                    IconButton(onClick = { toDelete = sc }) {
                        Icon(Icons.Filled.Delete, "Apagar")
                    }
                }
            }
        }
    }

    if (showSave) {
        TextInputDialog(
            title = "Nova cena",
            label = "Nome (ex.: Festa, Noite, Grave)",
            onConfirm = { vm.saveScene(it) },
            onDismiss = { showSave = false },
        )
    }
    toDelete?.let { sc ->
        ConfirmDialog(
            title = "Apagar \"${sc.name}\"?",
            text = "A cena some do controlador.",
            onConfirm = { vm.deleteScene(sc.id) },
            onDismiss = { toDelete = null },
        )
    }
    toOverwrite?.let { sc ->
        ConfirmDialog(
            title = "Atualizar \"${sc.name}\"?",
            text = "A cena passa a guardar o que está aceso agora.",
            onConfirm = { vm.overwriteScene(sc) },
            onDismiss = { toOverwrite = null },
        )
    }
}

// ---------------- Som (microfone) ----------------

@Composable
fun SoundScreen(s: UiState, vm: WledViewModel) {
    val levels by vm.levels.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        while (true) {
            vm.pollAudio()
            delay(120)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Section("Microfone ao vivo") {
            if (!levels.mic && s.info?.mic != true) {
                Text(
                    "O microfone não iniciou. Confira o tipo e os pinos em Config → Microfone.",
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Text("Volume", style = MaterialTheme.typography.bodySmall)
            LinearProgressIndicator(
                progress = { levels.vol.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp),
            )
            Text("Graves → agudos", style = MaterialTheme.typography.bodySmall)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(70.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                val bands = if (levels.bands.isEmpty()) List(16) { 0f } else levels.bands
                bands.forEach { v ->
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(v.coerceIn(0.03f, 1f))
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }

        val a = s.config?.audio
        if (a != null) AudioLevelControls(a, vm)

        Section("Como usar") {
            Text(
                "Em cada zona, escolha um efeito marcado com ♪. " +
                    "Cada zona pode ter um efeito de música diferente, todos ouvindo o mesmo microfone. " +
                    "Em cada efeito, \"Sensibilidade\" ajusta o quanto aquela zona reage."
            )
        }
    }
}

@Composable
private fun AudioLevelControls(a: AudioCfg, vm: WledViewModel) {
    var gain by remember(a) { mutableIntStateOf(a.gain) }
    var squelch by remember(a) { mutableIntStateOf(a.squelch) }
    var agc by remember(a) { mutableStateOf(a.agc) }
    Section("Ajuste do microfone") {
        LabeledSlider("Sensibilidade geral", gain, 1..255, showPercent = false) { gain = it }
        LabeledSlider("Corte de ruído", squelch, 0..120, showPercent = false) { squelch = it }
        SwitchRow("Ajuste automático de volume", agc) { agc = it }
        Text(
            "Luz mexendo com o som desligado (motor, vento)? Aumente o corte de ruído. " +
                "Reagindo pouco? Aumente a sensibilidade ou ligue o ajuste automático.",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(onClick = { vm.saveAudioLevels(gain, squelch, agc) }, modifier = Modifier.fillMaxWidth()) {
            Text("Salvar")
        }
    }
}

// ---------------- Config ----------------

private val ORDERS = listOf("GRB", "RGB", "BRG", "RBG", "GBR", "BGR")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(s: UiState, vm: WledViewModel) {
    val ctx = LocalContext.current
    var host by remember(s.host) { mutableStateOf(s.host) }
    var confirmReset by remember { mutableStateOf(false) }
    var confirmUpdate by remember { mutableStateOf(false) }
    val cfg = s.config

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Section("Controlador") {
            val info = s.info
            if (s.connected && info != null) {
                Text("Firmware ${info.fw}")
                Text("LEDs: ${info.ledCount} • Zonas: ${s.zones.size} de ${info.maxZones}")
                if (info.staIp.isNotBlank()) Text("No Wi-Fi de casa: ${info.staIp}")
            } else {
                Text("Desconectado.")
            }
            if (s.bundledFw.isNotBlank()) {
                val differs = info != null && info.fw != s.bundledFw
                Text(
                    if (differs) "Versão nova disponível no app: ${s.bundledFw}" else "Firmware do app: ${s.bundledFw}",
                    style = MaterialTheme.typography.bodySmall,
                )
                Button(
                    onClick = { confirmUpdate = true },
                    enabled = s.connected && !s.updating,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (s.updating) "Atualizando… ${(s.updateProgress * 100).toInt()}%" else "Atualizar firmware do controlador") }
            }
        }

        Section("App") {
            Text("Versão do app: ${s.appVersion}")
            if (s.appUpdateAvailable) Text("Versão nova: ${s.appLatest}", style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = { if (s.appUpdateAvailable) vm.updateApp() else vm.checkAppUpdateManual() },
                enabled = !s.appDownloading,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    when {
                        s.appDownloading -> "Baixando… ${(s.appProgress * 100).toInt()}%"
                        s.appUpdateAvailable -> "Atualizar app para ${s.appLatest}"
                        else -> "Procurar atualização do app"
                    }
                )
            }
        }

        Section("Conexão") {
            OutlinedTextField(
                value = host,
                onValueChange = { host = it },
                label = { Text("IP do controlador") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "No Wi-Fi do próprio controlador o endereço é 4.3.2.1.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.setHost(host) }, modifier = Modifier.weight(1f)) { Text("Conectar") }
                OutlinedButton(
                    onClick = { vm.scan() },
                    enabled = !s.scanning,
                    modifier = Modifier.weight(1f),
                ) { Text(if (s.scanning) "Procurando…" else "Procurar") }
            }
            OutlinedButton(
                onClick = { ctx.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Abrir Wi-Fi do celular") }
        }

        if (cfg != null && s.connected) {
            StripSection(cfg.hw, vm)
            MicSection(cfg.audio, vm)
            WifiSection(cfg.wifi, vm)
            Section("Voltar ao padrão") {
                OutlinedButton(onClick = { confirmReset = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Apagar zonas, cenas e configurações")
                }
            }
        }
    }

    if (confirmReset) {
        ConfirmDialog(
            title = "Voltar ao padrão?",
            text = "Apaga zonas, cenas e configurações do controlador. O Wi-Fi volta pra MBG-Som-LED / mbgsom123.",
            onConfirm = { vm.factoryReset() },
            onDismiss = { confirmReset = false },
        )
    }
    if (confirmUpdate) {
        ConfirmDialog(
            title = "Atualizar o firmware?",
            text = "Leva menos de 1 minuto. Deixe o celular perto do controlador e não desligue nada até terminar.",
            onConfirm = { vm.updateFirmware() },
            onDismiss = { confirmUpdate = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StripSection(h: HwCfg, vm: WledViewModel) {
    var leds by remember(h) { mutableStateOf(h.leds.toString()) }
    var pin by remember(h) { mutableIntStateOf(h.dataPin) }
    var order by remember(h) { mutableIntStateOf(h.order) }
    var relay by remember(h) { mutableStateOf(h.relayPin.toString()) }
    var relayHigh by remember(h) { mutableStateOf(h.relayHigh) }
    var maxmA by remember(h) { mutableStateOf(h.maxmA.toString()) }
    var perLed by remember(h) { mutableStateOf(h.mAPerLed.toString()) }

    Section("Fita de LED") {
        NumberField("Quantidade de LEDs", leds) { leds = it }
        Text("Saída usada", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = pin == 16, onClick = { pin = 16 }, label = { Text("GPIO16 (principal)") })
            FilterChip(selected = pin == 2, onClick = { pin = 2 }, label = { Text("GPIO2") })
        }
        Text("Ordem das cores (vermelho saindo verde? troque)", style = MaterialTheme.typography.bodySmall)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            ORDERS.forEachIndexed { i, name ->
                FilterChip(selected = order == i, onClick = { order = i }, label = { Text(name) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) { NumberField("Limite total (mA)", maxmA) { maxmA = it } }
            Column(Modifier.weight(1f)) { NumberField("mA por LED", perLed) { perLed = it } }
        }
        Text(
            "Limite: uns 80% da fonte (fonte de 5 A → 4000). 0 = sem limite.",
            style = MaterialTheme.typography.bodySmall,
        )
        NumberField("Pino do relé (-1 = nenhum)", relay, allowNegative = true) { relay = it }
        SwitchRow("Relé liga com nível alto", relayHigh) { relayHigh = it }
        Text(
            "Se a fita não acender de jeito nenhum, teste relé 12 com nível alto ou 18 com nível baixo.",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(
            onClick = {
                vm.saveHardware(
                    h.copy(
                        leds = leds.toIntOrNull()?.coerceIn(1, 600) ?: h.leds,
                        dataPin = pin,
                        order = order,
                        relayPin = relay.toIntOrNull() ?: h.relayPin,
                        relayHigh = relayHigh,
                        maxmA = maxmA.toIntOrNull()?.coerceIn(0, 60000) ?: h.maxmA,
                        mAPerLed = perLed.toIntOrNull()?.coerceIn(1, 255) ?: h.mAPerLed,
                    )
                )
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Salvar fita") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MicSection(a: AudioCfg, vm: WledViewModel) {
    var type by remember(a) { mutableIntStateOf(a.type) }
    var data by remember(a) { mutableStateOf(a.pinData.toString()) }
    var clk by remember(a) { mutableStateOf(a.pinClk.toString()) }
    var ws by remember(a) { mutableStateOf(a.pinWs.toString()) }
    var channel by remember(a) { mutableIntStateOf(a.channel) }

    Section("Microfone (hardware)") {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            listOf("Desligado", "PDM", "I2S").forEachIndexed { i, n ->
                FilterChip(selected = type == i, onClick = { type = i }, label = { Text(n) })
            }
        }
        if (type != 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) { NumberField("Dados (SD)", data) { data = it } }
                Column(Modifier.weight(1f)) { NumberField(if (type == 1) "Clock" else "SCK", clk) { clk = it } }
                if (type == 2) Column(Modifier.weight(1f)) { NumberField("WS", ws, allowNegative = true) { ws = it } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = channel == 0, onClick = { channel = 0 }, label = { Text("Canal esquerdo") })
                FilterChip(selected = channel == 1, onClick = { channel = 1 }, label = { Text("Canal direito") })
            }
        }
        Text("Prontos:", style = MaterialTheme.typography.bodySmall)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            OutlinedButton(onClick = { type = 1; data = "32"; clk = "15"; ws = "-1" }) { Text("016WL-D (PDM 32/15)") }
            OutlinedButton(onClick = { type = 2; data = "26"; clk = "21"; ws = "5" }) { Text("Antigo (I2S 26/21/5)") }
        }
        Text(
            "Se o medidor da aba Som não mexer com música alta, troque o canal ou teste o outro pronto.",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(
            onClick = {
                vm.saveMicHardware(
                    a.copy(
                        type = type,
                        pinData = data.toIntOrNull() ?: a.pinData,
                        pinClk = clk.toIntOrNull() ?: a.pinClk,
                        pinWs = ws.toIntOrNull() ?: a.pinWs,
                        channel = channel,
                    )
                )
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Salvar microfone") }
    }
}

@Composable
private fun WifiSection(w: WifiCfg, vm: WledViewModel) {
    var apName by remember(w) { mutableStateOf(w.apName) }
    var apPass by remember(w) { mutableStateOf(w.apPass) }
    var staSsid by remember(w) { mutableStateOf(w.staSsid) }
    var staPass by remember(w) { mutableStateOf(w.staPass) }
    val passOk = apPass.isEmpty() || apPass.length >= 8

    Section("Wi-Fi") {
        Text("Rede do controlador (usada no carro)", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(apName, { apName = it }, label = { Text("Nome") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            apPass, { apPass = it }, label = { Text("Senha (mín. 8, vazio = aberta)") },
            singleLine = true, isError = !passOk, modifier = Modifier.fillMaxWidth(),
        )
        Text("Wi-Fi de casa (opcional, pra mexer em casa)", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(staSsid, { staSsid = it }, label = { Text("Nome da rede") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(staPass, { staPass = it }, label = { Text("Senha") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text(
            "Ao salvar, o controlador reinicia. Se mudar o nome ou a senha da rede dele, reconecte o celular.",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(
            onClick = { vm.saveWifi(WifiCfg(apName.trim(), apPass, staSsid.trim(), staPass)) },
            enabled = passOk && apName.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Salvar Wi-Fi") }
    }
}

@Composable
private fun NumberField(label: String, value: String, allowNegative: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { v ->
            val filtered = v.filterIndexed { i, ch -> ch.isDigit() || (allowNegative && ch == '-' && i == 0) }
            onChange(filtered)
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}
