package com.mbgsom.led.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mbgsom.led.UiState
import com.mbgsom.led.WledViewModel
import com.mbgsom.led.Zone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZoneEditor(z: Zone, s: UiState, vm: WledViewModel, onBack: () -> Unit) {
    var slot by remember { mutableIntStateOf(0) }
    var showFx by remember { mutableStateOf(false) }
    var showPal by remember { mutableStateOf(false) }
    var showRange by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val fxName = s.effects.getOrNull(z.fx) ?: "Efeito ${z.fx}"
    val palName = s.palettes.getOrNull(z.pal) ?: "Paleta ${z.pal}"

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(z.name) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar")
                    }
                },
                actions = {
                    Switch(checked = z.on, onCheckedChange = { vm.zoneOn(z.id, it) })
                    Spacer(Modifier.width(12.dp))
                },
            )
        },
    ) { pad ->
        Column(
            modifier = Modifier
                .padding(pad)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Section("Efeito") {
                OutlinedButton(onClick = { showFx = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (z.fx in s.audioFx) "$fxName  ♪" else fxName)
                }
                LabeledSlider("Velocidade", z.sx) { vm.zoneSpeed(z.id, it) }
                LabeledSlider("Intensidade", z.ix) { vm.zoneIntensity(z.id, it) }
                Text("Paleta de cores", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { showPal = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(palName)
                }
            }

            Section("Cores") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Principal", "Fundo", "Detalhe").forEachIndexed { i, label ->
                        FilterChip(
                            selected = slot == i,
                            onClick = { slot = i },
                            label = { Text(label) },
                        )
                    }
                }
                ColorPicker(
                    key = "${z.id}-$slot",
                    color = z.colors.getOrElse(slot) { android.graphics.Color.BLACK },
                    onChange = { vm.zoneColor(z.id, slot, it) },
                )
                Text(
                    "Muitos efeitos usam a cor principal; alguns usam as três. " +
                        "A paleta \"Default\" segue as cores daqui.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            Section("Brilho da zona") {
                LabeledSlider("Brilho", z.bri, 0..255) { vm.zoneBri(z.id, it) }
            }

            Section("Opções") {
                SwitchRow("Inverter direção", z.rev) { vm.zoneReverse(z.id, it) }
                SwitchRow("Espelhar (efeito sai do meio)", z.mi) { vm.zoneMirror(z.id, it) }
            }

            Section("Nome e tamanho") {
                Text("LEDs ${z.start + 1} a ${z.stop} (${z.stop - z.start} LEDs)")
                OutlinedButton(onClick = { showRange = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Renomear / mudar tamanho")
                }
            }

            OutlinedButton(
                onClick = { confirmDelete = true },
                enabled = s.zones.size > 1,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (s.zones.size > 1) "Apagar zona" else "Não dá pra apagar a única zona")
            }
            Spacer(Modifier.padding(8.dp))
        }
    }

    if (showFx) {
        val items = s.effects.mapIndexedNotNull { i, n ->
            if (i in s.hiddenFx || n.isBlank() || n == "RSVD" || n == "-") null else i to n
        }.sortedWith(compareBy<Pair<Int, String>>({ it.first != 0 }, { it.second.lowercase() }))
        PickerDialog(
            title = "Escolher efeito",
            items = items,
            current = z.fx,
            marked = s.audioFx,
            markLabel = "Só efeitos de música ♪",
            onPick = { vm.zoneFx(z.id, it) },
            onDismiss = { showFx = false },
        )
    }
    if (showPal) {
        val items = s.palettes.mapIndexedNotNull { i, n -> if (n.isBlank()) null else i to n }
        PickerDialog(
            title = "Escolher paleta",
            items = items,
            current = z.pal,
            onPick = { vm.zonePalette(z.id, it) },
            onDismiss = { showPal = false },
        )
    }
    if (showRange) {
        RangeDialog(
            title = "Editar zona",
            initialName = z.name,
            initialFrom = z.start + 1,
            initialTo = z.stop,
            total = s.info?.ledCount ?: 0,
            onConfirm = { name, start, stop -> vm.zoneSetup(z.id, name, start, stop) },
            onDismiss = { showRange = false },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Apagar \"${z.name}\"?",
            text = "Os LEDs dessa zona ficam apagados até você criar outra zona neles.",
            onConfirm = {
                vm.deleteZone(z.id)
                onBack()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}
