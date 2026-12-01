package com.mbgsom.led.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mbgsom.led.UiState
import com.mbgsom.led.WledViewModel
import com.mbgsom.led.Zone

@Composable
fun ZonesScreen(s: UiState, vm: WledViewModel, onEdit: (Int) -> Unit) {
    var showAdd by remember { mutableStateOf(false) }
    var showSplit by remember { mutableStateOf(false) }
    val total = s.info?.ledCount ?: 0

    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { showAdd = true }, modifier = Modifier.weight(1f)) {
                    Text("+ Nova zona")
                }
                OutlinedButton(onClick = { showSplit = true }, modifier = Modifier.weight(1f)) {
                    Text("Dividir fita")
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Fita com $total LEDs. Toque numa zona pra configurar. " +
                        "Trecho escuro na barra = LEDs fora de qualquer zona (apagados).",
                    style = MaterialTheme.typography.bodySmall,
                )
                StripMap(s.zones, total)
            }
        }
        items(s.zones, key = { it.id }) { z ->
            ZoneCard(
                z = z,
                fxName = s.effects.getOrNull(z.fx) ?: "Efeito ${z.fx}",
                isAudio = z.fx in s.audioFx,
                onToggle = { vm.zoneOn(z.id, it) },
                onClick = { onEdit(z.id) },
            )
        }
    }

    if (showAdd) {
        val nextStart = (s.zones.maxOfOrNull { it.stop } ?: 0).coerceAtMost(total)
        RangeDialog(
            title = "Nova zona",
            initialName = "Zona ${s.zones.size + 1}",
            initialFrom = if (nextStart < total) nextStart + 1 else 1,
            initialTo = total,
            total = total,
            onConfirm = { name, start, stop -> vm.addZone(name, start, stop) },
            onDismiss = { showAdd = false },
        )
    }
    if (showSplit) {
        TextInputDialog(
            title = "Dividir a fita em partes iguais",
            label = "Quantas zonas?",
            initial = "4",
            confirm = "Dividir",
            onConfirm = { txt -> txt.toIntOrNull()?.let { vm.splitEqual(it) } },
            onDismiss = { showSplit = false },
        )
    }
}

/** Barra mostrando onde cada zona fica na fita. */
@Composable
private fun StripMap(zones: List<Zone>, total: Int) {
    if (total <= 0) return
    val parts = mutableListOf<Pair<Int, Color>>()
    var pos = 0
    zones.sortedBy { it.start }.forEach { z ->
        val st = z.start.coerceIn(pos, total)
        val en = z.stop.coerceIn(st, total)
        if (st > pos) parts.add((st - pos) to Color(0xFF2A2A33))
        if (en > st) parts.add((en - st) to if (z.on) Color(z.colors[0]) else Color(0xFF55555F))
        pos = maxOf(pos, en)
    }
    if (pos < total) parts.add((total - pos) to Color(0xFF2A2A33))
    Row(
        Modifier
            .fillMaxWidth()
            .height(14.dp)
            .clip(RoundedCornerShape(7.dp))
    ) {
        parts.forEach { (len, c) ->
            Box(
                Modifier
                    .weight(len.toFloat())
                    .fillMaxHeight()
                    .background(c)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ZoneCard(
    z: Zone,
    fxName: String,
    isAudio: Boolean,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                z.colors.forEach { c ->
                    Box(
                        Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color(c))
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(z.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    "LEDs ${z.start + 1}–${z.stop} • $fxName${if (isAudio) " ♪" else ""}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(checked = z.on, onCheckedChange = onToggle)
        }
    }
}

/** Diálogo de nome + faixa. O usuário vê LEDs começando em 1; convertemos pro WLED. */
@Composable
fun RangeDialog(
    title: String,
    initialName: String,
    initialFrom: Int,
    initialTo: Int,
    total: Int,
    onConfirm: (name: String, start: Int, stop: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var from by remember { mutableStateOf(initialFrom.toString()) }
    var to by remember { mutableStateOf(initialTo.toString()) }
    val f = from.toIntOrNull()
    val t = to.toIntOrNull()
    val valid = name.isNotBlank() && f != null && t != null && f >= 1 && t >= f &&
        (total <= 0 || t <= total)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Nome (ex.: Porta-malas)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = from, onValueChange = { from = it.filter(Char::isDigit) },
                        label = { Text("Do LED") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = to, onValueChange = { to = it.filter(Char::isDigit) },
                        label = { Text("Até o LED") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                if (total > 0) {
                    Text("A fita vai do LED 1 ao $total.", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    if (f != null && t != null) onConfirm(name.trim(), f - 1, t)
                    onDismiss()
                },
            ) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
