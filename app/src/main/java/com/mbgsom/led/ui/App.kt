package com.mbgsom.led.ui

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mbgsom.led.UiState
import com.mbgsom.led.WledViewModel

@Composable
fun App(vm: WledViewModel = viewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    val snack = remember { SnackbarHostState() }

    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        vm.checkAppUpdate()
    }

    LaunchedEffect(s.message) {
        val m = s.message
        if (m != null) {
            snack.showSnackbar(m)
            vm.clearMessage()
        }
    }

    val editId = editing
    val editZone = if (editId != null) s.zones.find { it.id == editId } else null
    if (editZone != null) {
        BackHandler { editing = null }
        ZoneEditor(editZone, s, vm, onBack = { editing = null })
        return
    }

    Scaffold(
        topBar = { TopBar(s, vm) },
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0, onClick = { tab = 0 },
                    icon = { Icon(Icons.Filled.Menu, null) }, label = { Text("Zonas") },
                )
                NavigationBarItem(
                    selected = tab == 1, onClick = { tab = 1 },
                    icon = { Icon(Icons.Filled.Star, null) }, label = { Text("Cenas") },
                )
                NavigationBarItem(
                    selected = tab == 2, onClick = { tab = 2 },
                    icon = { Icon(Icons.Filled.PlayArrow, null) }, label = { Text("Som") },
                )
                NavigationBarItem(
                    selected = tab == 3, onClick = { tab = 3 },
                    icon = { Icon(Icons.Filled.Settings, null) }, label = { Text("Config") },
                )
            }
        },
    ) { pad ->
        Box(
            Modifier
                .padding(pad)
                .fillMaxSize()
        ) {
            when {
                tab == 3 -> SettingsScreen(s, vm)
                !s.connected -> ConnectionPanel(s, vm)
                tab == 0 -> ZonesScreen(s, vm, onEdit = { editing = it })
                tab == 1 -> ScenesScreen(s, vm)
                else -> SoundScreen(s, vm)
            }
        }
    }
}

@Composable
private fun TopBar(s: UiState, vm: WledViewModel) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (s.connected) Color(0xFF2DFF8A) else Color(0xFFFF4D4D))
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("MBG Som LED", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (s.connected) "Conectado • ${s.info?.ledCount ?: 0} LEDs" else "Desconectado",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(checked = s.on, enabled = s.connected, onCheckedChange = { vm.setPower(it) })
            }
            UpdateBanner(s, vm)
            if (s.updating) {
                Text("Atualizando o controlador… ${(s.updateProgress * 100).toInt()}%")
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { s.updateProgress },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                )
            } else if (s.connected) {
                LabeledSlider("Brilho geral", s.bri, 1..255) { vm.setBri(it) }
            }
        }
    }
}

@Composable
private fun ConnectionPanel(s: UiState, vm: WledViewModel) {
    val ctx = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
        Text(
            if (s.scanning) "Procurando o controlador na rede…" else "Tentando conectar em ${s.host}…",
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            "Conecte o celular na rede Wi-Fi MBG-Som-LED (senha padrão mbgsom123). " +
                "Se o Android avisar que a rede não tem internet, escolha manter conectado. " +
                "Se o controlador também estiver no Wi-Fi de casa, o app acha ele por lá.",
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
        )
        Button(
            onClick = { ctx.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Abrir Wi-Fi do celular") }
        OutlinedButton(
            onClick = { vm.scan() },
            enabled = !s.scanning,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (s.scanning) "Procurando…" else "Procurar na rede")
        }
    }
}

@Composable
private fun UpdateBanner(s: UiState, vm: WledViewModel) {
    val (text, button, action) = when {
        s.appDownloading -> Triple("Baixando app novo… ${(s.appProgress * 100).toInt()}%", null, null)
        s.appUpdateAvailable -> Triple("App novo disponível (${s.appLatest})", "Atualizar", { vm.updateApp() })
        s.fwUpdateAvailable -> Triple("Controlador desatualizado (${s.info?.fw} → ${s.bundledFw})", "Atualizar", { vm.updateFirmware() })
        else -> return
    }
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (button != null && action != null) Button(onClick = action) { Text(button) }
        }
    }
}
