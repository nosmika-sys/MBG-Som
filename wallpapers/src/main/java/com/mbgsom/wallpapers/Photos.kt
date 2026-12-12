package com.mbgsom.wallpapers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import java.io.File
import kotlin.math.max

object Photos {
    /** Imagem aplicada como papel de parede. */
    fun currentFile(ctx: Context) = File(ctx.filesDir, "wallpaper.jpg")

    /** Imagem própria da tela de bloqueio (quando não está ligada à tela inicial). */
    fun lockFile(ctx: Context) = File(ctx.filesDir, "lock.jpg")

    /** Qual imagem a tela de bloqueio usa agora. */
    fun lockSource(ctx: Context): File {
        val lf = lockFile(ctx)
        return if (Prefs.link(Prefs.of(ctx)) || !lf.exists()) currentFile(ctx) else lf
    }

    fun setLock(ctx: Context, src: File, withMask: Boolean = true) = copyWithMask(src, lockFile(ctx), withMask)

    /** Pasta das imagens baixadas para pré-visualizar. */
    fun previewDir(ctx: Context) = File(ctx.cacheDir, "preview")

    /** Copia a imagem escolhida para ser o papel de parede (troca de uma vez, sem arquivo pela metade). */
    fun setCurrent(ctx: Context, src: File, withMask: Boolean = true) = copyWithMask(src, currentFile(ctx), withMask)

    /** Copia a imagem e a máscara de camadas (se houver). A máscara vai primeiro para a imagem nova já achar ela. */
    fun copyWithMask(src: File, dest: File, withMask: Boolean = true) {
        val sm = Depth.maskFile(src)
        val dm = Depth.maskFile(dest)
        if (withMask && sm.exists()) copyAtomic(sm, dm) else dm.delete()
        copyAtomic(src, dest)
    }

    private fun copyAtomic(src: File, dest: File) {
        val tmp = File(dest.path + ".tmp")
        src.copyTo(tmp, overwrite = true)
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
    }

    /** Apaga as prévias antigas, mantendo só a indicada. */
    fun cleanPreviews(ctx: Context, keep: File?) {
        previewDir(ctx).listFiles()?.forEach { if (keep == null || !it.name.startsWith(keep.name)) it.delete() }
    }

    /**
     * Carrega a foto já cortada e redimensionada para w x h + sobra do movimento.
     * Se existir máscara de camadas, separa em fundo (mexe pouco) e objeto (mexe muito).
     */
    fun loadScene(file: File, w: Int, h: Int, intensity: Float, layered: Boolean = true, blurBg: Boolean = false): Scene? {
        if (!file.exists() || w <= 0 || h <= 0) return null
        val m = (0.08f * w * intensity).toInt().coerceAtLeast(2)
        val fw = w + 2 * m
        val fh = h + 2 * m

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / (sample * 2) >= fw && bounds.outHeight / (sample * 2) >= fh) sample *= 2

        val src = BitmapFactory.decodeFile(
            file.path,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        ) ?: return null

        // corte central para a proporção da tela (em fração da imagem, serve também para a máscara)
        val scale = max(fw.toFloat() / src.width, fh.toFloat() / src.height)
        val fl = ((src.width - fw / scale) / 2f) / src.width
        val ft = ((src.height - fh / scale) / 2f) / src.height
        val fr = 1f - fl
        val fb = 1f - ft
        fun rectFor(bw: Int, bh: Int) = Rect((fl * bw).toInt(), (ft * bh).toInt(), (fr * bw).toInt(), (fb * bh).toInt())

