package com.mbgsom.led.ui

import android.content.Intent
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
import com.mbgsom.led.AudioSettings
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

// ---------------- Som (microfone da placa) ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundScreen(s: UiState, vm: WledViewModel) {
    val a = s.audio
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (a == null) {
            Section("Microfone") {
                Text(
                    "Não achei o módulo de som (AudioReactive) nesse firmware. " +
                        "Ele vem de fábrica nesse controlador; se sumiu, dá pra reinstalar o WLED com áudio."
                )
            }
        } else {
            AudioControls(a, vm)
        }

        Section("Como usar") {
            Text(
                "Em cada zona, escolha um efeito marcado com ♪ (ex.: Gravimeter, Freqwave, Juggles, Waterfall). " +
                    "Cada zona pode ter um efeito de música diferente, todos ouvindo o mesmo microfone."
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudioControls(a: AudioSettings, vm: WledViewModel) {
    var enabled by remember(a) { mutableStateOf(a.enabled) }
    var gain by remember(a) { mutableIntStateOf(a.gain) }
    var squelch by remember(a) { mutableIntStateOf(a.squelch) }
    var agc by remember(a) { mutableIntStateOf(a.agc) }

    Section("Microfone da placa") {
        SwitchRow("Microfone ligado", enabled) { enabled = it }
        LabeledSlider("Sensibilidade (ganho)", gain, 1..255, showPercent = false) { gain = it }
        LabeledSlider("Corte de ruído", squelch, 0..100, showPercent = false) { squelch = it }
        Text(
            "Se as luzes mexem com o som desligado (barulho do motor, vento), aumente o corte de ruído. " +
                "Se reagem pouco à música, aumente a sensibilidade.",
            style = MaterialTheme.typography.bodySmall,
        )
        Text("Ajuste automático de volume", style = MaterialTheme.typography.bodyMedium)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            listOf("Desligado", "Normal", "Vivo", "Lento").forEachIndexed { i, label ->
                FilterChip(selected = agc == i, onClick = { agc = i }, label = { Text(label) })
            }
        }
        Button(
            onClick = { vm.saveAudio(AudioSettings(enabled, gain, squelch, agc)) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Salvar ajustes do microfone") }
    }
}

// ---------------- Config ----------------

@Composable
fun SettingsScreen(s: UiState, vm: WledViewModel, openWeb: () -> Unit) {
    val ctx = LocalContext.current
    var host by remember(s.host) { mutableStateOf(s.host) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Section("Controlador") {
            if (s.connected && s.info != null) {
                Text("Nome: ${s.info.name}")
                Text("WLED versão ${s.info.version}")
                Text("LEDs configurados: ${s.info.ledCount}")
                Text("Zonas: ${s.zones.size} de no máximo ${s.info.maxSeg}")
            } else {
                Text("Desconectado.")
            }
        }

        Section("Endereço") {
            OutlinedTextField(
                value = host,
                onValueChange = { host = it },
                label = { Text("IP do controlador") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "No Wi-Fi do próprio controlador (WLED-AP) o endereço é 4.3.2.1.",
                style = MaterialTheme.typography.bodySmall,
            )
            Button(onClick = { vm.setHost(host) }, modifier = Modifier.fillMaxWidth()) {
                Text("Conectar")
            }
            OutlinedButton(
                onClick = { vm.scan() },
                enabled = !s.scanning,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (s.scanning) "Procurando…" else "Procurar automaticamente") }
            OutlinedButton(
                onClick = { ctx.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Abrir Wi-Fi do celular") }
        }

        Section("Avançado") {
            Text(
                "Quantidade de LEDs, tipo da fita, ordem das cores, limite de corrente e Wi-Fi " +
                    "ficam no painel completo do WLED.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedButton(
                onClick = openWeb,
                enabled = s.connected,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Abrir painel completo do WLED") }
            OutlinedButton(onClick = { vm.refresh() }, modifier = Modifier.fillMaxWidth()) {
                Text("Recarregar tudo")
            }
        }
    }
}
