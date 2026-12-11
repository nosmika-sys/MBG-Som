package com.mbgsom.wallpapers

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val ASPECT = 1440f / 3088f // tela do Galaxy S22 Ultra
private val Accent = Color(0xFFFF7A59)

class MainActivity : ComponentActivity() {
    private lateinit var tilt: TiltSensor

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tilt = TiltSensor(this) {}
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Accent,
                    background = Color(0xFF0B0B10),
                    surface = Color(0xFF15151C),
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF0B0B10)) {
                    WallScreen(tilt)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        tilt.start()
    }

    override fun onPause() {
        tilt.stop()
        super.onPause()
    }
}

private fun applyWallpaper(ctx: Context) {
    val i = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(
        WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
        ComponentName(ctx, ParallaxWallpaperService::class.java),
    )
    try {
        ctx.startActivity(i)
    } catch (e: Exception) {
        runCatching { ctx.startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) }
    }
}

private fun isActive(ctx: Context): Boolean = runCatching {
    WallpaperManager.getInstance(ctx).wallpaperInfo?.packageName == ctx.packageName
}.getOrDefault(false)

@Composable
fun WallScreen(tilt: TiltSensor) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs.of(ctx) }
    val scope = rememberCoroutineScope()

    var themeId by remember { mutableStateOf(Prefs.theme(prefs)) }
    var intensity by remember { mutableFloatStateOf(Prefs.intensity(prefs)) }
    var builtIntensity by remember { mutableFloatStateOf(intensity) }
    var recenter by remember { mutableFloatStateOf(Prefs.recenter(prefs)) }
    var scroll by remember { mutableStateOf(Prefs.scroll(prefs)) }

    LaunchedEffect(recenter) { tilt.recenter = recenter }

    // inclinação suavizada para a prévia
    var fx by remember { mutableFloatStateOf(0f) }
    var fy by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { }
            fx += (tilt.x - fx) * 0.16f
            fy += (tilt.y - fy) * 0.16f
        }
    }

    // miniaturas dos temas
    val thumbs = remember { mutableStateMapOf<String, ImageBitmap>() }
    LaunchedEffect(Unit) {
        for (t in Themes.all) {
            val img = withContext(Dispatchers.Default) {
                val tw = 216
                val th = (tw / ASPECT).toInt()
                val sc = Themes.buildScene(t, tw, th, 1f)
                val b = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
                sc.draw(android.graphics.Canvas(b), 0f, 0f, tw, th)
                sc.recycle()
                b.asImageBitmap()
            }
            thumbs[t.id] = img
        }
    }

    // prévia ao vivo
    val previewWidth = 210.dp
    val pw = with(LocalDensity.current) { previewWidth.roundToPx() }
    val ph = (pw / ASPECT).toInt()
    var scene by remember { mutableStateOf<Scene?>(null) }
    LaunchedEffect(themeId, builtIntensity) {
        scene = withContext(Dispatchers.Default) {
            Themes.buildScene(Themes.byId(themeId), pw, ph, builtIntensity)
        }
    }

    // atualização
    val current = remember { Updater.currentVersion(ctx) }
    var latest by remember { mutableStateOf<String?>(null) }
    var updStatus by remember { mutableStateOf("Procurando atualização…") }
    var progress by remember { mutableStateOf<Float?>(null) }
    suspend fun check() {
        updStatus = "Procurando atualização…"
        latest = Updater.latestVersion()
        val l = latest
        updStatus = when {
            l == null -> "Sem conexão com o GitHub"
            Updater.build(l) > Updater.build(current) -> "Nova versão disponível: $l"
            else -> "Você está na versão mais recente"
        }
    }
    LaunchedEffect(Unit) { check() }

    val active = isActive(ctx)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("MBG Wallpapers", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text("Galaxy S22 Ultra · efeito parallax", fontSize = 13.sp, color = Color(0xFF9A9AA8))
        Spacer(Modifier.height(16.dp))

        Box(
            modifier = Modifier
                .width(previewWidth)
                .aspectRatio(ASPECT)
                .clip(RoundedCornerShape(30.dp))
                .border(BorderStroke(3.dp, Color(0xFF2A2A34)), RoundedCornerShape(30.dp))
                .background(Color.Black),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val s = scene
                if (s != null) {
                    drawIntoCanvas { s.draw(it.nativeCanvas, fx, fy, size.width.toInt(), size.height.toInt()) }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (tilt.available) "Incline o celular para ver o efeito" else "Este aparelho não tem giroscópio",
            fontSize = 12.sp, color = Color(0xFF9A9AA8),
        )
        Spacer(Modifier.height(14.dp))

        Button(onClick = { applyWallpaper(ctx) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text(if (active) "Ativo ✓ — abrir de novo" else "Aplicar como papel de parede", fontSize = 16.sp)
        }
        if (active) {
            Text("Mudanças de tema aparecem na hora na tela inicial.", fontSize = 12.sp, color = Color(0xFF9A9AA8),
                modifier = Modifier.padding(top = 6.dp))
        }

        Spacer(Modifier.height(20.dp))
        SectionTitle("Temas")
        Themes.all.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { t ->
                    ThemeCard(
                        modifier = Modifier.weight(1f),
                        theme = t,
                        thumb = thumbs[t.id],
                        selected = t.id == themeId,
                    ) {
                        themeId = t.id
                        prefs.edit().putString(Prefs.THEME, t.id).apply()
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }

        Spacer(Modifier.height(16.dp))
        SectionTitle("Ajustes")
        SettingCard {
            Text("Intensidade do efeito: ${(intensity * 100).toInt()}%", color = Color.White)
            Slider(
                value = intensity,
                onValueChange = { intensity = it },
                valueRange = 0.4f..2f,
                onValueChangeFinished = {
                    prefs.edit().putFloat(Prefs.INTENSITY, intensity).apply()
                    builtIntensity = intensity
                },
            )
            Text(
                "Volta ao centro: " + when {
                    recenter < 0.5f -> "lenta"
                    recenter < 1.5f -> "normal"
                    else -> "rápida"
                },
                color = Color.White,
            )
            Slider(
                value = recenter,
                onValueChange = { recenter = it },
                valueRange = 0.2f..3f,
                onValueChangeFinished = { prefs.edit().putFloat(Prefs.RECENTER, recenter).apply() },
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Mexer ao trocar de página", color = Color.White)
                    Text("Só funciona em launchers que avisam a rolagem (ex.: Nova)", fontSize = 11.sp, color = Color(0xFF9A9AA8))
                }
                Switch(checked = scroll, onCheckedChange = {
                    scroll = it
                    prefs.edit().putBoolean(Prefs.SCROLL, it).apply()
                })
            }
        }

        Spacer(Modifier.height(16.dp))
        SectionTitle("Atualização")
        SettingCard {
            Text("Versão instalada: $current", color = Color.White)
            Text(updStatus, fontSize = 13.sp, color = Color(0xFF9A9AA8))
            val p = progress
            if (p != null) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(8.dp))
            val l = latest
            if (l != null && Updater.build(l) > Updater.build(current)) {
                Button(
                    enabled = progress == null,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (!Updater.canInstall(ctx)) {
                            Updater.openInstallPermission(ctx)
                            updStatus = "Permita instalar apps desta fonte e toque de novo"
                        } else {
                            scope.launch {
                                try {
                                    progress = 0f
                                    updStatus = "Baixando $l…"
                                    val f = Updater.download(ctx) { v -> progress = v }
                                    progress = null
                                    updStatus = "Instalando…"
                                    Updater.install(ctx, f)
                                } catch (e: Exception) {
                                    progress = null
                                    updStatus = "Falha no download: ${e.message}"
                                }
                            }
                        }
                    },
                ) { Text("Baixar e instalar $l") }
            } else {
                OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { scope.launch { check() } }) {
                    Text("Procurar atualização")
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
    )
}

@Composable
private fun SettingCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF15151C)),
        shape = RoundedCornerShape(18.dp),
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
private fun ThemeCard(
    modifier: Modifier,
    theme: WallTheme,
    thumb: ImageBitmap?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Column(modifier.clickable(onClick = onClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(ASPECT)
                .clip(RoundedCornerShape(16.dp))
                .border(
                    BorderStroke(if (selected) 3.dp else 1.dp, if (selected) Accent else Color(0xFF2A2A34)),
                    RoundedCornerShape(16.dp),
                )
                .background(Color(0xFF15151C)),
        ) {
            if (thumb != null) {
                Image(thumb, contentDescription = theme.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Text(
            theme.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            color = if (selected) Accent else Color.White, modifier = Modifier.padding(top = 4.dp),
        )
        Text(theme.subtitle, fontSize = 10.sp, color = Color(0xFF9A9AA8), lineHeight = 12.sp)
    }
}
