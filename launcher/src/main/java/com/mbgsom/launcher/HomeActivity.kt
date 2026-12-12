package com.mbgsom.launcher

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import android.provider.AlarmClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil

private val Accent = Color(0xFFFF7A59)
private val Muted = Color(0xFFB0B0BC)
private val PT = Locale("pt", "BR")
private val TextShadow = Shadow(Color(0xAA000000), Offset(0f, 2f), 8f)

/** Estado que a Activity passa para a tela (botão Home apertado, voltar do app etc.). */
object HomeSignals {
    val homePressed = mutableIntStateOf(0)
    val resumed = mutableIntStateOf(0)
}

class HomeActivity : ComponentActivity() {
    private lateinit var tilt: TiltSensor

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        tilt = TiltSensor(this) {}
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent)) {
                Launcher(tilt)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        tilt.start()
        HomeSignals.resumed.intValue++
    }

    override fun onPause() {
        tilt.stop()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (Intent.ACTION_MAIN == intent.action && intent.hasCategory(Intent.CATEGORY_HOME)) {
            HomeSignals.homePressed.intValue++
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Launcher(tilt: TiltSensor) {
    val ctx = LocalContext.current
    val prefs = remember { LPrefs.of(ctx) }
    val scope = rememberCoroutineScope()

    // ---------------- apps
    val apps = remember { mutableStateListOf<AppItem>() }
    var pinned by remember { mutableStateOf(LPrefs.list(prefs, "pinned")) }
    var dock by remember { mutableStateOf(LPrefs.list(prefs, "dock")) }
    var hidden by remember { mutableStateOf(LPrefs.list(prefs, "hidden").toSet()) }
    var version by remember { mutableIntStateOf(0) }

    fun reload() {
        scope.launch {
            val list = withContext(Dispatchers.IO) { Apps.load(ctx) }
            apps.clear()
            apps.addAll(list)
            if (!prefs.getBoolean("initialized", false)) {
                val (p, d) = Apps.defaults(ctx, list)
                pinned = p; dock = d
                LPrefs.putList(prefs, "pinned", p)
                LPrefs.putList(prefs, "dock", d)
                prefs.edit().putBoolean("initialized", true).apply()
            }
        }
    }
    DisposableEffect(Unit) {
        reload()
        val cb = object : LauncherApps.Callback() {
            override fun onPackageRemoved(packageName: String?, user: UserHandle?) = reload()
            override fun onPackageAdded(packageName: String?, user: UserHandle?) = reload()
            override fun onPackageChanged(packageName: String?, user: UserHandle?) {
                IconStyler.clear(); version++; reload()
            }
            override fun onPackagesAvailable(packageNames: Array<out String>?, user: UserHandle?, replacing: Boolean) = reload()
            override fun onPackagesUnavailable(packageNames: Array<out String>?, user: UserHandle?, replacing: Boolean) = reload()
        }
        val la = Apps.la(ctx)
        la.registerCallback(cb)
        onDispose { la.unregisterCallback(cb) }
    }
    val byKey = apps.associateBy { it.key }

    fun savePinned(v: List<String>) { pinned = v; LPrefs.putList(prefs, "pinned", v) }
    fun saveDock(v: List<String>) { dock = v; LPrefs.putList(prefs, "dock", v) }
    fun saveHidden(v: Set<String>) { hidden = v; LPrefs.putList(prefs, "hidden", v.toList()) }

    // ---------------- estilo
    var cfg by remember { mutableStateOf(IconCfg.load(prefs)) }
    var iconSize by remember { mutableFloatStateOf(prefs.getFloat("icon_size", 58f)) }
    var cols by remember { mutableIntStateOf(prefs.getInt("cols", 4)) }
    var labels by remember { mutableStateOf(prefs.getBoolean("labels", true)) }
    var tiltOn by remember { mutableStateOf(prefs.getBoolean("tilt", true)) }
    val resumed = HomeSignals.resumed.intValue
    val accent = remember(cfg, resumed, version) { IconStyler.accent(ctx, cfg) }

    // ---------------- inclinação dos ícones (camada flutuante sobre o wallpaper)
    var fx by remember { mutableFloatStateOf(0f) }
    var fy by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(tiltOn) {
        while (tiltOn) {
            withFrameNanos { }
            fx += (tilt.x - fx) * 0.12f
            fy += (tilt.y - fy) * 0.12f
        }
        fx = 0f; fy = 0f
    }

    var drawer by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var homeMenu by remember { mutableStateOf(false) }

    val rows = 5
    val perPage = cols * rows
    val visiblePinned = pinned.filter { byKey.containsKey(it) }
    val pages = maxOf(1, ceil(visiblePinned.size / perPage.toFloat()).toInt())
    val pager = rememberPagerState(pageCount = { pages })

    // wallpaper desliza junto com as páginas (o MBG Wallpapers usa isso)
    val view = LocalView.current
    LaunchedEffect(pager, pages) {
        snapshotFlow { pager.currentPage + pager.currentPageOffsetFraction }.collect { pos ->
            val token = view.windowToken ?: return@collect
            runCatching {
                val wm = WallpaperManager.getInstance(ctx)
                wm.setWallpaperOffsetSteps(if (pages > 1) 1f / (pages - 1) else 1f, 1f)
                wm.setWallpaperOffsets(token, if (pages > 1) (pos / (pages - 1)).coerceIn(0f, 1f) else 0.5f, 0.5f)
            }
        }
    }

    val home = HomeSignals.homePressed.intValue
    LaunchedEffect(home) {
        if (home > 0) {
            if (drawer || settings) { drawer = false; settings = false } else pager.animateScrollToPage(0)
        }
    }
    BackHandler(drawer || settings) { drawer = false; settings = false }

    val shiftPx = with(LocalDensity.current) { 7.dp.toPx() }

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = {
                        if (total < -120f) drawer = true
                        else if (total > 120f) Apps.expandNotifications(ctx)
                    },
                    onVerticalDrag = { _, dy -> total += dy },
                )
            }
            .pointerInput(Unit) {
                detectTapGestures(onLongPress = { homeMenu = true })
            },
    ) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Clock(Modifier.padding(top = 28.dp, start = 24.dp, end = 24.dp))
            HorizontalPager(
                state = pager,
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer {
                        // os ícones se mexem um pouco ao contrário do wallpaper: parecem flutuar
                        translationX = fx * shiftPx
                        translationY = -fy * shiftPx
                    },
            ) { page ->
                val items = visiblePinned.drop(page * perPage).take(perPage).mapNotNull { byKey[it] }
                Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.Top) {
                    items.chunked(cols).forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                            row.forEach { a ->
                                AppCell(
                                    a, cfg, accent, iconSize.dp, labels, Modifier.weight(1f), version,
                                    menu = { close ->
                                        DropdownMenuItem(text = { Text("Remover da tela inicial") }, onClick = {
                                            savePinned(pinned - a.key); close()
                                        })
                                        DropdownMenuItem(text = { Text("Mover para o início") }, onClick = {
                                            savePinned(listOf(a.key) + (pinned - a.key)); close()
                                        })
                                        if (a.key !in dock && dock.size < 5) DropdownMenuItem(text = { Text("Colocar no dock") }, onClick = {
                                            saveDock(dock + a.key); savePinned(pinned - a.key); close()
                                        })
                                        DropdownMenuItem(text = { Text("Informações do app") }, onClick = { Apps.details(ctx, a); close() })
                                        DropdownMenuItem(text = { Text("Desinstalar") }, onClick = { Apps.uninstall(ctx, a); close() })
                                    },
                                )
                            }
                            repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            if (pages > 1) {
                Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.Center) {
                    repeat(pages) { i ->
                        Box(
                            Modifier.padding(3.dp).size(if (pager.currentPage == i) 8.dp else 6.dp).clip(CircleShape)
                                .background(if (pager.currentPage == i) Color.White else Color(0x88FFFFFF)),
                        )
                    }
                }
            }
            // dock
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color(0x33000000))
                    .padding(vertical = 10.dp)
                    .graphicsLayer { translationX = fx * shiftPx * 0.6f },
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                dock.mapNotNull { byKey[it] }.forEach { a ->
                    AppCell(
                        a, cfg, accent, iconSize.dp, false, Modifier.weight(1f), version,
                        menu = { close ->
                            DropdownMenuItem(text = { Text("Tirar do dock") }, onClick = {
                                saveDock(dock - a.key); savePinned(pinned + a.key); close()
                            })
                            DropdownMenuItem(text = { Text("Informações do app") }, onClick = { Apps.details(ctx, a); close() })
                        },
                    )
                }
            }
        }

        DropdownMenu(expanded = homeMenu, onDismissRequest = { homeMenu = false }) {
            DropdownMenuItem(text = { Text("Ajustes da launcher") }, onClick = { homeMenu = false; settings = true })
            DropdownMenuItem(text = { Text("Wallpapers (MBG)") }, onClick = {
                homeMenu = false
                val i = ctx.packageManager.getLaunchIntentForPackage("com.mbgsom.wallpapers")
                if (i != null) ctx.startActivity(i) else ctx.startActivity(Intent(Intent.ACTION_SET_WALLPAPER))
            })
            DropdownMenuItem(text = { Text("Todos os apps") }, onClick = { homeMenu = false; drawer = true })
        }

        AnimatedVisibility(
            visible = drawer,
            enter = slideInVertically { it / 3 } + fadeIn(),
            exit = slideOutVertically { it / 3 } + fadeOut(),
        ) {
            Drawer(
                apps = apps.filter { it.key !in hidden },
                hiddenApps = apps.filter { it.key in hidden },
                cfg = cfg, accent = accent, iconSize = iconSize.dp, cols = cols, version = version,
                pinned = pinned,
                onClose = { drawer = false },
                onPin = { a -> if (a.key !in pinned) savePinned(pinned + a.key) },
                onUnpin = { a -> savePinned(pinned - a.key) },
                onHide = { a -> saveHidden(hidden + a.key); savePinned(pinned - a.key) },
                onUnhide = { a -> saveHidden(hidden - a.key) },
            )
        }

        AnimatedVisibility(visible = settings, enter = fadeIn(), exit = fadeOut()) {
            SettingsScreen(
                cfg = cfg, accentNow = accent, iconSize = iconSize, cols = cols, labels = labels, tiltOn = tiltOn,
                previewApps = (dock + pinned).mapNotNull { byKey[it] }.take(8), version = version,
                onCfg = { cfg = it; it.save(prefs) },
                onSize = { iconSize = it; prefs.edit().putFloat("icon_size", it).apply() },
                onCols = { cols = it; prefs.edit().putInt("cols", it).apply() },
                onLabels = { labels = it; prefs.edit().putBoolean("labels", it).apply() },
                onTilt = { tiltOn = it; prefs.edit().putBoolean("tilt", it).apply() },
                onClose = { settings = false },
            )
        }
    }
}

