package com.mbgsom.wallpapers

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

private val Accent = Color(0xFFFF7A59)
private val Muted = Color(0xFF9A9AA8)
private val Bg = Color(0xFF0B0B10)
private val CardBg = Color(0xFF15151C)

class MainActivity : ComponentActivity() {
    private lateinit var tilt: TiltSensor

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tilt = TiltSensor(this) {}
        LockService.sync(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = CardBg)) {
                Surface(modifier = Modifier.fillMaxSize(), color = Bg) { Root(tilt) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        tilt.start()
        ResumeTick.tick.intValue++
    }

    override fun onPause() {
        tilt.stop()
        super.onPause()
    }
}

private fun openLivePicker(ctx: Context) {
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

private fun mb(bytes: Long) = String.format("%.1f MB", bytes / 1048576f)

private class Sort(val key: String, val label: String)

private val TOPICS = listOf(
    "Tudo" to "", "Natureza" to "nature", "Paisagens" to "landscape", "Montanhas" to "mountains",
    "Mar e praia" to "ocean", "Espaço" to "space", "Carros" to "cars", "Motos" to "motorcycle",
    "Cidades" to "city", "Neon" to "neon", "Escuro / AMOLED" to "dark", "Minimalista" to "minimalism",
    "Abstrato" to "abstract", "Animais" to "animals", "Flores" to "flowers", "Arquitetura" to "architecture",
    "Games" to "video games", "Fantasia" to "fantasy art", "Chuva" to "rain", "Pôr do sol" to "sunset",
)

private val COLORS = listOf(
    "000000", "ffffff", "999999", "cc0000", "ea4c88", "993399", "333399",
    "0099cc", "66cccc", "77cc33", "336600", "ffcc33", "ff6600", "663300",
)

private val RANGES = listOf("1d" to "Hoje", "1w" to "Semana", "1M" to "Mês", "1y" to "Ano")

private val SORTS = listOf(
    Sort("toplist", "Em alta"),
    Sort("favorites", "Mais curtidos"),
    Sort("date_added", "Recentes"),
    Sort("random", "Aleatório"),
)

@Composable
fun Root(tilt: TiltSensor) {
    var tab by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Wall?>(null) }
    var similarReq by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                when (tab) {
                    0 -> GalleryTab(
                        onSelect = { selected = it }, onSettings = { showSettings = true },
                        request = similarReq, onRequestDone = { similarReq = null },
                    )
                    else -> LockTab(tilt)
                }
            }
            NavigationBar(containerColor = CardBg) {
                NavigationBarItem(
                    selected = tab == 0, onClick = { tab = 0 },
                    icon = { Text("🖼", fontSize = 20.sp) }, label = { Text("Wallpapers") },
                )
                NavigationBarItem(
                    selected = tab == 1, onClick = { tab = 1 },
                    icon = { Text("🔒", fontSize = 20.sp) }, label = { Text("Bloqueio") },
                )
            }
        }
        val sel = selected
        if (sel != null) {
            BackHandler { selected = null }
            DetailScreen(sel, tilt, onClose = { selected = null }, onSimilar = {
                similarReq = "like:${sel.id}"
                selected = null
                tab = 0
            })
        }
        if (showSettings) SettingsDialog(tilt, onClose = { showSettings = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryTab(onSelect: (Wall) -> Unit, onSettings: () -> Unit, request: String? = null, onRequestDone: () -> Unit = {}) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs.of(ctx) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    var query by remember { mutableStateOf("") }
    var sorting by remember { mutableStateOf("toplist") }
    var general by remember { mutableStateOf(true) }
    var anime by remember { mutableStateOf(true) }
    var people by remember { mutableStateOf(false) }
    var only4k by remember { mutableStateOf(true) }
    var topic by remember { mutableStateOf("") }
    var color by remember { mutableStateOf<String?>(null) }
    var range by remember { mutableStateOf("1y") }
    var portraitOnly by remember { mutableStateOf(false) }
    var source by remember { mutableIntStateOf(3) }   // sempre todas as fontes juntas
    var quality by remember { mutableIntStateOf(Quality.LEVELS.indexOfFirst { it.first == Quality.minH }.coerceAtLeast(0)) }
    var animeMode by remember { mutableStateOf(false) }
    var atopic by remember { mutableStateOf(Anime.TOPICS[0]) }
    var astyle by remember { mutableStateOf(AnimeStyles.NONE) }
    var lgroup by remember { mutableStateOf(Logos.GROUPS[0]) }
    var litem by remember { mutableStateOf(Logos.GROUPS[0].items[0]) }
    var lblack by remember { mutableStateOf(true) }
    var sub by remember { mutableStateOf(Reddit.SUBS[0].first) }
    var rsort by remember { mutableStateOf("top:month") }
    var after by remember { mutableStateOf<String?>(null) }
    var ctopic by remember { mutableStateOf("") }
    var recents by remember { mutableStateOf(Search.recent(prefs)) }
    var cOffset by remember { mutableIntStateOf(0) }

    val walls = remember { mutableStateListOf<Wall>() }
    var page by remember { mutableIntStateOf(0) }
    var lastPage by remember { mutableIntStateOf(1) }
    var seed by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var searchId by remember { mutableIntStateOf(0) }

    fun categories() = (if (general) "1" else "0") + (if (anime) "1" else "0") + (if (people) "1" else "0")

    suspend fun loadMore(reset: Boolean) {
        if (loading) return
        if (!reset && page >= lastPage) return
        loading = true
        error = null
        val myId = searchId
        try {
            if (reset) {
                walls.clear(); page = 0; lastPage = 1; seed = null
            }
            // busca mais páginas se o filtro "em pé" deixar poucos resultados
            var added = 0
            var tries = 0
            while (added < 12 && tries < (if (source == 0) 4 else if (source == 3) 2 else 3) && page < lastPage) {
                val items: List<Wall>
                val qq = Search.translate(query)
                if (source == 5) {
                    // logos: fundo escuro e a marca em destaque (Wallhaven geral+anime e Reddit)
                    val name = qq.ifBlank { litem.second }
                    val generic = qq.isBlank() && litem == lgroup.items[0]
                    val term = if (generic) "$name logo" else "$name logo"
                    val whColor = if (lblack) "000000" else color
                    val p = page
                    val res = coroutineScope {
                        val a = async { runCatching { Wallhaven.search(term, "relevance", "110", only4k, p + 1, null, whColor, range, portraitOnly).items }.getOrDefault(emptyList()) }
                        val a2 = async { runCatching { Wallhaven.search(term, "favorites", "110", only4k, p + 1, null, whColor, range, portraitOnly).items }.getOrDefault(emptyList()) }
                        val a3 = async { runCatching { Wallhaven.search("$name minimalism", "favorites", "110", only4k, p + 1, null, whColor, range, portraitOnly).items }.getOrDefault(emptyList()) }
                        val db = async {
                            if (lgroup.label == "Animes") runCatching { Anime.danbooru("logo", p, portraitOnly) }.getOrDefault(emptyList()) else emptyList()
                        }
                        val r = async { runCatching { Reddit.list(Logos.SUBS, "top:all", if (p == 0) null else after, only4k, portraitOnly, if (generic) "logo" else "$name logo") }.getOrNull() }
                        // imagens deitadas (de PC) encaixadas inteiras no celular
                        val f1 = async { runCatching { Wallhaven.search(term, "relevance", "110", only4k, p + 1, null, whColor, range, false, fit = true).items }.getOrDefault(emptyList()) }
                        val f2 = async { runCatching { Wallhaven.search(term, "favorites", "110", only4k, p + 1, null, whColor, range, false, fit = true).items }.getOrDefault(emptyList()) }
                        val rf = async { runCatching { Reddit.list(Logos.SUBS, "top:all", null, only4k, false, if (generic) "logo" else "$name logo", fit = true).first }.getOrDefault(emptyList()) }
                        // gerador: logo original em vetor montada sobre fundo preto
                        val g = async { if (generic) null else runCatching { Logos.commons(name, if (p == 0) 0 else cOffset) }.getOrNull() }
                        listOf(g.await()?.first ?: emptyList(), a.await(), r.await()?.first ?: emptyList(), f1.await(), a2.await(), db.await(), rf.await(), a3.await(), f2.await()) to
                            (r.await()?.second to g.await()?.second)
                    }
                    if (myId != searchId) return
                    after = res.second.first
                    cOffset = res.second.second ?: cOffset
                    val mixed = ArrayList<Wall>()
                    val lists = res.first
                    val maxLen = lists.maxOf { it.size }
                    for (i in 0 until maxLen) for (l in lists) if (i < l.size) mixed += l[i]
                    page += 1
                    lastPage = if (mixed.isEmpty() && page > 2) page else page + 1
                    items = mixed
                } else if (source == 4) {
                    page = 1
                    lastPage = 1
                    items = Favorites.all(prefs)
                } else if (source == 3 && animeMode) {
                    // modo anime: Wallhaven (categoria anime), Safebooru, Konachan e Reddit de anime
                    val st = astyle
                    val baseTerm = qq.ifBlank { atopic.query }
                    // tema + estilo (ex.: "cyberpunk edgerunners" + "logo typography")
                    val term = listOf(if (st === AnimeStyles.NONE) baseTerm else baseTerm.removePrefix("anime").trim().ifBlank { "anime" }, st.wh)
                        .filter { it.isNotBlank() }.joinToString(" ")
                    val topicTag = if (qq.isNotBlank()) Anime.tagOf(qq) else atopic.tag
                    val tags = listOf(topicTag, st.booru).filter { it.isNotBlank() }.joinToString(" ")
                    // visitante no Danbooru só pode 1 tag além da classificação: o estilo tem prioridade
                    val dbTag = if (st.booru.isNotBlank()) st.booru else topicTag
                    val whColor = color ?: st.color
                    val whSort = if (qq.isBlank() && atopic.tag.isEmpty() && st === AnimeStyles.NONE) "toplist" else "relevance"
                    val rq = listOf(if (qq.isNotBlank()) qq else if (atopic.tag.isEmpty()) "" else atopic.query.removePrefix("anime "), st.rq)
                        .filter { it.isNotBlank() }.joinToString(" ")
                    val p = page
                    val res = coroutineScope {
                        val a = async { runCatching { Wallhaven.search(term, whSort, st.cats, only4k, p + 1, null, whColor, range, portraitOnly).items }.getOrDefault(emptyList()) }
                        val s1 = async { runCatching { Anime.safebooru(tags, p, portraitOnly) }.getOrDefault(emptyList()) }
                        val k = async { runCatching { Anime.konachan(tags, p, portraitOnly) }.getOrDefault(emptyList()) }
                        val db = async { runCatching { Anime.danbooru(dbTag, p, portraitOnly) }.getOrDefault(emptyList()) }
                        val a2 = async { runCatching { Wallhaven.search(term, "favorites", st.cats, only4k, p + 1, null, whColor, range, portraitOnly).items }.getOrDefault(emptyList()) }
                        val r = async { runCatching { Reddit.list(st.subs, "top:all", if (p == 0) null else after, only4k, portraitOnly, rq) }.getOrNull() }
                        listOf(a.await(), db.await(), s1.await(), k.await(), a2.await(), r.await()?.first ?: emptyList()) to r.await()?.second
                    }
                    if (myId != searchId) return
                    after = res.second
                    val lists = res.first
                    val mixed = ArrayList<Wall>()
                    val maxLen = lists.maxOf { it.size }
                    for (i in 0 until maxLen) for (l in lists) if (i < l.size) mixed += l[i]
                    page += 1
                    lastPage = if (mixed.isEmpty() && page > 2) page else page + 1
                    items = mixed
                } else if (source == 3) {
                    // todas as fontes ao mesmo tempo, intercaladas
                    val term = qq.ifBlank { topic }
                    val p = page
                    val res = coroutineScope {
                        val a = async { runCatching { Wallhaven.search(term, if (term.isBlank()) "toplist" else "relevance", categories(), only4k, p + 1, null, color, range, portraitOnly).items }.getOrDefault(emptyList()) }
                        val b = async { runCatching { Reddit.list(ALL_SUBS, "top:year", if (p == 0) null else after, only4k, portraitOnly, term) }.getOrNull() }
                        val c = async { runCatching { Commons.list("", term, if (p == 0) 0 else cOffset, only4k, portraitOnly) }.getOrNull() }
                        val o = async { runCatching { Openverse.list(term, p + 1, only4k, portraitOnly) }.getOrDefault(emptyList()) }
                        val subs = async {
                            // comunidades extras do Reddit (rodízio a cada página)
                            val extra = Reddit.SUBS.map { it.first }.chunked(6)[p % 4].joinToString("+")
                            runCatching { Reddit.list(extra, "top:year", null, only4k, portraitOnly, term).first }.getOrDefault(emptyList())
                        }
                        listOf(a.await(), b.await()?.first ?: emptyList(), c.await()?.first ?: emptyList(), o.await(), subs.await()) to
                            (b.await()?.second to c.await()?.second)
                    }
                    if (myId != searchId) return
                    after = res.second.first
                    cOffset = res.second.second ?: cOffset
                    val lists = res.first
                    val mixed = ArrayList<Wall>()
                    val maxLen = lists.maxOf { it.size }
                    for (i in 0 until maxLen) for (l in lists) if (i < l.size) mixed += l[i]
                    page += 1
                    lastPage = if (mixed.isEmpty()) page else page + 1
                    items = mixed
                } else if (source == 2) {
                    val (list, next) = Commons.list(ctopic, qq, if (page == 0) 0 else cOffset, only4k, portraitOnly)
                    if (myId != searchId) return
                    cOffset = next ?: 0
                    page += 1
                    lastPage = if (next == null) page else page + 1
                    items = list
                } else if (source == 1) {
                    val (list, next) = Reddit.list(sub, rsort, if (page == 0) null else after, only4k, portraitOnly, qq)
                    if (myId != searchId) return
                    after = next
                    page += 1
                    lastPage = if (next == null) page else page + 1
                    items = list
                } else {
                    val q = qq.ifBlank { topic }
                    val r = Wallhaven.search(q, sorting, categories(), only4k, page + 1, seed, color, range, portraitOnly)
                    if (myId != searchId) return
                    page = r.page
                    lastPage = r.lastPage
                    if (r.seed != null) seed = r.seed
                    items = r.items
                }
                val known = walls.map { it.id }.toHashSet()
                val fresh = items.filter { it.id !in known }.distinctBy { it.id } // sem repetidas (a grade fecha com ids iguais)
                walls.addAll(fresh)
                added += fresh.size
                tries++
            }
        } catch (e: Exception) {
            error = e.message ?: "Sem conexão"
        } finally {
            loading = false
        }
    }

    fun newSearch() {
        searchId++
        loading = false
        scope.launch { loadMore(reset = true) }
    }

    LaunchedEffect(Unit) { if (request == null) loadMore(reset = true) }
    LaunchedEffect(request) {
        val r = request ?: return@LaunchedEffect
        source = 0
        query = r
        sorting = "relevance"
        onRequestDone()
        newSearch()
    }

    val grid = rememberLazyGridState()
    val nearEnd by remember {
        derivedStateOf {
            val last = grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= grid.layoutInfo.totalItemsCount - 6
        }
    }
    LaunchedEffect(nearEnd, walls.size) {
        if (nearEnd && walls.isNotEmpty() && !loading && error == null) loadMore(reset = false)
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        state = grid,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("MBG Wallpapers", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(if (isActive(ctx)) "Parallax ativo ✓" else "Wallpapers 4K com parallax", fontSize = 13.sp, color = Muted)
                    }
                    TextButton(onClick = onSettings) { Text("Ajustes", color = Accent) }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Buscar em todas as fontes (pode ser em português)") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        focus.clearFocus()
                        if (source == 0 && query.isNotBlank() && sorting == "toplist") sorting = "relevance"
                        Search.remember(prefs, query)
                        recents = Search.recent(prefs)
                        if (source != 5) source = 3
                        newSearch()
                    }),
                    shape = RoundedCornerShape(14.dp),
                )
                if (recents.isNotEmpty()) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Recentes:", color = Muted, fontSize = 12.sp)
                        recents.forEach { r ->
                            FilterChip(selected = query == r, onClick = {
                                query = r
                                if (source != 5) source = 3
                                newSearch()
                            }, label = { Text(r) })
                        }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !animeMode && source != 4 && source != 5, onClick = { animeMode = false; source = 3; newSearch() }, label = { Text("Tudo") })
                    FilterChip(selected = animeMode && source == 3, onClick = { animeMode = true; source = 3; newSearch() }, label = { Text("Anime") })
                    FilterChip(selected = source == 5, onClick = { source = 5; newSearch() }, label = { Text("Logos") })
                    FilterChip(selected = source == 4, onClick = { source = 4; newSearch() }, label = { Text("♥ Favoritos") })
                }
                if (source == 5) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Logos.GROUPS.forEach { g ->
                            FilterChip(selected = lgroup === g, onClick = {
                                lgroup = g
                                litem = g.items[0]
                                query = ""
                                newSearch()
                            }, label = { Text(g.label) })
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        lgroup.items.forEach { it2 ->
                            FilterChip(selected = query.isBlank() && litem == it2, onClick = {
                                litem = it2
                                query = ""
                                newSearch()
                            }, label = { Text(it2.first) })
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = lblack, onClick = { lblack = !lblack; newSearch() },
                            label = { Text(if (lblack) "Fundo preto" else "Qualquer fundo") })
                    }
                    Text("Dica: busque o nome que quiser no campo acima (ex.: \"Ferrari\", \"Halo\") — o app procura a logo.", fontSize = 11.sp, color = Muted)
                }
                if (animeMode && source == 3) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Anime.TOPICS.forEach { t ->
                            FilterChip(selected = query.isBlank() && atopic == t, onClick = {
                                query = ""
                                atopic = t
                                newSearch()
                            }, label = { Text(t.label) })
                        }
                    }
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Estilo:", color = Muted, fontSize = 12.sp)
                        AnimeStyles.ALL.forEach { st ->
                            FilterChip(selected = astyle === st, onClick = { astyle = st; newSearch() }, label = { Text(st.label) })
                        }
                    }
                    Text("Fontes de anime: Wallhaven, Danbooru, Safebooru, Konachan e Reddit · só conteúdo para todos os públicos", fontSize = 11.sp, color = Muted)
                }
                if (!animeMode && (source == 0 || source == 3)) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SORTS.forEach { s ->
                        FilterChip(selected = sorting == s.key, onClick = { sorting = s.key; newSearch() }, label = { Text(s.label) })
                    }
                    if (query.isNotBlank()) {
                        FilterChip(selected = sorting == "relevance", onClick = { sorting = "relevance"; newSearch() }, label = { Text("Relevância") })
                    }
                }
                if (sorting == "toplist") {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RANGES.forEach { (k, l) ->
                            FilterChip(selected = range == k, onClick = { range = k; newSearch() }, label = { Text("Top $l") })
                        }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (TOPICS + Search.MORE_TOPICS).forEach { (l, q) ->
                        FilterChip(selected = query.isBlank() && topic == q, onClick = {
                            query = ""
                            source = 3
                            topic = q
                            newSearch()
                        }, label = { Text(l) })
                    }
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Cor:", color = Muted, fontSize = 13.sp)
                    FilterChip(selected = color == null, onClick = { color = null; newSearch() }, label = { Text("Todas") })
                    COLORS.forEach { c ->
                        val col = Color(android.graphics.Color.parseColor("#$c"))
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(col)
                                .border(
                                    BorderStroke(if (color == c) 3.dp else 1.dp, if (color == c) Accent else Color(0x55FFFFFF)),
                                    CircleShape,
                                )
                                .clickable { color = if (color == c) null else c; newSearch() },
                        )
                    }
                }
                } else if (source == 1) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Reddit.SUBS.forEach { (k, l) ->
                            FilterChip(selected = sub == k, onClick = { sub = k; newSearch() }, label = { Text(l) })
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Reddit.SORTS.forEach { (k, l) ->
                            FilterChip(selected = rsort == k, onClick = { rsort = k; newSearch() }, label = { Text(l) })
                        }
                    }
                } else {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Commons.TOPICS.forEach { (q, l) ->
                            FilterChip(selected = query.isBlank() && ctopic == q, onClick = {
                                query = ""
                                ctopic = q
                                newSearch()
                            }, label = { Text(l) })
                        }
                    }
                    Text("Fotos de uso livre, cortadas para o celular em alta resolução", fontSize = 11.sp, color = Muted)
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !portraitOnly, onClick = { portraitOnly = !portraitOnly; newSearch() },
                        label = { Text(if (portraitOnly) "Só em pé" else "Em pé + deitadas (cortadas)") })
                    Quality.LEVELS.forEachIndexed { i, (h, l) ->
                        FilterChip(selected = quality == i, onClick = {
                            quality = i
                            Quality.minH = h
                            newSearch()
                        }, label = { Text(l) })
                    }
