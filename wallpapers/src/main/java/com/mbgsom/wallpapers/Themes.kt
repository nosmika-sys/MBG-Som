package com.mbgsom.wallpapers

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import java.util.Random

private fun c(hex: Long): Int = hex.toInt()
private fun ints(vararg hex: Long) = IntArray(hex.size) { hex[it].toInt() }

class WallTheme(
    val id: String,
    val name: String,
    val subtitle: String,
    val build: (Painter) -> List<Layer>,
)

object Themes {

    val all: List<WallTheme> = listOf(
        WallTheme("sunset", "Pôr do Sol", "Montanhas em camadas", ::sunset),
        WallTheme("space", "Espaço", "Planeta com anel e estrelas", ::space),
        WallTheme("neon", "Cidade Neon", "Synthwave à noite", ::neon),
        WallTheme("forest", "Floresta", "Pinheiros na neblina", ::forest),
        WallTheme("aurora", "Aurora", "Aurora boreal na neve", ::aurora),
        WallTheme("amoled", "AMOLED", "Preto puro, economiza bateria", ::amoled),
    )

    fun byId(id: String?): WallTheme = all.firstOrNull { it.id == id } ?: all[0]

    /** Gera as camadas. intensity muda a sobra (o quanto pode mexer). */
    fun buildScene(theme: WallTheme, w: Int, h: Int, intensity: Float): Scene {
        val m = (0.055f * w * intensity).toInt().coerceAtLeast(4)
        val p = Painter(w, h, m)
        return Scene(theme.build(p), w, h, m)
    }

    // ---------------------------------------------------------------- temas

    private fun sunset(p: Painter): List<Layer> = listOf(
        p.layer(0.08f) { cv ->
            p.sky(cv, ints(0xFF1B1036, 0xFF4A1E5C, 0xFFB8466A, 0xFFF2765A, 0xFFFFC66D), floatArrayOf(0f, 0.3f, 0.5f, 0.6f, 0.68f))
            p.stars(cv, 70, 11, 0.8f, 1.8f, maxY = 0.3f)
        },
        p.layer(0.22f) { cv ->
            val cx = p.x(0.5f); val cy = p.y(0.56f); val r = 0.13f * p.w
            p.glow(cv, cx, cy, r * 4f, c(0x66FFB36B))
            p.glow(cv, cx, cy, r * 1.8f, c(0x99FFD58A))
            cv.drawCircle(cx, cy, r, p.vGradient(cy - r, cy + r, ints(0xFFFFF4C2, 0xFFFFB35C)))
        },
        p.layer(0.38f) { cv -> p.ridge(cv, 0.60f, 0.07f, 3, p.fill(c(0xFFA0527A))) },
        p.layer(0.55f) { cv -> p.ridge(cv, 0.67f, 0.08f, 7, p.fill(c(0xFF6E3360))) },
        p.layer(0.75f) { cv -> p.ridge(cv, 0.75f, 0.07f, 19, p.fill(c(0xFF401C47)), rough = 1.6f) },
        p.layer(1.0f) { cv ->
            p.ridge(cv, 0.86f, 0.05f, 23, p.fill(c(0xFF170A1F)))
            p.pineRow(cv, 0.93f, 0.05f, 0.11f, c(0xFF0E0614), 5, gap = 0.05f)
        },
    )

