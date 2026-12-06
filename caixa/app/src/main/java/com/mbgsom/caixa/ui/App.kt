package com.mbgsom.caixa.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mbgsom.caixa.Caixa
import com.mbgsom.caixa.Conexao
import com.mbgsom.caixa.Estado
import com.mbgsom.caixa.Generos
import com.mbgsom.caixa.MusicaListener
import kotlin.math.roundToInt

private enum class Aba(val titulo: String, val icone: ImageVector) {
    PLAYER("Player", Icons.Filled.MusicNote),
    EQ("Equalizador", Icons.Filled.Tune),
    MASCOTE("Mascote", Icons.Filled.Face),
}

@Composable
fun App() {
    val e by Caixa.estado.collectAsStateWithLifecycle()
    var aba by remember { mutableStateOf(Aba.PLAYER) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { Topo(e) },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                Aba.entries.forEach { a ->
                    NavigationBarItem(
                        selected = aba == a,
                        onClick = { aba = a },
                        icon = { Icon(a.icone, null) },
                        label = { Text(a.titulo) },
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (aba) {
                Aba.PLAYER -> TelaPlayer(e)
                Aba.EQ -> TelaEq(e)
                Aba.MASCOTE -> TelaMascote(e)
            }
        }
    }
}

// ---------------------------------------------------------------- topo
@Composable
private fun Topo(e: Estado) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(e.nome, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            val (txt, cor) = when (e.conexao) {
                Conexao.CONECTADO -> "Conectado à caixa" to Color(0xFF3DDC84)
                Conexao.CONECTANDO -> "Conectando…" to Color(0xFFFFC107)
                Conexao.PROCURANDO -> "Procurando a caixa…" to Color(0xFFFFC107)
                Conexao.DESCONECTADO -> "Desconectado" to Color(0xFFFF5252)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(cor))
                Spacer(Modifier.width(6.dp))
                Text(txt, fontSize = 13.sp, color = Color.Gray)
            }
        }
        if (e.conexao == Conexao.DESCONECTADO)
            Button(onClick = { Caixa.conectar() }) { Text("Conectar") }
    }
}

// ---------------------------------------------------------------- player
private val NOMES_CLIMA = listOf("Normal", "Animada", "Pesada", "Calma")

@Composable
private fun TelaPlayer(e: Estado) {
    Column(
        Modifier.fillMaxSize().padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Cartao {
            Text(
                if (e.titulo.isBlank() || e.titulo == "Not Provided") "Nada tocando" else e.titulo,
                fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(e.artista, color = Color.Gray, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Etiqueta(if (e.btCelular) "Bluetooth da música: ligado" else "Bluetooth da música: desligado")
            }
            Spacer(Modifier.height(6.dp))
            Row {
                Etiqueta("Clima: ${NOMES_CLIMA.getOrElse(e.clima) { "?" }}" + if (e.bpm > 0) " · ${e.bpm} BPM" else "")
                Spacer(Modifier.width(6.dp))
                if (e.genero.isNotBlank()) Etiqueta("Gênero: ${e.genero}")
            }
            Spacer(Modifier.height(14.dp))
            Medidor("Sub", e.lvlSub)
            Medidor("Médio", e.lvlPrin)
        }

        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            BotaoRedondo(Icons.Filled.SkipPrevious, 56) { Caixa.enviar("PREV") }
            BotaoRedondo(if (e.tocando) Icons.Filled.Pause else Icons.Filled.PlayArrow, 76, destaque = true) {
                Caixa.enviar(if (e.tocando) "PAUSE" else "PLAY")
            }
            BotaoRedondo(Icons.Filled.SkipNext, 56) { Caixa.enviar("NEXT") }
        }

        Spacer(Modifier.height(24.dp))
        Cartao {
            ControleSlider("Volume", e.volume, 0..100, "%") { Caixa.enviar("VOL $it") }
        }
    }
}

@Composable
private fun Medidor(nome: String, nivel: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
        Text(nome, Modifier.width(52.dp), fontSize = 12.sp, color = Color.Gray)
        LinearProgressIndicator(
            progress = { nivel.coerceIn(0, 100) / 100f },
            modifier = Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)),
        )
    }
}

// ---------------------------------------------------------------- equalizador
private val BANDAS = listOf("31 Hz", "62 Hz", "125 Hz", "250 Hz", "500 Hz", "1 kHz", "2 kHz", "4 kHz", "8 kHz", "16 kHz")

