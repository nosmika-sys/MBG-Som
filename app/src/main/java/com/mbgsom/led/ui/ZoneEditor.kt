package com.mbgsom.led.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.mbgsom.led.EffectMeta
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
    var showRange by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val meta = s.effect(z.fx)
    val fxName = meta?.name ?: "Efeito ${z.fx}"
    val nColors = meta?.colors ?: 3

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
                    Text(if (meta?.audio == true) "$fxName  ♪" else fxName)
                }
                val sxLabel = meta?.sxLabel ?: "Velocidade"
                val ixLabel = meta?.ixLabel ?: "Intensidade"
                if (sxLabel != "—") LabeledSlider(sxLabel, z.sx) { vm.zoneSpeed(z.id, it) }
                if (ixLabel != "—") LabeledSlider(ixLabel, z.ix) { vm.zoneIntensity(z.id, it) }
                if (meta?.audio == true) {
                    Text(
                        "Efeito de música: reage ao microfone do controlador.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            Section("Cores") {
                // efeitos de cor fixa (arco-íris, fogo, polícia...) também podem usar as cores da zona
                val shown = if (nColors == 0) (if (z.mc && s.myColorsSupported) 3 else 0) else nColors
                if (nColors == 0) {
                    if (s.myColorsSupported) {
                        SwitchRow("Usar minhas cores (no lugar das cores do efeito)", z.mc) { vm.zoneMyColors(z.id, it) }
                    } else {
                        Text(
                            "Para trocar as cores desse efeito, atualize o controlador (faixa no topo ou Config).",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                if (shown > 0) {
                    val labels = listOf("Cor 1", "Cor 2", "Cor 3").take(shown)
                    val active = if (slot >= shown) 0 else slot
                    if (shown > 1) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            labels.forEachIndexed { i, label ->
                                FilterChip(
                                    selected = active == i,
                                    onClick = { slot = i },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }
                    ColorPicker(
                        key = "${z.id}-$active",
                        color = z.colors.getOrElse(active) { android.graphics.Color.BLACK },
                        onChange = { vm.zoneColor(z.id, active, it) },
                    )
                }
            }

            Section("Brilho da zona") {
                LabeledSlider("Brilho", z.bri, 0..255) { vm.zoneBri(z.id, it) }
            }

            Section("Opções") {
                SwitchRow("Inverter direção", z.rev) { vm.zoneReverse(z.id, it) }
                SwitchRow("Espelhar (efeito sai do meio)", z.mi) { vm.zoneMirror(z.id, it) }
            }

            Section("Painel (matriz)") {
              if (!s.panelSupported) {
                Text(
                    "O controlador está com o firmware ${s.info?.fw ?: ""}, que não tem o modo Painel. " +
                        "Atualize o controlador (faixa no topo ou Config) para usar.",
                    style = MaterialTheme.typography.bodyMedium,
                )
              } else {
                val maxCols = minOf(64, maxOf(1, z.count))
                SwitchRow("É um painel (várias tiras lado a lado)", z.mw > 0) { on ->
                    vm.zonePanel(z.id, if (on) minOf(6, maxCols) else 0)
                }
                if (z.mw > 0) {
                    if (maxCols > 1) {
                        LabeledSlider("Colunas (tiras)", z.mw.coerceIn(1, maxCols), 1..maxCols, showPercent = false) {
                            vm.zonePanel(z.id, it)
                        }
                    }
                    val rows = z.count / z.mw
                    val sobra = z.count - rows * z.mw
                    Text("Grade: ${z.mw} colunas × $rows LEDs" + if (sobra > 0) " ($sobra LEDs sobrando ficam apagados)" else "")
                    SwitchRow("Ligação em zigue-zague (DO no fim de uma tira vai pro DIN da próxima no mesmo lado)", z.ms) {
                        vm.zoneSnake(z.id, it)
                    }
                    Text(
                        "Use os efeitos da categoria \"Painel\". A primeira tira (onde entra o sinal) é a coluna da esquerda e o 1º LED fica embaixo.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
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
        EffectPickerDialog(
            effects = s.effects,
            current = z.fx,
            onPick = { vm.zoneFx(z.id, it) },
            onDismiss = { showFx = false },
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

// Escolha de efeito separada por categoria (abas) + busca
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EffectPickerDialog(
    effects: List<EffectMeta>,
    current: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val categories = remember(effects) { listOf("Todos") + effects.map { it.category }.distinct() }
    val startCat = effects.find { it.id == current }?.category ?: "Todos"
    var cat by remember { mutableStateOf(startCat) }
    var query by remember { mutableStateOf("") }
    val filtered = effects.filter {
        (query.isBlank() || it.name.contains(query, ignoreCase = true)) &&
            (query.isNotBlank() || cat == "Todos" || it.category == cat)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } },
        title = { Text("Escolher efeito") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Buscar em todos") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 6.dp),
                ) {
                    categories.forEach { c ->
                        val n = if (c == "Todos") effects.size else effects.count { it.category == c }
                        FilterChip(
                            selected = cat == c && query.isBlank(),
                            onClick = { cat = c; query = "" },
                            label = { Text("$c ($n)") },
                        )
                    }
                }
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(filtered, key = { it.id }) { e ->
                        val selected = e.id == current
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onPick(e.id)
                                    onDismiss()
                                }
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                        ) {
                            Text(
                                text = if (e.audio) "${e.name}  ♪" else e.name,
                                color = if (selected) MaterialTheme.colorScheme.primary else Color.Unspecified,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.weight(1f),
                            )
                            if (cat == "Todos" || query.isNotBlank()) {
                                Text(e.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                            }
                        }
                    }
                }
            }
        },
    )
}