if (source == 0 || source == 3) {
                    FilterChip(selected = general, onClick = { if (anime || people) { general = !general; newSearch() } }, label = { Text("Geral") })
                    FilterChip(selected = anime, onClick = { if (general || people) { anime = !anime; newSearch() } }, label = { Text("Anime") })
                    FilterChip(selected = people, onClick = { if (general || anime) { people = !people; newSearch() } }, label = { Text("Pessoas") })
                    }
                }
            }
        }

        items(walls.distinctBy { it.id }, key = { it.id }) { w ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(9f / 19.3f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(CardBg)
                    .clickable { onSelect(w) },
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(ctx).data(w.thumb).crossfade(true).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Text(
                    when (w.mode) { 1 -> "Encaixada"; 2 -> "Logo gerada"; else -> "${w.width}×${w.height}" },
                    fontSize = 9.sp, color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(5.dp)
                        .background(Color(0x99000000), RoundedCornerShape(6.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                val e = error
                when {
                    loading -> CircularProgressIndicator()
                    e != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(e, color = Muted)
                        TextButton(onClick = { scope.launch { loadMore(reset = walls.isEmpty()) } }) { Text("Tentar de novo") }
                    }
                    walls.isEmpty() && source == 4 -> Text("Nenhum favorito ainda. Toque em ♥ na prévia de um wallpaper.", color = Muted)
                    walls.isEmpty() -> Text("Nada encontrado. Tente outra busca ou escolha QHD+ / Full HD+.", color = Muted)
                    page >= lastPage -> Text("Fim dos resultados", color = Muted)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailScreen(wall: Wall, tilt: TiltSensor, onClose: () -> Unit, onSimilar: () -> Unit = {}) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs.of(ctx) }
    val scope = rememberCoroutineScope()

    var progress by remember(wall.id) { mutableFloatStateOf(0f) }
    var file by remember(wall.id) { mutableStateOf<File?>(null) }
    var scene by remember(wall.id) { mutableStateOf<Scene?>(null) }
    var error by remember(wall.id) { mutableStateOf<String?>(null) }
    var stage by remember(wall.id) { mutableStateOf("") }
    var lockToo by remember { mutableStateOf(false) }
    var target by remember { mutableIntStateOf(2) } // 0 inicial, 1 bloqueio MBG, 2 as duas
    var applying by remember { mutableStateOf(false) }

    var fx by remember { mutableFloatStateOf(0f) }
    var fy by remember { mutableFloatStateOf(0f) }
    var demoStart by remember { mutableLongStateOf(0L) }
    val spring = remember { Spring2D() }
    var showCut by remember { mutableStateOf(false) }
    var useLayers by remember(wall.id) { mutableStateOf(true) }
    var hasMask by remember(wall.id) { mutableStateOf(false) }
    var dims by remember { mutableStateOf(0 to 0) }
    LaunchedEffect(Unit) {
        while (true) {
            val now = withFrameNanos { it }
            val (tx, ty) = demoTarget(demoStart) ?: (tilt.x to tilt.y)
            spring.step(tx, ty, now)
            fx = spring.x
            fy = spring.y
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {},
    ) {
        val wPx = constraints.maxWidth
        val hPx = constraints.maxHeight

        DisposableEffect(wall.id) {
            onDispose {
                // libera a memória dos modelos de IA quando sai da prévia
                AppScope.launch(Dispatchers.Default) {
                    Saliency.release()
                    Inpaint.release()
                }
            }
        }
        LaunchedEffect(wall.id) {
            try {
                val f = File(Photos.previewDir(ctx), "${wall.id}.img")
                Photos.cleanPreviews(ctx, f)
                Wallhaven.download(wall, f) { progress = it }
                file = f
                dims = wPx to hPx
                val layersOn = Prefs.layers(prefs)
                // mostra já a imagem; as camadas chegam em seguida
                scene = withContext(Dispatchers.Default) {
                    Photos.loadScene(f, wPx, hPx, Prefs.intensity(prefs), false)
                }
                if (scene == null) error = "Não foi possível abrir a imagem"
                if (!layersOn) {
                    stage = "Camadas desligadas — ligue em Ajustes > Camadas"
                } else {
                    stage = "Analisando a profundidade…"
                    Depth.makeDepth(ctx, f) { stage = it }
                    stage = "Separando o objeto principal…"
                    val subj = Depth.makeMask(ctx, f) { stage = it }
                    val subjWhy = Depth.lastError
                    stage = "Montando as camadas…"
                    val mid = Depth.makeLayers(ctx, f)
                    if (subj || mid) {
                        stage = "Redesenhando o fundo atrás do objeto…"
                        Depth.makeFill(ctx, f)
                    }
                    scene = withContext(Dispatchers.Default) {
                        Photos.loadScene(f, wPx, hPx, Prefs.intensity(prefs), useLayers, depthAmt = Prefs.depthAmt(prefs))
                    }
                    val n = scene?.layerCount ?: 1
                    hasMask = n > 1
                    stage = when {
                        n >= 3 -> "3 camadas: fundo, meio e objeto principal"
                        subj -> "2 camadas: fundo e objeto principal"
                        mid -> "2 camadas: fundo e cenário próximo"
                        else -> "Sem camadas nítidas nesta imagem (${subjWhy ?: "nenhum objeto claro"}) — a imagem desliza inteira"
                    }
                }
            } catch (e: Exception) {
                error = "Falha ao baixar: ${e.message}"
            }
        }

        AsyncImage(
            model = ImageRequest.Builder(ctx).data(wall.thumb).build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        val s = scene
        if (s != null) {
            Canvas(Modifier.fillMaxSize()) {
                drawIntoCanvas {
                    val w = size.width.toInt()
                    val h = size.height.toInt()
                    val r3 = Prefs.rot3d(prefs)
                    if (showCut && s.layerCount > 1) {
                        // fundo escurecido + objeto separado aceso
                        s.draw(it.nativeCanvas, fx, fy, w, h, to = 1, rot3d = r3)
                        it.nativeCanvas.drawColor(0xC8000000.toInt())
                        s.draw(it.nativeCanvas, fx, fy, w, h, from = 1, clear = false, rot3d = r3)
                    } else {
                        s.draw(it.nativeCanvas, fx, fy, w, h, rot3d = r3)
                    }
                }
            }
            if (showCut) {
                Text(
                    if (s.layerCount > 1) "Objeto separado (aceso) · fundo escurecido"
                    else "Nenhum objeto foi separado nesta imagem",
                    color = Color.White, fontSize = 13.sp,
                    modifier = Modifier.align(Alignment.Center)
                        .background(Color(0x99000000), RoundedCornerShape(10.dp)).padding(8.dp),
                )
            }
        }

        TextButton(
            onClick = onClose,
            modifier = Modifier.align(Alignment.TopStart).padding(top = 28.dp, start = 8.dp)
                .background(Color(0x88000000), RoundedCornerShape(20.dp)),
        ) { Text("‹ Voltar", color = Color.White) }
        var fav by remember(wall.id) { mutableStateOf(Favorites.isFav(prefs, wall.id)) }
        TextButton(
            onClick = { fav = Favorites.toggle(prefs, wall) },
            modifier = Modifier.align(Alignment.TopStart).padding(top = 80.dp, start = 8.dp)
                .background(if (fav) Accent else Color(0x88000000), RoundedCornerShape(20.dp)),
        ) { Text(if (fav) "♥ Salvo" else "♡ Favoritar", color = Color.White) }
        TextButton(
            onClick = { demoStart = System.currentTimeMillis() },
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 28.dp, end = 8.dp)
                .background(Color(0x88000000), RoundedCornerShape(20.dp)),
        ) { Text("▶ Demonstrar", color = Color.White) }
        TextButton(
            onClick = { showCut = !showCut },
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 80.dp, end = 8.dp)
                .background(if (showCut) Accent else Color(0x88000000), RoundedCornerShape(20.dp)),
        ) { Text(if (showCut) "Ver imagem" else "Ver recorte", color = Color.White) }
        if (!wall.id.contains('_')) {
            TextButton(
                onClick = onSimilar,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 132.dp, end = 8.dp)
                    .background(Color(0x88000000), RoundedCornerShape(20.dp)),
            ) { Text("Mais parecidos", color = Color.White) }
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color(0xCC0B0B10))
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Text("${wall.width} × ${wall.height}" + if (wall.fileSize > 0) " · ${mb(wall.fileSize)}" else "", color = Color.White, fontWeight = FontWeight.SemiBold)
            val e = error
            when {
                e != null -> Text(e, color = Color(0xFFFF8A80), fontSize = 13.sp)
                s == null && stage.isNotEmpty() -> {
                    Text(stage, color = Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                s == null -> {
                    Text("Baixando em resolução original… ${(progress * 100).toInt()}%", color = Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                }
                else -> Text(
                    "Incline o celular para ver o efeito" + if (stage.isNotEmpty()) " · $stage" else "",
                    color = Muted, fontSize = 13.sp,
                )
            }
            Spacer(Modifier.height(8.dp))
            if (hasMask) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable {
                    useLayers = !useLayers
                    val f = file
                    if (f != null) scope.launch {
                        val (pw, ph) = dims
                        scene = withContext(Dispatchers.Default) {
                            Photos.loadScene(f, pw, ph, Prefs.intensity(prefs), useLayers, depthAmt = Prefs.depthAmt(prefs))
                        }
                    }
                }) {
                    Checkbox(checked = useLayers, onCheckedChange = null)
                    Text("Usar camadas nesta imagem (desmarcado: a imagem desliza inteira)", color = Color.White, fontSize = 13.sp)
                }
            }
            Text("Aplicar em:", color = Color.White, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Tela inicial", "Bloqueio", "As duas").forEachIndexed { i, label ->
                    FilterChip(selected = target == i, onClick = { target = i }, label = { Text(label) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { lockToo = !lockToo }) {
                Checkbox(checked = lockToo, onCheckedChange = { lockToo = it })
                Text("Também no bloqueio da Samsung (imagem parada)", color = Color.White, fontSize = 13.sp)
            }
            Button(
                enabled = file != null && s != null && !applying,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                onClick = {
                    val f = file ?: return@Button
                    applying = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                if (target != 1) Photos.setCurrent(ctx, f, useLayers)
                                if (target == 1) Photos.setLock(ctx, f, useLayers)
                                if (lockToo) {
                                    FileInputStream(f).use {
                                        WallpaperManager.getInstance(ctx).setStream(it, null, true, WallpaperManager.FLAG_LOCK)
                                    }
                                }
                            }
                            val ed = prefs.edit()
                            if (target != 1) ed.putLong(Prefs.PHOTO, System.currentTimeMillis()).putString(Prefs.HOME_ID, wall.id)
                            if (target == 2) ed.putInt(Prefs.LOCK_MODE, 0)
                            if (target == 1) {
                                ed.putString(Prefs.LOCK_ID, wall.id)
                                if (Prefs.lockMode(prefs) == 0) ed.putInt(Prefs.LOCK_MODE, 2)
                            }
                            ed.commit()
                            LockLink.onLockChanged(ctx)
                            if (target == 0 && Prefs.lockMode(prefs) == 1) {
                                val app = ctx.applicationContext
                                Toast.makeText(ctx, "Escolhendo um bloqueio que combina…", Toast.LENGTH_SHORT).show()
                                AppScope.launch {
                                    val ok = runCatching { LockLink.autoMatch(app, wall.id) }.getOrDefault(false)
                                    Toast.makeText(app, if (ok) "Bloqueio combinando aplicado" else "Não achei um bloqueio parecido", Toast.LENGTH_SHORT).show()
                                }
                            }
                            when {
                                target != 1 && !isActive(ctx) -> openLivePicker(ctx)
                                target != 0 && !Prefs.lockOn(prefs) ->
                                    Toast.makeText(ctx, "Aplicado! Ative a tela de bloqueio na aba Bloqueio.", Toast.LENGTH_LONG).show()
                                else -> Toast.makeText(ctx, "Aplicado!", Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: Exception) {
                            Toast.makeText(ctx, "Erro: ${e.message}", Toast.LENGTH_LONG).show()
                        } finally {
                            applying = false
                        }
                    }
                },
            ) { Text(if (applying) "Aplicando…" else "Aplicar com parallax", fontSize = 16.sp) }
            Spacer(Modifier.height(18.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsDialog(tilt: TiltSensor, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs.of(ctx) }
    val scope = rememberCoroutineScope()

    var intensity by remember { mutableFloatStateOf(Prefs.intensity(prefs)) }
    var recenter by remember { mutableFloatStateOf(Prefs.recenter(prefs)) }
    var scroll by remember { mutableStateOf(Prefs.scroll(prefs)) }
    var layers by remember { mutableStateOf(Prefs.layers(prefs)) }
    var effect by remember { mutableIntStateOf(Prefs.effect(prefs)) }
    var zoomWake by remember { mutableStateOf(Prefs.zoomWake(prefs)) }
    var depthAmt by remember { mutableFloatStateOf(Prefs.depthAmt(prefs)) }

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

    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text("Fechar") } },
        title = { Text("Ajustes") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Intensidade do efeito: ${(intensity * 100).toInt()}%")
                Slider(
                    value = intensity, onValueChange = { intensity = it }, valueRange = 0.4f..2f,
                    onValueChangeFinished = { prefs.edit().putFloat(Prefs.INTENSITY, intensity).apply() },
                )
                Text("Volta ao centro: " + when {
                    recenter < 0.5f -> "lenta"
                    recenter < 1.5f -> "normal"
                    else -> "rápida"
                })
                Slider(
                    value = recenter, onValueChange = { recenter = it; tilt.recenter = it }, valueRange = 0.2f..3f,
                    onValueChangeFinished = { prefs.edit().putFloat(Prefs.RECENTER, recenter).apply() },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Mexer ao trocar de página")
                        Text("Só em launchers que avisam a rolagem (ex.: Nova)", fontSize = 11.sp, color = Muted)
                    }
                    Switch(checked = scroll, onCheckedChange = {
                        scroll = it
                        prefs.edit().putBoolean(Prefs.SCROLL, it).apply()
                    })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Camadas")
                        Text("Fundo, meio e objeto deslizam separados, como nos iPhones antigos", fontSize = 11.sp, color = Muted)
                    }
                    Switch(checked = layers, onCheckedChange = {
                        layers = it
                        prefs.edit().putBoolean(Prefs.LAYERS, it).apply()
                        if (it) {
                            val app = ctx.applicationContext
                            AppScope.launch {
                                // cria as camadas dos wallpapers que já estão aplicados
                                for (f in listOf(Photos.currentFile(app), Photos.lockFile(app))) {
                                    runCatching { Depth.makeDepth(app, f) }
                                    runCatching { Depth.makeMask(app, f) }
                                    runCatching { Depth.makeLayers(app, f) }
                                    runCatching { Depth.makeFill(app, f) }
                                }
                                Prefs.of(app).edit()
                                    .putLong(Prefs.PHOTO, System.currentTimeMillis())
                                    .putLong(Prefs.LOCK_VER, System.currentTimeMillis())
                                    .apply()
                            }
                        }
                    })
                }
                Spacer(Modifier.height(10.dp))
                Text("Estilo do efeito")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Deslizar", "3D (perspectiva)").forEachIndexed { i, l ->
                        FilterChip(selected = effect == i, onClick = {
                            effect = i
                            prefs.edit().putInt(Prefs.EFFECT, i).apply()
                        }, label = { Text(l) })
                    }
                }
                Text("Separação entre as camadas: " + when {
                    depthAmt < 0.25f -> "mínima"
                    depthAmt < 0.5f -> "suave"
                    depthAmt < 0.8f -> "média"
                    else -> "forte"
                })
                Slider(
                    value = depthAmt, onValueChange = { depthAmt = it }, valueRange = 0f..1f,
                    onValueChangeFinished = { prefs.edit().putFloat(Prefs.DEPTH_AMT, depthAmt).apply() },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Zoom suave ao ligar a tela e desbloquear", modifier = Modifier.weight(1f))
                    Switch(checked = zoomWake, onCheckedChange = {
                        zoomWake = it
                        prefs.edit().putBoolean(Prefs.ZOOM_WAKE, it).apply()
                    })
                }
                Spacer(Modifier.height(14.dp))
                Text("Versão $current", fontWeight = FontWeight.SemiBold)
                Text(updStatus, fontSize = 13.sp, color = Muted)
                val p = progress
                if (p != null) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                Spacer(Modifier.height(6.dp))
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
                                        val f = Updater.download(ctx) { v -> progress = v }
                                        progress = null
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
                Spacer(Modifier.height(8.dp))
                Text("Imagens: Wallhaven, Reddit, Wikimedia Commons e Openverse", fontSize = 11.sp, color = Muted)
            }
        },
    )
}

/** Movimento automático para mostrar as camadas sem precisar inclinar o celular. */
fun demoTarget(start: Long): Pair<Float, Float>? {
    if (start == 0L) return null
    val t = (System.currentTimeMillis() - start) / 1000f
    if (t > 4f) return null
    val a = t * 2f * Math.PI.toFloat() / 1.6f
    return kotlin.math.sin(a) * 0.95f to kotlin.math.sin(a * 0.5f) * 0.45f
}

/** Comunidades usadas na busca "Todas as fontes". */
private const val ALL_SUBS = "MobileWallpaper+wallpaper+wallpapers+Amoledbackgrounds+iphonewallpapers+VerticalWallpapers+EarthPorn+ImaginaryLandscapes"
