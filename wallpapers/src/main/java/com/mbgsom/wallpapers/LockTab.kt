package com.mbgsom.wallpapers

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Aumenta quando o app volta para a frente (para reconferir permissões). */
object ResumeTick {
    val tick = mutableIntStateOf(0)
}

private val LMuted = Color(0xFF9A9AA8)
private val LAccent = Color(0xFFFF7A59)

private fun openSettings(ctx: Context, action: String) {
    runCatching {
        ctx.startActivity(Intent(action, Uri.parse("package:${ctx.packageName}")))
    }.onFailure {
        runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LockTab(tilt: TiltSensor) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs.of(ctx) }

    var style by remember { mutableStateOf(ClockStyle.load(prefs)) }
    fun update(s: ClockStyle) {
        style = s
        s.save(prefs)
    }

    var enabled by remember { mutableStateOf(Prefs.lockOn(prefs)) }
    var link by remember { mutableStateOf(Prefs.link(prefs)) }

    val tick = ResumeTick.tick.intValue
    var permTick by remember { mutableIntStateOf(0) }
    val overlayOk = remember(tick, permTick) { Settings.canDrawOverlays(ctx) }
    val batteryOk = remember(tick, permTick) {
        ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true
    }
    val notifOk = remember(tick, permTick) {
        Build.VERSION.SDK_INT < 33 ||
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permTick++ }

    // prévia
    val dm = ctx.resources.displayMetrics
    val aspect = dm.widthPixels.toFloat() / dm.heightPixels.coerceAtLeast(1)
    val previewWidth = 200.dp
    val scale = previewWidth.value / LocalConfiguration.current.screenWidthDp.coerceAtLeast(1)
    val pw = (dm.widthPixels * scale).toInt().coerceAtLeast(1)
    val ph = (pw / aspect).toInt().coerceAtLeast(1)

    var scene by remember { mutableStateOf<Scene?>(null) }
    var colors by remember { mutableStateOf<WallColors?>(null) }
    var hasImage by remember { mutableStateOf(true) }
    LaunchedEffect(link, tick) {
        val f = Photos.lockSource(ctx)
        hasImage = f.exists()
        withContext(Dispatchers.Default) {
            colors = WallColors.from(f)
            scene = runCatching { Photos.loadScene(f, pw, ph, Prefs.intensity(prefs)) }.getOrNull()
        }
    }
    var fx by remember { mutableFloatStateOf(0f) }
    var fy by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { }
            fx += (tilt.x - fx) * 0.16f
            fy += (tilt.y - fy) * 0.16f
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(16.dp))
        Text("Tela de bloqueio", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White,
            modifier = Modifier.fillMaxWidth())
        Text("Parallax + relógio do seu jeito", fontSize = 13.sp, color = LMuted, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))

        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Ativar tela de bloqueio MBG", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text("Aparece quando você apaga a tela. A digital/PIN da Samsung continua valendo.",
                        fontSize = 12.sp, color = LMuted)
                }
                Switch(checked = enabled, onCheckedChange = {
                    enabled = it
                    prefs.edit().putBoolean(Prefs.LOCK_ON, it).apply()
                    if (it && !notifOk && Build.VERSION.SDK_INT >= 33) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    LockService.sync(ctx)
                })
            }
            if (enabled) {
                Spacer(Modifier.height(8.dp))
                PermRow("Mostrar sobre outros apps (obrigatório)", overlayOk) {
                    openSettings(ctx, Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                }
                PermRow("Bateria sem restrição (a Samsung não fecha o app)", batteryOk) {
                    openSettings(ctx, Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                }
                if (Build.VERSION.SDK_INT >= 33) {
                    PermRow("Notificação discreta (mantém ativo)", notifOk) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = { LockActivity.show(ctx) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Testar agora")
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        LockContent(
            scene = scene,
            style = style,
            colors = colors,
            fx = fx,
            fy = fy,
            scale = scale,
            battery = LockActivity.battery(ctx),
            showHint = true,
            modifier = Modifier
                .width(previewWidth)
                .aspectRatio(aspect)
                .clip(RoundedCornerShape(26.dp))
                .border(BorderStroke(3.dp, Color(0xFF2A2A34)), RoundedCornerShape(26.dp)),
        )
        if (!hasImage) {
            Text("Escolha um wallpaper na aba Wallpapers", fontSize = 12.sp, color = LMuted,
                modifier = Modifier.padding(top = 6.dp))
        }

        Spacer(Modifier.height(16.dp))
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Mesmo wallpaper da tela inicial", color = Color.White)
                    Text(
                        if (link) "Trocou na tela inicial, troca aqui também."
                        else "Usa o wallpaper aplicado com \"Bloqueio\". O relógio se ajusta à imagem.",
                        fontSize = 12.sp, color = LMuted,
                    )
                }
                Switch(checked = link, onCheckedChange = {
                    link = it
                    prefs.edit().putBoolean(Prefs.LINK, it).apply()
                })
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("Relógio", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp))
        Panel {
            Label("Fonte")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CLOCK_FONTS.forEachIndexed { i, f ->
                    FilterChip(
                        selected = style.font == i,
                        onClick = { update(style.copy(font = i)) },
                        label = { Text(f.label, fontFamily = f.family, fontWeight = f.weight, fontSize = 15.sp) },
                    )
                }
            }

            Label("Tamanho: ${style.size.toInt()}")
            Slider(value = style.size, onValueChange = { update(style.copy(size = it)) }, valueRange = 48f..180f)

            Label("Cor")
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = style.autoColor,
                    onClick = { update(style.copy(autoColor = true)) },
                    label = { Text("Automática") },
                )
                val options = listOf(0xFFFFFFFF.toInt(), 0xFF141414.toInt()) + (colors?.swatches ?: emptyList())
                options.distinct().forEach { c ->
                    ColorDot(c, selected = !style.autoColor && style.color == c) {
                        update(style.copy(autoColor = false, color = c))
                    }
                }
            }
            Text("As bolinhas coloridas são tiradas do wallpaper.", fontSize = 11.sp, color = LMuted)

            Label("Posição na tela")
            Slider(value = style.posY, onValueChange = { update(style.copy(posY = it)) }, valueRange = 0f..1f)

            Label("Alinhamento")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Esquerda", "Centro", "Direita").forEachIndexed { i, l ->
                    FilterChip(selected = style.align == i, onClick = { update(style.copy(align = i)) }, label = { Text(l) })
                }
            }

            Label("Profundidade do relógio (parallax): ${(style.depth * 100).toInt()}%")
            Slider(value = style.depth, onValueChange = { update(style.copy(depth = it)) }, valueRange = 0f..1.5f)

            Toggle("24 horas", style.h24) { update(style.copy(h24 = it)) }
            Toggle("Horas em cima dos minutos", style.stacked) { update(style.copy(stacked = it)) }
            Toggle("Mostrar segundos", style.seconds) { update(style.copy(seconds = it)) }
            Toggle("Mostrar data", style.showDate) { update(style.copy(showDate = it)) }
            Toggle("Mostrar bateria", style.showBattery) { update(style.copy(showBattery = it)) }
            Toggle("Sombra no texto", style.shadow) { update(style.copy(shadow = it)) }

            TextButton(onClick = { update(ClockStyle()) }) { Text("Restaurar padrão", color = LAccent) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Panel(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF15151C)),
        shape = RoundedCornerShape(18.dp),
    ) { Column(Modifier.padding(16.dp)) { content() } }
}

@Composable
private fun Label(text: String) {
    Text(text, color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
}

@Composable
private fun Toggle(text: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(vertical = 2.dp),
    ) {
        Text(text, color = Color.White, modifier = Modifier.weight(1f))
        Switch(checked = value, onCheckedChange = onChange)
    }
}

@Composable
private fun PermRow(text: String, ok: Boolean, onFix: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
    ) {
        Text(if (ok) "✓" else "!", color = if (ok) Color(0xFF5BE38C) else Color(0xFFFFB74D),
            fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp))
        Text(text, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
        if (!ok) TextButton(onClick = onFix) { Text("Permitir", color = LAccent) }
    }
}

@Composable
private fun ColorDot(color: Int, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(Color(color))
            .border(BorderStroke(if (selected) 3.dp else 1.dp, if (selected) LAccent else Color(0x55FFFFFF)), CircleShape)
            .clickable(onClick = onClick),
    )
}