    private fun space(p: Painter): List<Layer> = listOf(
        p.layer(0.04f) { cv ->
            p.sky(cv, ints(0xFF02010A, 0xFF080A24, 0xFF0B0B2B))
            p.glow(cv, p.x(0.25f), p.y(0.3f), 0.7f * p.w, c(0x553A1C7A))
            p.glow(cv, p.x(0.8f), p.y(0.18f), 0.5f * p.w, c(0x44137A8C))
            p.glow(cv, p.x(0.4f), p.y(0.55f), 0.6f * p.w, c(0x33A0207A))
        },
        p.layer(0.18f) { cv -> p.stars(cv, 450, 2, 0.6f, 1.4f) },
        p.layer(0.42f) { cv -> p.stars(cv, 90, 9, 1.4f, 3.2f, color = c(0xFFDDE8FF)) },
        p.layer(0.8f) { cv ->
            val cx = p.x(0.68f); val cy = p.y(0.68f); val r = 0.3f * p.w
            p.glow(cv, cx, cy, r * 1.5f, c(0x334F8BFF))
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 0.035f * p.w; color = c(0xCCE6C79A)
            }
            val ring2 = Paint(ring).apply { strokeWidth = 0.012f * p.w; color = c(0x99FFE7C4) }
            val oval = RectF(cx - r * 1.75f, cy - r * 0.42f, cx + r * 1.75f, cy + r * 0.42f)
            val oval2 = RectF(cx - r * 1.5f, cy - r * 0.34f, cx + r * 1.5f, cy + r * 0.34f)
            cv.save(); cv.rotate(-16f, cx, cy)
            cv.drawOval(oval, ring); cv.drawOval(oval2, ring2)
            cv.restore()
            val body = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(cx - r, cy - r, cx + r, cy + r,
                    ints(0xFFF3C58A, 0xFFC0745A, 0xFF4A1F3A, 0xFF12081A), floatArrayOf(0f, 0.35f, 0.75f, 1f), Shader.TileMode.CLAMP)
            }
            cv.drawCircle(cx, cy, r, body)
            val band = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c(0x22FFFFFF) }
            cv.save(); cv.clipPath(android.graphics.Path().apply { addCircle(cx, cy, r, android.graphics.Path.Direction.CW) })
            cv.rotate(-16f, cx, cy)
            for (i in -3..3) cv.drawRect(cx - r, cy + i * r * 0.22f, cx + r, cy + i * r * 0.22f + r * 0.07f, band)
            cv.restore()
            // parte da frente do anel por cima do planeta
            cv.save(); cv.rotate(-16f, cx, cy)
            cv.clipRect(cx - r * 2f, cy, cx + r * 2f, cy + r)
            cv.drawOval(oval, ring); cv.drawOval(oval2, ring2)
            cv.restore()
        },
        p.layer(1.0f) { cv ->
            val cx = p.x(0.2f); val cy = p.y(0.22f); val r = 0.065f * p.w
            p.glow(cv, cx, cy, r * 3f, c(0x33CFE0FF))
            val moon = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(cx - r * 0.4f, cy - r * 0.4f, r * 1.6f, ints(0xFFF2F4FA, 0xFF8C93A8, 0xFF2A2D3A), null, Shader.TileMode.CLAMP)
            }
            cv.drawCircle(cx, cy, r, moon)
            val crater = p.fill(c(0x33000000))
            cv.drawCircle(cx + r * 0.3f, cy - r * 0.2f, r * 0.22f, crater)
            cv.drawCircle(cx - r * 0.25f, cy + r * 0.35f, r * 0.15f, crater)
        },
    )

    private fun neon(p: Painter): List<Layer> = listOf(
        p.layer(0.06f) { cv ->
            p.sky(cv, ints(0xFF07031A, 0xFF1E0A3E, 0xFF5A1466, 0xFFFF2E88), floatArrayOf(0f, 0.4f, 0.62f, 0.78f))
            p.stars(cv, 120, 4, 0.6f, 1.6f, maxY = 0.45f)
        },
        p.layer(0.2f) { cv ->
            val cx = p.x(0.5f); val cy = p.y(0.6f); val r = 0.26f * p.w
            p.glow(cv, cx, cy, r * 2.2f, c(0x55FF3D9A))
            cv.drawCircle(cx, cy, r, p.vGradient(cy - r, cy + r, ints(0xFFFFE66B, 0xFFFF8A3D, 0xFFFF2E88)))
            val clear = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
            for (i in 0..7) {
                val yy = cy + r * (0.05f + i * 0.12f)
                cv.drawRect(cx - r, yy, cx + r, yy + r * 0.012f * (i + 1), clear)
            }
        },
        p.layer(0.42f) { cv ->
            p.skyline(cv, 0.74f, 0.06f, 0.16f, 0.05f, 0.1f, c(0xFF2B1050), ints(0xFF8A5CFF, 0xFFFF7AC8), 0.12f, 31)
        },
        p.layer(0.68f) { cv ->
            p.skyline(cv, 0.8f, 0.1f, 0.24f, 0.07f, 0.13f, c(0xFF160733), ints(0xFF00E5FF, 0xFFFF2E88, 0xFFFFD36B), 0.2f, 47)
        },
        p.layer(1.0f) { cv ->
            p.skyline(cv, 0.9f, 0.12f, 0.36f, 0.1f, 0.2f, c(0xFF07020F), ints(0xFF00E5FF, 0xFFFF2E88), 0.28f, 59)
            val neonLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c(0xFFFF2E88); strokeWidth = 4f * p.s }
            cv.drawLine(0f, p.y(0.9f), p.fullW.toFloat(), p.y(0.9f), neonLine)
            p.glow(cv, p.x(0.5f), p.y(0.9f), 0.6f * p.w, c(0x33FF2E88))
        },
    )

    private fun forest(p: Painter): List<Layer> {
        fun mist(cv: Canvas, base: Float) {
            cv.drawRect(0f, p.y(base - 0.12f), p.fullW.toFloat(), p.fullH.toFloat(),
                p.vGradient(p.y(base - 0.12f), p.y(base + 0.04f), ints(0x00E3EFEC, 0x99E3EFEC)))
        }
        return listOf(
            p.layer(0.06f) { cv ->
                p.sky(cv, ints(0xFF9DBFC0, 0xFFD5E6E0, 0xFFEAF2EC), floatArrayOf(0f, 0.45f, 0.7f))
                p.glow(cv, p.x(0.7f), p.y(0.3f), 0.5f * p.w, c(0x88FFF6DA))
            },
            p.layer(0.28f) { cv -> p.ridge(cv, 0.5f, 0.08f, 5, p.fill(c(0xFFAFC7C2))); mist(cv, 0.56f) },
            p.layer(0.45f) { cv -> p.pineRow(cv, 0.62f, 0.08f, 0.13f, c(0xFF85A49E), 12, 0.022f); mist(cv, 0.66f) },
            p.layer(0.65f) { cv -> p.pineRow(cv, 0.73f, 0.12f, 0.2f, c(0xFF4E716B), 21, 0.035f); mist(cv, 0.78f) },
            p.layer(0.85f) { cv -> p.pineRow(cv, 0.86f, 0.18f, 0.3f, c(0xFF22403B), 33, 0.05f); mist(cv, 0.92f) },
            p.layer(1.0f) { cv -> p.pineRow(cv, 1.02f, 0.3f, 0.5f, c(0xFF0B1C19), 44, 0.11f) },
        )
    }

    private fun aurora(p: Painter): List<Layer> = listOf(
        p.layer(0.05f) { cv ->
            p.sky(cv, ints(0xFF010612, 0xFF06182E, 0xFF0D2A45), floatArrayOf(0f, 0.5f, 0.75f))
            p.stars(cv, 260, 8, 0.6f, 1.6f, maxY = 0.7f)
        },
        p.layer(0.22f) { cv ->
            p.aurora(cv, 0.36f, 0.06f, 0.26f, c(0xFF3DFFA8), c(0xFF8A4DFF), 1)
            p.aurora(cv, 0.46f, 0.05f, 0.2f, c(0xFF2BE3C8), c(0xFF3D7BFF), 2)
        },
        p.layer(0.45f) { cv ->
            p.ridge(cv, 0.66f, 0.1f, 14, p.vGradient(p.y(0.54f), p.y(0.72f), ints(0xFFE6F0FA, 0xFF7E9BB8)), rough = 1.8f)
        },
        p.layer(0.7f) { cv ->
            p.ridge(cv, 0.76f, 0.06f, 27, p.vGradient(p.y(0.7f), p.y(0.85f), ints(0xFF9DB6CF, 0xFF324A66)))
        },
        p.layer(1.0f) { cv ->
            p.ridge(cv, 0.88f, 0.03f, 39, p.vGradient(p.y(0.85f), p.y(1f), ints(0xFFDDE8F2, 0xFF9FB4C8)))
            p.pineRow(cv, 0.9f, 0.08f, 0.16f, c(0xFF07121E), 51, 0.06f)
            cv.drawRect(0f, p.y(0.91f), p.fullW.toFloat(), p.fullH.toFloat(),
                p.vGradient(p.y(0.91f), p.y(1f), ints(0xFFCCDBEA, 0xFF8CA3BA)))
        },
    )

    private fun amoled(p: Painter): List<Layer> = listOf(
        p.layer(0f) { cv -> cv.drawColor(Color.BLACK) },
        p.layer(0.3f) { cv ->
            p.glow(cv, p.x(0.15f), p.y(0.25f), 0.45f * p.w, c(0x553D5AFE))
            p.glow(cv, p.x(0.9f), p.y(0.55f), 0.55f * p.w, c(0x44B03DFE))
            p.glow(cv, p.x(0.3f), p.y(0.85f), 0.4f * p.w, c(0x3300E5FF))
        },
        p.layer(0.6f) { cv ->
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
            val r = Random(77)
            val colors = ints(0xFF00E5FF, 0xFFB03DFE, 0xFF3D5AFE, 0xFFFF2E88)
            repeat(6) { i ->
                ring.color = colors[i % colors.size]
                ring.alpha = 110 + r.nextInt(100)
                ring.strokeWidth = (2f + r.nextFloat() * 4f) * p.s
                cv.drawCircle(p.x(0.15f + r.nextFloat() * 0.7f), p.y(0.1f + r.nextFloat() * 0.8f), (0.08f + r.nextFloat() * 0.25f) * p.w, ring)
            }
        },
        p.layer(1.0f) { cv ->
            val r = Random(99)
            val dot = p.fill(Color.WHITE)
            repeat(18) {
                val x = p.x(r.nextFloat()); val y = p.y(r.nextFloat())
                val rad = (2f + r.nextFloat() * 4f) * p.s
                p.glow(cv, x, y, rad * 6f, c(0x5500E5FF))
                cv.drawCircle(x, y, rad, dot)
            }
        },
    )
}
