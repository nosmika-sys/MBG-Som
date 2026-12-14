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
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import android.widget.Toast
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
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
        LockLink.saveClock(ctx, s)
    }
    val scope = rememberCoroutineScope()

    var enabled by remember { mutableStateOf(Prefs.lockOn(prefs)) }
    var lockType by remember { mutableIntStateOf(Prefs.lockType(prefs)) }
    var wallClock by remember { mutableStateOf(Prefs.wallClock(prefs)) }
    var mode by remember { mutableIntStateOf(Prefs.lockMode(prefs)) }
    var unlockMode by remember { mutableIntStateOf(Prefs.unlock(prefs)) }
    var fpEager by remember { mutableStateOf(Prefs.fpEager(prefs)) }
    var reload by remember { mutableIntStateOf(0) }
    var matchStatus by remember { mutableStateOf<String?>(null) }
    val homeId = remember(ResumeTick.tick.intValue, reload) { Prefs.homeId(prefs) }
    val matches = remember { mutableStateListOf<Wall>() }
    LaunchedEffect(homeId, mode) {
        matches.clear()
        if (homeId != null && mode != 0) {
            runCatching { LockLink.similar(homeId) }.getOrNull()?.let { matches.addAll(it.take(15)) }
        }
    }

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
    val previewWidth = 250.dp
    val scale = previewWidth.value / LocalConfiguration.current.screenWidthDp.coerceAtLeast(1)
    val pw = (dm.widthPixels * scale).toInt().coerceAtLeast(1)
    val ph = (pw / aspect).toInt().coerceAtLeast(1)

    var scene by remember { mutableStateOf<Scene?>(null) }
    var colors by remember { mutableStateOf<WallColors?>(null) }
    var hasImage by remember { mutableStateOf(true) }
    LaunchedEffect(mode, tick, reload) {
        val f = Photos.lockSource(ctx)
        hasImage = f.exists()
        withContext(Dispatchers.Default) {
            colors = WallColors.from(f)
            scene = runCatching { Photos.loadScene(f, pw, ph, Prefs.intensity(prefs), Prefs.layers(prefs), Prefs.blurBg(prefs), depthAmt = Prefs.depthAmt(prefs)) }.getOrNull()
        }
    }
    var fx by remember { mutableFloatStateOf(0f) }
    var fy by remember { mutableFloatStateOf(0f) }
    var demoStart by remember { mutableLongStateOf(0L) }
    val spring = remember { Spring2D() }
    var fpY by remember { mutableFloatStateOf(Prefs.fpY(prefs)) }
    LaunchedEffect(Unit) {
        while (true) {
            val now = withFrameNanos { it }
            val (tx, ty) = demoTarget(demoStart) ?: (tilt.x to tilt.y)
            spring.step(tx, ty, now)
            fx = spring.x
            fy = spring.y
        }
    }
    // o wallpaper MBG está mesmo no bloqueio da Samsung? (Android 14+)
    val mbgOnLock: Boolean? = remember(tick) {
        if (Build.VERSION.SDK_INT < 34) null else runCatching {
            val wm = android.app.WallpaperManager.getInstance(ctx)
            val info = android.app.WallpaperManager::class.java
                .getMethod("getWallpaperInfo", Int::class.javaPrimitiveType)
                .invoke(wm, android.app.WallpaperManager.FLAG_LOCK) as android.app.WallpaperInfo?
            info?.packageName == ctx.packageName
        }.getOrNull()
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

        Spacer(Modifier.height(16.dp))
        LockContent(
            scene = scene,
            style = style,
            colors = colors,
            fx = fx,
            fy = fy,
            scale = scale,
            battery = if (lockType == 1) LockActivity.battery(ctx) else null,
            showHint = lockType == 1,
            hint = when (unlockMode) { 3 -> "Encoste na digital para desbloquear"; 1 -> "Toque duas vezes para desbloquear"; 2 -> "Toque para desbloquear"; else -> "Arraste para cima para desbloquear" },
            fingerprintY = if (lockType == 1 && unlockMode == 3) fpY else null,
            showClock = lockType == 1 || wallClock,
            rot3d = Prefs.rot3d(prefs),
            modifier = Modifier
                .width(previewWidth)
                .aspectRatio(aspect)
                .clip(RoundedCornerShape(26.dp))
                .border(BorderStroke(3.dp, Color(0xFF2A2A34)), RoundedCornerShape(26.dp))
                .pointerInput(Unit) {
                    // edição direta: arrastar move o relógio, dois dedos mudam o tamanho
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val newAlign = when {
                            centroid.x < w * 0.33f -> 0
                            centroid.x > w * 0.67f -> 2
                            else -> 1
                        }
                        update(
                            style.copy(
                                posY = (style.posY + pan.y / (h * 0.72f)).coerceIn(0f, 1f),
                                size = (style.size * zoom).coerceIn(48f, 180f),
                                align = if (kotlin.math.abs(pan.x) > kotlin.math.abs(pan.y)) newAlign else style.align,
                            )
                        )
                    }
                },
        )
        Text(
            "Arraste o relógio para mover (para os lados muda o alinhamento) · dois dedos para aumentar",
            fontSize = 11.sp, color = LMuted, modifier = Modifier.padding(top = 6.dp),
        )
        TextButton(onClick = { demoStart = System.currentTimeMillis() }) { Text("▶ Demonstrar as camadas", color = LAccent) }
        if (!hasImage) {
            Text("Escolha um wallpaper na aba Wallpapers", fontSize = 12.sp, color = LMuted,
                modifier = Modifier.padding(top = 6.dp))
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
            Toggle("Relógio atrás do objeto da foto (profundidade)", style.behind) { update(style.copy(behind = it)) }

            TextButton(onClick = { update(ClockStyle()) }) { Text("Restaurar padrão", color = LAccent) }
        }

        Spacer(Modifier.height(16.dp))
        Panel {
            Text("Tipo de bloqueio", color = Color.White, fontWeight = FontWeight.SemiBold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Samsung + MBG (digital direta)", "Tela MBG por cima").forEachIndexed { i, l ->
                    FilterChip(selected = lockType == i, onClick = {
                        lockType = i
                        prefs.edit().putInt(Prefs.LOCK_TYPE, i).apply()
                        if (i == 0 && enabled) {
                            enabled = false
                            prefs.edit().putBoolean(Prefs.LOCK_ON, false).apply()
                            LockService.sync(ctx)
                        }
                    }, label = { Text(l) })
                }
            }
            Spacer(Modifier.height(6.dp))
            if (lockType == 0) {
                Text(
                    "O wallpaper MBG (parallax, camadas e relógio MBG) fica dentro do bloqueio da própria Samsung. " +
                        "A digital na tela desbloqueia direto, e ao abrir a imagem passa para a da tela inicial.",
                    fontSize = 12.sp, color = LMuted,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Como ativar: toque abaixo e, na tela da Samsung, escolha \"Tela inicial e tela de bloqueio\".",
                    fontSize = 12.sp, color = Color.White,
                )
                Spacer(Modifier.height(6.dp))
                Button(onClick = { openLivePickerFromLock(ctx) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Aplicar no bloqueio e na tela inicial")
                }
                when (mbgOnLock) {
                    true -> Text("✓ O wallpaper MBG está no bloqueio da Samsung", fontSize = 12.sp, color = Color(0xFF5BE38C))
                    false -> Text(
                        "! O bloqueio da Samsung NÃO está usando o MBG (por isso o relógio não muda). " +
                            "Toque em Aplicar e escolha \"Tela inicial e tela de bloqueio\". Se a Samsung não oferecer " +
                            "essa opção, use \"Tela MBG por cima\" com a opção Digital.",
                        fontSize = 12.sp, color = Color(0xFFFFB74D),
                    )
                    null -> {}
                }
                Text(
                    "Neste modo vale o relógio da Samsung (ela não deixa remover o dela). Edite fonte, cor e tamanho em " +
                        "Configurações > Tela de bloqueio e AOD > Editar. Para usar o relógio MBG editável, escolha \"Tela MBG por cima\".",
                    fontSize = 12.sp, color = Color.White, modifier = Modifier.padding(top = 6.dp),
                )
                Toggle("Desenhar também o relógio MBG (fica duplicado)", wallClock) {
                    wallClock = it
                    prefs.edit().putBoolean(Prefs.WALL_CLOCK, it).apply()
                }
            } else {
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
        }

        Spacer(Modifier.height(16.dp))
        Panel {
            Text("Wallpaper do bloqueio", color = Color.White, fontWeight = FontWeight.SemiBold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Igual à inicial", "Combinando", "Escolhido por mim").forEachIndexed { i, l ->
                    FilterChip(selected = mode == i, onClick = {
                        mode = i
                        prefs.edit().putInt(Prefs.LOCK_MODE, i).apply()
                        LockLink.onLockChanged(ctx)
                        style = ClockStyle.load(prefs)
                    }, label = { Text(l) })
                }
            }
            Text(
                when (mode) {
                    0 -> "O bloqueio usa o mesmo wallpaper da tela inicial."
                    1 -> "O bloqueio usa um wallpaper parecido (mesmo estilo e cores) e troca sozinho quando você muda a tela inicial."
                    else -> "Escolha abaixo ou na aba Wallpapers com \"Bloqueio\"."
                },
                fontSize = 12.sp, color = LMuted,
            )
            if (mode != 0) {
                Spacer(Modifier.height(8.dp))
                if (homeId == null) {
                    Text("Aplique um wallpaper na tela inicial para ver combinações.", fontSize = 12.sp, color = LMuted)
                } else {
                    Text("Combinam com a sua tela inicial:", fontSize = 13.sp, color = Color.White)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (matches.isEmpty()) Text("Procurando…", fontSize = 12.sp, color = LMuted)
                        matches.forEach { w ->
                            AsyncImage(
                                model = w.thumb,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .width(64.dp)
                                    .aspectRatio(9f / 19.3f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(
                                        BorderStroke(if (Prefs.lockId(prefs) == w.id) 3.dp else 0.dp, LAccent),
                                        RoundedCornerShape(10.dp),
                                    )
                                    .clickable(enabled = matchStatus == null) {
                                        scope.launch {
                                            try {
                                                LockLink.applyLock(ctx, w) { matchStatus = it }
                                                if (mode == 0) mode = 2
                                                style = ClockStyle.load(prefs)
                                                reload++
                                            } catch (e: Exception) {
                                                Toast.makeText(ctx, "Falha: ${e.message}", Toast.LENGTH_SHORT).show()
                                            } finally {
                                                matchStatus = null
                                            }
                                        }
                                    },
                            )
                        }
                    }
                    matchStatus?.let { Text(it, fontSize = 12.sp, color = LMuted, modifier = Modifier.padding(top = 4.dp)) }
                }
            }
            Text("Cada wallpaper do bloqueio guarda o seu relógio.", fontSize = 11.sp, color = LMuted,
                modifier = Modifier.padding(top = 8.dp))
        }

        Spacer(Modifier.height(16.dp))
        if (lockType == 1) Panel {
            Text("Desbloqueio", color = Color.White, fontWeight = FontWeight.SemiBold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Arrastar", "Dois toques", "Um toque", "Digital").forEachIndexed { i, l ->
                    FilterChip(selected = unlockMode == i, onClick = {
                        unlockMode = i
                        prefs.edit().putInt(Prefs.UNLOCK, i).apply()
                    }, label = { Text(l) })
                }
            }
            if (unlockMode == 3) {
                Text(
                    "Mostra um ícone de digital em cima do sensor. Se o leitor da Samsung já estiver ativo, " +
                        "um toque desbloqueia direto; se não, o app chama a digital da Samsung.",
                    fontSize = 12.sp, color = LMuted,
                )
                Toggle("Leitor pronto ao ligar a tela (experimental)", fpEager) {
                    fpEager = it
                    prefs.edit().putBoolean(Prefs.FP_EAGER, it).apply()
                }
                Text(
                    "Chama a digital da Samsung assim que a tela liga, para desbloquear com um toque só. " +
                        "A tela de desbloqueio da Samsung pode aparecer por cima da MBG — teste e veja se prefere.",
                    fontSize = 11.sp, color = LMuted,
                )
                Label("Altura do ícone (alinhe com o sensor): ${(fpY * 100).toInt()}%")
                Slider(value = fpY, onValueChange = {
                    fpY = it
                    prefs.edit().putFloat(Prefs.FP_Y, it).apply()
                }, valueRange = 0.7f..0.95f)
            } else {
                Text(
                    "Sem senha: desbloqueia na hora. Com digital/PIN: a Samsung pede a digital.",
                    fontSize = 12.sp, color = LMuted,
                )
            }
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

private fun openLivePickerFromLock(ctx: Context) {
    val i = Intent(android.app.WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(
        android.app.WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
        android.content.ComponentName(ctx, ParallaxWallpaperService::class.java),
    )
    runCatching { ctx.startActivity(i) }.onFailure {
        runCatching { ctx.startActivity(Intent(android.app.WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) }
    }
}