@Composable
private fun TelaEq(e: Estado) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Cartao {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Equalizador", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { for (b in 0..9) Caixa.enviar("EQ $b 0") }) { Text("Zerar") }
                }
                BANDAS.forEachIndexed { b, nome ->
                    ControleSlider(nome, e.eq[b], -12..12, " dB", compacto = true) { Caixa.enviar("EQ $b $it") }
                }
            }
        }
        item {
            Cartao {
                Text("Sub e médio", fontWeight = FontWeight.Bold)
                ControleSlider("Corte sub / médio", e.corte, 40..200, " Hz") { Caixa.enviar("CORTE $it") }
                ControleSlider("Nível do sub", e.sub, -12..12, " dB") { Caixa.enviar("SUB $it") }
                ControleSlider("Nível do médio", e.prin, -20..6, " dB") { Caixa.enviar("PRIN $it") }
                Chave("Inverter fase do sub", e.faseInvertida) { Caixa.enviar("FASE ${if (it) 1 else 0}") }
                Chave("Cortar graves do médio", e.passaAlta) { Caixa.enviar("PA ${if (it) 1 else 0}") }
            }
        }
        item {
            Cartao {
                Text("Proteção", fontWeight = FontWeight.Bold)
                ControleSlider("Folga (mais = mais limpo e mais baixo)", e.folga, 0..20, " dB") { Caixa.enviar("FOLGA $it") }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

// ---------------------------------------------------------------- mascote
private val CORES = listOf(
    Triple(0, 220, 255), Triple(0, 255, 120), Triple(255, 40, 150), Triple(170, 80, 255),
    Triple(255, 140, 0), Triple(255, 40, 40), Triple(255, 220, 0), Triple(255, 255, 255),
)
private val EXPRESSOES = listOf(
    "feliz" to "Feliz", "bravo" to "Bravo", "triste" to "Triste",
    "surpreso" to "Surpreso", "piscar" to "Piscar", "dormindo" to "Dormir", "normal" to "Normal",
)

private val ACESSORIOS = listOf(
    "auto" to "Automático", "nenhum" to "Nenhum",
    "bone" to "Boné (rap)", "cowboy" to "Chapéu + fivela (sertanejo)", "gaucho" to "Gaúcho + cuia",
    "couro" to "Chapéu de couro (forró)", "panama" to "Panamá (samba)", "boina" to "Boina (MPB/jazz)",
    "rasta" to "Gorro rasta (reggae)", "fones" to "Fones neon (eletrônica)", "oculos" to "Óculos + corrente (funk)",
    "aureola" to "Auréola (gospel)", "chifres" to "Chifres (rock)", "coracoes" to "Corações (romântica)",
    "estrelas" to "Brilhos (pop)", "tiroles" to "Chapéu tirolês (bandinha)",
)
private val CORRECOES = listOf("Gaucha" to "Gaúcha", "Bandinha" to "Bandinha", "Sertanejo" to "Sertanejo",
    "Forro" to "Forró", "Funk" to "Funk", "Hip-Hop/Rap" to "Rap", "Pagode" to "Pagode", "Rock" to "Rock",
    "Gospel" to "Gospel", "Eletronica" to "Eletrônica", "Pop" to "Pop", "Romantica" to "Romântica")

@Composable
private fun TelaMascote(e: Estado) {
    val ctx = LocalContext.current
    var nome by remember(e.nome) { mutableStateOf(e.nome) }
    var acesso by remember { mutableStateOf(MusicaListener.acessoLiberado(ctx)) }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Cartao {
                Text("Nome do mascote", fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(nome, { if (it.length <= 20) nome = it }, Modifier.weight(1f), singleLine = true)
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { Caixa.enviar("NOME ${nome.trim()}") }) { Text("Salvar") }
                }
            }
        }
        item {
            Cartao {
                Text("Expressões", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                LazyVerticalGrid(GridCells.Fixed(3), Modifier.heightIn(max = 200.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(EXPRESSOES) { (cmd, txt) ->
                        FilledTonalButton(onClick = { Caixa.enviar("EXPR $cmd") }) { Text(txt) }
                    }
                }
            }
        }
        item {
            Cartao {
                Text("Acessório", fontWeight = FontWeight.Bold)
                Text(
                    "No automático ele troca sozinho conforme o gênero da música." +
                        (if (e.acessAtual != "nenhum") " Agora: ${ACESSORIOS.firstOrNull { it.first == e.acessAtual }?.second ?: e.acessAtual}" else ""),
                    fontSize = 13.sp, color = Color.Gray,
                )
                Spacer(Modifier.height(8.dp))
                LazyVerticalGrid(GridCells.Fixed(2), Modifier.heightIn(max = 460.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ACESSORIOS) { (cmd, txt) ->
                        if (cmd == e.acess) Button(onClick = { Caixa.enviar("ACESS $cmd") }) { Text(txt, fontSize = 12.sp, maxLines = 2) }
                        else OutlinedButton(onClick = { Caixa.enviar("ACESS $cmd") }) { Text(txt, fontSize = 12.sp, maxLines = 2) }
                    }
                }
            }
        }
        item {
            Cartao {
                Text("Cor dos olhos", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CORES.forEach { c ->
                        val sel = c == e.cor
                        Box(
                            Modifier.size(32.dp).clip(CircleShape)
                                .background(Color(c.first, c.second, c.third))
                                .border(if (sel) 3.dp else 0.dp, Color.White, CircleShape)
                                .clickable { Caixa.enviar("COR ${c.first} ${c.second} ${c.third}") }
                        )
                    }
                }
            }
        }
        item {
            Cartao {
                Text("Comportamento", fontWeight = FontWeight.Bold)
                ControleSlider("Reação à música", e.reacao, 0..100, "%") { Caixa.enviar("REACAO $it") }
                ControleSlider("Brilho da tela", e.brilho, 5..100, "%") { Caixa.enviar("BRILHO $it") }
                ControleSlider("Dormir sem música (0 = nunca)", e.dormirMin, 0..10, " min") { Caixa.enviar("DORMIR $it") }
            }
        }
        item {
            Cartao {
                Text("Gênero da música", fontWeight = FontWeight.Bold)
                Text(
                    "O app vê a música que está tocando (YouTube Music, Spotify…), descobre o gênero pela internet " +
                        "do celular e o mascote muda a animação. Sem internet, ele usa o clima pelo som.",
                    fontSize = 13.sp, color = Color.Gray,
                )
                Spacer(Modifier.height(8.dp))
                if (acesso) {
                    Etiqueta(if (e.genero.isBlank()) "Ativo — esperando a próxima música" else "Gênero atual: ${e.genero}")
                    if (e.artistaCelular.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text("Errou? Escolha o gênero de ${e.artistaCelular} (fica salvo pra esse artista):",
                            fontSize = 13.sp, color = Color.Gray)
                        Spacer(Modifier.height(6.dp))
                        LazyVerticalGrid(GridCells.Fixed(3), Modifier.heightIn(max = 220.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(CORRECOES) { (g, txt) ->
                                OutlinedButton(onClick = {
                                    Generos.corrigir(ctx, e.artistaCelular, g)
                                    Caixa.informarGenero(g)
                                }, contentPadding = PaddingValues(4.dp)) { Text(txt, fontSize = 12.sp) }
                            }
                        }
                        TextButton(onClick = {
                            Generos.corrigir(ctx, e.artistaCelular, null)
                            Caixa.informarGenero("")
                        }) { Text("Voltar ao automático pra esse artista") }
                    }
                } else {
                    Button(onClick = {
                        ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }) { Text("Liberar acesso às notificações") }
                    TextButton(onClick = { acesso = MusicaListener.acessoLiberado(ctx) }) { Text("Já liberei") }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

// ---------------------------------------------------------------- componentes
@Composable
private fun Cartao(conteudo: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface).padding(18.dp),
        content = conteudo,
    )
}

@Composable
private fun Etiqueta(txt: String) {
    Text(
        txt, fontSize = 12.sp,
        modifier = Modifier.clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

@Composable
private fun BotaoRedondo(icone: ImageVector, tam: Int, destaque: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(tam.dp).clip(CircleShape)
            .background(if (destaque) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icone, null, Modifier.size((tam * 0.5).dp),
            tint = if (destaque) MaterialTheme.colorScheme.onPrimary else Color.White)
    }
}

/** Slider que mostra o valor da caixa e so envia quando o dedo solta. */
@Composable
private fun ControleSlider(
    nome: String, valor: Int, faixa: IntRange, unidade: String,
    compacto: Boolean = false, enviar: (Int) -> Unit,
) {
    var local by remember(valor) { mutableFloatStateOf(valor.toFloat()) }
    Column(Modifier.padding(vertical = if (compacto) 0.dp else 4.dp)) {
        Row {
            Text(nome, Modifier.weight(1f), fontSize = 14.sp)
            Text("${local.roundToInt()}$unidade", fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = local,
            onValueChange = { local = it },
            onValueChangeFinished = { enviar(local.roundToInt()) },
            valueRange = faixa.first.toFloat()..faixa.last.toFloat(),
            steps = (faixa.last - faixa.first - 1).coerceIn(0, 200),
        )
    }
}

@Composable
private fun Chave(nome: String, valor: Boolean, mudar: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(nome, Modifier.weight(1f), fontSize = 14.sp)
        Switch(checked = valor, onCheckedChange = mudar)
    }
}