        val filter = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        val out = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, rectFor(src.width, src.height), Rect(0, 0, fw, fh), filter)
        src.recycle()

        val maskFile = Depth.maskFile(file)
        val mask = if (layered && maskFile.exists()) BitmapFactory.decodeFile(maskFile.path) else null
        if (mask == null) return Scene(listOf(Layer(out, 1f, depthTop = -0.5f, depthBottom = 1f)), w, h, m)

        // máscara recortada igual à foto
        val mc = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888)
        Canvas(mc).drawBitmap(mask, rectFor(mask.width, mask.height), Rect(0, 0, fw, fh), filter)
        mask.recycle()

        // camada da frente: só o objeto
        val fg = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888)
        val fgc = Canvas(fg)
        fgc.drawBitmap(out, 0f, 0f, null)
        fgc.drawBitmap(mc, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        // segurança: se a camada da frente ficou vazia, não separa (evita fundo sem objeto)
        if (!hasVisible(fg)) {
            fg.recycle(); mc.recycle()
            return Scene(listOf(Layer(out, 1f, depthTop = -0.5f, depthBottom = 1f)), w, h, m)
        }

        // máscara um pouco maior, para cobrir a borda do objeto no fundo
        val dil = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888)
        val dc = Canvas(dil)
        val d = 0.02f * w
        for (dx in -1..1) for (dy in -1..1) dc.drawBitmap(mc, dx * d, dy * d, null)
        mc.recycle()

        // fundo: preenche onde estava o objeto com as cores do cenário ao redor (push-pull),
        // para não aparecer "fantasma" do objeto quando ele se mexe
        val bg = out
        Canvas(bg).drawBitmap(dil, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
        dil.recycle()
        val levels = ArrayList<Bitmap>()
        levels += bg
        var cur = bg
        while (cur.width > 6 && cur.height > 6) {
            val nxt = Bitmap.createScaledBitmap(cur, maxOf(1, cur.width / 2), maxOf(1, cur.height / 2), true)
            levels += nxt
            cur = nxt
        }
        val avg = Bitmap.createScaledBitmap(cur, 1, 1, true)
        val c = avg.getPixel(0, 0) or 0xFF000000.toInt()
        avg.recycle()
        val top = if (cur.isMutable) cur else cur.copy(Bitmap.Config.ARGB_8888, true).also { levels[levels.size - 1] = it; if (it !== cur) cur.recycle() }
        Canvas(top).drawColor(c, PorterDuff.Mode.DST_OVER)
        val under = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OVER) }
        for (i in levels.size - 2 downTo 0) {
            var lv = levels[i]
            if (!lv.isMutable) {
                val mcopy = lv.copy(Bitmap.Config.ARGB_8888, true)
                lv.recycle()
                lv = mcopy
                levels[i] = lv
            }
            val up = Bitmap.createScaledBitmap(levels[i + 1], lv.width, lv.height, true)
            Canvas(lv).drawBitmap(up, 0f, 0f, under)
            if (up !== levels[i + 1]) up.recycle()
            levels[i + 1].recycle()
        }
        var filled = levels[0]
        if (blurBg) {
            // desfoque suave do fundo (como o modo retrato): desce e sobe em etapas
            val steps = ArrayList<Bitmap>()
            var b = filled
            repeat(3) {
                val nb = Bitmap.createScaledBitmap(b, maxOf(1, b.width / 2), maxOf(1, b.height / 2), true)
                steps += nb
                b = nb
            }
            for (k in steps.size - 1 downTo 0) {
                val target = if (k == 0) filled else steps[k - 1]
                val upb = Bitmap.createScaledBitmap(steps[k], target.width, target.height, true)
                if (k == 0) {
                    filled.recycle()
                    filled = upb.copy(Bitmap.Config.ARGB_8888, false).also { if (it !== upb) upb.recycle() }
                } else {
                    steps[k - 1].recycle()
                    steps[k - 1] = upb
                }
                steps[k].recycle()
            }
        }

        // fundo vai para o lado oposto do objeto: dá a sensação de girar em volta dele
        return Scene(listOf(Layer(filled, -0.35f, depthTop = -0.5f, depthBottom = -0.2f), Layer(fg, 0.55f)), w, h, m)
    }

    /** Confere (por amostragem) se a camada tem algum pixel visível. */
    private fun hasVisible(b: Bitmap): Boolean {
        val stepX = maxOf(1, b.width / 64)
        val stepY = maxOf(1, b.height / 128)
        var y = 0
        while (y < b.height) {
            var x = 0
            while (x < b.width) {
                if ((b.getPixel(x, y) ushr 24) > 100) return true
                x += stepX
            }
            y += stepY
        }
        return false
    }
}