@Composable
private fun Clock(modifier: Modifier) {
    val ctx = LocalContext.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(60_000 - System.currentTimeMillis() % 60_000)
        }
    }
    Column(modifier.clickable {
        runCatching { ctx.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }) {
        Text(
            now.format(DateTimeFormatter.ofPattern("HH:mm")),
            style = TextStyle(fontSize = 72.sp, fontWeight = FontWeight.Thin, color = Color.White, shadow = TextShadow),
        )
        Text(
            now.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", PT)).replaceFirstChar { it.titlecase(PT) },
            style = TextStyle(fontSize = 16.sp, color = Color.White, shadow = TextShadow),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppCell(
    a: AppItem,
    cfg: IconCfg,
    accent: Int,
    size: Dp,
    label: Boolean,
    modifier: Modifier,
    version: Int,
    menu: @Composable (close: () -> Unit) -> Unit,
) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var bounds by remember { mutableStateOf<Rect?>(null) }
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .onGloballyPositioned { c ->
                    val p = c.positionInWindow()
                    bounds = Rect(p.x.toInt(), p.y.toInt(), (p.x + c.size.width).toInt(), (p.y + c.size.height).toInt())
                }
                .combinedClickable(onClick = { Apps.launch(ctx, a, bounds) }, onLongClick = { open = true }),
        ) {
            StyledIcon(a, cfg, accent, size, version)
            if (label) {
                Text(
                    a.label, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                    style = TextStyle(fontSize = 12.sp, color = Color.White, shadow = TextShadow),
                    modifier = Modifier.width(size + 18.dp).padding(top = 4.dp),
                )
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            menu { open = false }
        }
    }
}

@Composable
private fun StyledIcon(a: AppItem, cfg: IconCfg, accent: Int, size: Dp, version: Int) {
    val ctx = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val img by produceState<ImageBitmap?>(null, a.key, cfg, accent, px, version) {
        value = withContext(Dispatchers.Default) { IconStyler.get(ctx, a, cfg, accent, px).asImageBitmap() }
    }
    Box(Modifier.size(size)) {
        img?.let { Image(it, contentDescription = a.label, modifier = Modifier.fillMaxSize()) }
    }
}

@Composable
private fun Drawer(
    apps: List<AppItem>,
    hiddenApps: List<AppItem>,
    cfg: IconCfg,
    accent: Int,
    iconSize: Dp,
    cols: Int,
    version: Int,
    pinned: List<String>,
    onClose: () -> Unit,
    onPin: (AppItem) -> Unit,
    onUnpin: (AppItem) -> Unit,
    onHide: (AppItem) -> Unit,
    onUnhide: (AppItem) -> Unit,
) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    var showHidden by remember { mutableStateOf(false) }
    val list = (if (showHidden) hiddenApps else apps).filter { q.isBlank() || it.label.contains(q.trim(), ignoreCase = true) }
    Box(Modifier.fillMaxSize().background(Color(0xE60A0A10))) {
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            Box(
                Modifier.fillMaxWidth().height(28.dp).pointerInput(Unit) {
                    var total = 0f
                    detectVerticalDragGestures(onDragStart = { total = 0f }, onDragEnd = { if (total > 60f) onClose() }) { _, dy -> total += dy }
                },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.width(40.dp).height(4.dp).clip(CircleShape).background(Color(0x88FFFFFF)))
            }
            OutlinedTextField(
                value = q, onValueChange = { q = it }, singleLine = true,
                placeholder = { Text("Buscar apps") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                shape = RoundedCornerShape(16.dp),
            )
            if (hiddenApps.isNotEmpty()) {
                TextButton(onClick = { showHidden = !showHidden }, modifier = Modifier.padding(start = 8.dp)) {
                    Text(if (showHidden) "‹ Todos os apps" else "Apps ocultos (${hiddenApps.size})", color = Muted)
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(cols),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(list, key = { it.key }) { a ->
                    AppCell(
                        a, cfg, accent, iconSize, true, Modifier, version,
                        menu = { close ->
                            if (a.key in pinned) DropdownMenuItem(text = { Text("Remover da tela inicial") }, onClick = { onUnpin(a); close() })
                            else DropdownMenuItem(text = { Text("Adicionar à tela inicial") }, onClick = { onPin(a); close() })
                            if (showHidden) DropdownMenuItem(text = { Text("Mostrar de novo") }, onClick = { onUnhide(a); close() })
                            else DropdownMenuItem(text = { Text("Ocultar") }, onClick = { onHide(a); close() })
                            DropdownMenuItem(text = { Text("Informações do app") }, onClick = { Apps.details(ctx, a); close() })
                            DropdownMenuItem(text = { Text("Desinstalar") }, onClick = { Apps.uninstall(ctx, a); close() })
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(
    cfg: IconCfg,
    accentNow: Int,
    iconSize: Float,
    cols: Int,
    labels: Boolean,
    tiltOn: Boolean,
    previewApps: List<AppItem>,
    version: Int,
    onCfg: (IconCfg) -> Unit,
    onSize: (Float) -> Unit,
    onCols: (Int) -> Unit,
    onLabels: (Boolean) -> Unit,
    onTilt: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize().background(Color(0xF20B0B10))) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("MBG Launcher", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.weight(1f))
                TextButton(onClick = onClose) { Text("Fechar", color = Accent) }
            }
            Spacer(Modifier.height(10.dp))

            // prévia ao vivo dos ícones
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0x22FFFFFF)).padding(14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                previewApps.take(5).forEach { StyledIcon(it, cfg, accentNow, iconSize.dp, version) }
            }

            Section("Estilo dos ícones")
            ChipsRow(listOf("Monocromático", "Neon", "Formato único", "Minimalista"), cfg.style) { onCfg(cfg.copy(style = it)) }
            if (cfg.style == 2) {
                Section("Formato")
                ChipsRow(listOf("Círculo", "Squircle", "Quadrado", "Gota"), cfg.shape) { onCfg(cfg.copy(shape = it)) }
            }
            if (cfg.style == 0 || cfg.style == 1) {
                Section("Cor")
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(selected = cfg.autoAccent, onClick = { onCfg(cfg.copy(autoAccent = true)) }, label = { Text("Do wallpaper") })
                    listOf(0xFFFFFFFF, 0xFF00E5FF, 0xFFFF2E88, 0xFFFFE600, 0xFF39FF14, 0xFFB03DFE, 0xFFFF7A00, 0xFF3D5AFE).forEach { c ->
                        val col = c.toInt()
                        Box(
                            Modifier.size(32.dp).clip(CircleShape).background(Color(col))
                                .border(BorderStroke(if (!cfg.autoAccent && cfg.accent == col) 3.dp else 1.dp,
                                    if (!cfg.autoAccent && cfg.accent == col) Accent else Color(0x55FFFFFF)), CircleShape)
                                .clickable { onCfg(cfg.copy(autoAccent = false, accent = col)) },
                        )
                    }
                }
            }
            Section("Tamanho dos ícones: ${iconSize.toInt()}")
            Slider(value = iconSize, onValueChange = onSize, valueRange = 44f..72f)
            Section("Colunas")
            ChipsRow(listOf("4", "5"), if (cols == 5) 1 else 0) { onCols(if (it == 1) 5 else 4) }
            Toggle("Mostrar nomes dos apps", labels, onLabels)
            Toggle("Ícones flutuando ao inclinar (parallax)", tiltOn, onTilt)

            Spacer(Modifier.height(16.dp))
            Button(onClick = {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
            }, modifier = Modifier.fillMaxWidth()) { Text("Definir como tela inicial padrão") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {
                val i = ctx.packageManager.getLaunchIntentForPackage("com.mbgsom.wallpapers")
                if (i != null) ctx.startActivity(i)
            }, modifier = Modifier.fillMaxWidth()) { Text("Abrir MBG Wallpapers") }

            // atualização
            val current = remember { Updater.currentVersion(ctx) }
            var latest by remember { mutableStateOf<String?>(null) }
            var status by remember { mutableStateOf("Procurando atualização…") }
            var progress by remember { mutableStateOf<Float?>(null) }
            LaunchedEffect(Unit) {
                latest = Updater.latestVersion()
                val l = latest
                status = when {
                    l == null -> "Sem conexão com o GitHub"
                    Updater.build(l) > Updater.build(current) -> "Nova versão disponível: $l"
                    else -> "Você está na versão mais recente"
                }
            }
            Section("Versão $current")
            Text(status, color = Muted, fontSize = 13.sp)
            progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) }
            val l = latest
            if (l != null && Updater.build(l) > Updater.build(current)) {
                Button(enabled = progress == null, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), onClick = {
                    if (!Updater.canInstall(ctx)) {
                        Updater.openInstallPermission(ctx)
                        status = "Permita instalar apps desta fonte e toque de novo"
                    } else scope.launch {
                        try {
                            progress = 0f
                            val f = Updater.download(ctx) { v -> progress = v }
                            progress = null
                            Updater.install(ctx, f)
                        } catch (e: Exception) {
                            progress = null
                            status = "Falha no download: ${e.message}"
                        }
                    }
                }) { Text("Baixar e instalar $l") }
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun Section(t: String) {
    Text(t, color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChipsRow(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, l -> FilterChip(selected = selected == i, onClick = { onSelect(i) }, label = { Text(l) }) }
    }
}

@Composable
private fun Toggle(text: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = Color.White, modifier = Modifier.weight(1f))
        Switch(checked = value, onCheckedChange = onChange)
    }
}
