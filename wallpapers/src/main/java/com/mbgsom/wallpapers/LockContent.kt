package com.mbgsom.wallpapers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PT = Locale("pt", "BR")

/**
 * Desenha a tela de bloqueio: wallpaper com parallax + relógio que "flutua" por cima.
 * scale = 1 na tela de verdade; menor na prévia do editor.
 */
@Composable
fun LockContent(
    scene: Scene?,
    style: ClockStyle,
    colors: WallColors?,
    fx: Float,
    fy: Float,
    scale: Float,
    battery: Int?,
    modifier: Modifier = Modifier,
    showHint: Boolean = true,
    hint: String = "Arraste para cima para desbloquear",
    fingerprintY: Float? = null,
    showClock: Boolean = true,
    rot3d: Float = 0f,
) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(style.seconds) {
        while (true) {
            now = LocalDateTime.now()
            val t = System.currentTimeMillis()
            delay(if (style.seconds) 1000 - t % 1000 else 60000 - t % 60000)
        }
    }

    val clockColor = remember(colors, style.autoColor, style.color, style.posY) {
        Color(if (style.autoColor) colors?.autoClockColor(style.posY) ?: 0xFFFFFFFF.toInt() else style.color)
    }
    val darkText = clockColor.red + clockColor.green + clockColor.blue < 1.2f
    val shadow = if (style.shadow) {
        Shadow(
            color = if (darkText) Color(0x55FFFFFF) else Color(0x88000000),
            offset = Offset(0f, 2f * scale),
            blurRadius = 14f * scale,
        )
    } else null

    val font = CLOCK_FONTS[style.font.coerceIn(0, CLOCK_FONTS.size - 1)]
    val textAlign = when (style.align) { 0 -> TextAlign.Start; 2 -> TextAlign.End; else -> TextAlign.Center }
    val hAlign = when (style.align) { 0 -> Alignment.Start; 2 -> Alignment.End; else -> Alignment.CenterHorizontally }

    val bigStyle = TextStyle(
        fontFamily = font.family,
        fontWeight = font.weight,
        fontSize = (style.size * scale).sp,
        lineHeight = (style.size * scale * 0.98f).sp,
        color = clockColor,
        shadow = shadow,
        textAlign = textAlign,
    )
    val smallStyle = TextStyle(
        fontSize = (17f * scale).sp,
        color = clockColor,
        shadow = shadow,
        textAlign = textAlign,
    )

    val hh = now.format(DateTimeFormatter.ofPattern(if (style.h24) "HH" else "h"))
    val mm = now.format(DateTimeFormatter.ofPattern("mm"))
    val ss = now.format(DateTimeFormatter.ofPattern("ss"))
    val date = now.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", PT))
        .replaceFirstChar { it.titlecase(PT) }

    val shiftPx = with(LocalDensity.current) { (36.dp * scale).toPx() }

    BoxWithConstraints(modifier.background(Color.Black)) {
        // com camadas e "relógio atrás": fundo -> relógio -> objeto
        val split = scene != null && style.behind && scene.layerCount > 1
        Canvas(Modifier.fillMaxSize()) {
            val s = scene
            if (s != null) drawIntoCanvas {
                s.draw(it.nativeCanvas, fx, fy, size.width.toInt(), size.height.toInt(), to = if (split) s.layerCount - 1 else s.layerCount, rot3d = rot3d)
            }
        }

        if (showClock) Column(
            horizontalAlignment = hAlign,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = maxHeight * 0.72f * style.posY.coerceIn(0f, 1f) + 24.dp * scale)
                .padding(horizontal = 26.dp * scale)
                .graphicsLayer {
                    translationX = -fx.coerceIn(-1f, 1f) * shiftPx * style.depth
                    translationY = -fy.coerceIn(-1f, 1f) * shiftPx * style.depth
                },
        ) {
            if (style.showDate) Text(date, style = smallStyle, modifier = Modifier.fillMaxWidth())
            if (style.stacked) {
                Text(hh, style = bigStyle, modifier = Modifier.fillMaxWidth())
                Text(mm, style = bigStyle, modifier = Modifier.fillMaxWidth())
                if (style.seconds) Text(ss, style = bigStyle.copy(fontSize = (style.size * scale * 0.4f).sp), modifier = Modifier.fillMaxWidth())
            } else {
                val text = if (style.seconds) "$hh:$mm:$ss" else "$hh:$mm"
                Text(text, style = bigStyle, modifier = Modifier.fillMaxWidth())
            }
        }

        if (split) {
            Canvas(Modifier.fillMaxSize()) {
                val s = scene
                if (s != null) drawIntoCanvas {
                    s.draw(it.nativeCanvas, fx, fy, size.width.toInt(), size.height.toInt(), from = s.layerCount - 1, clear = false, rot3d = rot3d)
                }
            }
        }

        if (fingerprintY != null) {
            val ring = clockColor.copy(alpha = 0.85f)
            Canvas(Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height * fingerprintY
                val r = 26.dp.toPx() * scale
                val st = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx() * scale)
                drawCircle(Color(0x33000000), radius = r * 1.25f, center = Offset(cx, cy))
                drawCircle(ring, radius = r, center = Offset(cx, cy), style = st)
                for (k in 1..3) {
                    val rr = r * (0.25f + 0.2f * k)
                    drawArc(
                        ring, startAngle = 200f, sweepAngle = 140f, useCenter = false,
                        topLeft = Offset(cx - rr, cy - rr), size = androidx.compose.ui.geometry.Size(rr * 2, rr * 2), style = st,
                    )
                    drawArc(
                        ring, startAngle = 20f, sweepAngle = 140f, useCenter = false,
                        topLeft = Offset(cx - rr, cy - rr), size = androidx.compose.ui.geometry.Size(rr * 2, rr * 2), style = st,
                    )
                }
            }
        }

        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 34.dp * scale)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (style.showBattery && battery != null) {
                    Text("⚡ $battery%", style = smallStyle.copy(fontSize = (14f * scale).sp, textAlign = TextAlign.Center))
                }
                if (showHint) {
                    Text("︿", style = smallStyle.copy(fontSize = (20f * scale).sp, textAlign = TextAlign.Center))
                    Text(
                        hint,
                        style = smallStyle.copy(fontSize = (13f * scale).sp, textAlign = TextAlign.Center),
                    )
                }
            }
        }
    }
}
