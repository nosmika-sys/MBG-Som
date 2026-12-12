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
        val sd = Depth.depthFile(src)
        val dd = Depth.depthFile(dest)
        if (withMask && sd.exists()) copyAtomic(sd, dd) else dd.delete()
        val sl = Depth.layersFile(src)
        val dl = Depth.layersFile(dest)
        if (withMask && sl.exists()) copyAtomic(sl, dl) else dl.delete()
        val sf = Depth.fillFile(src)
        val df = Depth.fillFile(dest)
        if (withMask && sf.exists()) copyAtomic(sf, df) else df.delete()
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
    /** Mantém as últimas imagens abertas (com camadas já prontas) para reabrir na hora. */
    fun cleanPreviews(ctx: Context, keep: File?, max: Int = 15) {
        val files = previewDir(ctx).listFiles() ?: return
        keep?.let { if (it.exists()) it.setLastModified(System.currentTimeMillis()) }
        val images = files.filter { it.name.endsWith(".img") }.sortedByDescending { it.lastModified() }
        val old = images.drop(max).map { it.name }.toSet()
        files.forEach { f -> if (old.any { f.name.startsWith(it) } || f.name.endsWith(".part")) f.delete() }
    }

    /**
     * Carrega a foto cortada para a tela (w x h) + sobra do movimento, em CAMADAS NÍTIDAS
     * (estilo dos iPhones antigos): cada camada desliza inteira, sem esticar.
     *  - fundo: a foto com o espaço atrás das camadas da frente preenchido pelo próprio cenário;
     *  - meio: cenário mais perto (só se o corte seguir as bordas reais da foto);
     *  - frente: o objeto principal.
     * Sem camadas, a imagem inteira desliza junto.
     */
    fun loadScene(
        file: File, w: Int, h: Int, intensity: Float, layered: Boolean = true,
        blurBg: Boolean = false, depthAmt: Float = 0.6f,
    ): Scene? {
        if (!file.exists() || w <= 0 || h <= 0) return null
        val m = (0.05f * w * intensity).toInt().coerceAtLeast(2)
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

        fun loadMask(f: File): Bitmap? {
            if (!layered || !f.exists()) return null
            val mb = BitmapFactory.decodeFile(f.path) ?: return null
            val c = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888)
            Canvas(c).drawBitmap(mb, rectFor(mb.width, mb.height), Rect(0, 0, fw, fh), filter)
            mb.recycle()
            return c
        }
        val subj = loadMask(Depth.maskFile(file))
        val mid = loadMask(Depth.layersFile(file))
        if (subj == null && mid == null) return Scene(listOf(Layer(out, 1f)), w, h, m)

        val dstIn = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
        fun cut(mask: Bitmap): Bitmap? {
            val b = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            c.drawBitmap(out, 0f, 0f, null)
            c.drawBitmap(mask, 0f, 0f, dstIn)
            return if (hasVisible(b)) b else { b.recycle(); null }
        }
        val midLayer = mid?.let { cut(it) }
        val subjLayer = subj?.let { cut(it) }
        if (midLayer == null && subjLayer == null) {
            mid?.recycle(); subj?.recycle()
            return Scene(listOf(Layer(out, 1f)), w, h, m)
        }

        // tudo que está na frente, um pouco maior: é o que o fundo precisa "inventar"
        val dil = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888)
        val dc = Canvas(dil)
        val d = 0.03f * w
        for (mk in listOfNotNull(if (midLayer != null) mid else null, if (subjLayer != null) subj else null)) {
            for (dx in -1..1) for (dy in -1..1) dc.drawBitmap(mk, dx * d, dy * d, null)
        }
        mid?.recycle()
        subj?.recycle()

        // fundo: o que estava atrás das camadas da frente
        val fillF = Depth.fillFile(file)
        val fillB = if (fillF.exists()) BitmapFactory.decodeFile(fillF.path) else null
        val filled: Bitmap
        if (fillB != null) {
            // reconstruído pela IA (big-LaMa): textura de verdade, sem borrão
            filled = out.copy(Bitmap.Config.ARGB_8888, true)
            val fc = Canvas(filled)
            // garante que nada do objeto original fique por baixo
            val pp = out.copy(Bitmap.Config.ARGB_8888, true)
            Canvas(pp).drawBitmap(dil, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
            val base = pushPull(pp)
            fc.drawBitmap(dil, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
            fc.drawBitmap(base, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OVER) })
            base.recycle()
            fc.drawBitmap(fillB, rectFor(fillB.width, fillB.height), Rect(0, 0, fw, fh), filter)
            fillB.recycle()
            dil.recycle()
        } else {
            // reserva: preenche com o cenário ao redor (push-pull)
            val bg = out.copy(Bitmap.Config.ARGB_8888, true)
            Canvas(bg).drawBitmap(dil, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
            dil.recycle()
            filled = pushPull(bg)
        }
        out.recycle()

        val amt = depthAmt.coerceIn(0f, 1f)
        val layers = ArrayList<Layer>()
        layers += Layer(filled, 1f - 0.75f * amt)
        if (midLayer != null) layers += Layer(midLayer, 1f - 0.37f * amt)
        if (subjLayer != null) layers += Layer(subjLayer, 1f)
        return Scene(layers, w, h, m)
    }

    /** Preenche os pixels transparentes com as cores ao redor (pirâmide pré-multiplicada). */
    private fun pushPull(bg: Bitmap): Bitmap {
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
        if (!cur.isMutable) {
            val mc = cur.copy(Bitmap.Config.ARGB_8888, true)
            cur.recycle()
            levels[levels.size - 1] = mc
        }
        Canvas(levels[levels.size - 1]).drawColor(c, PorterDuff.Mode.DST_OVER)
        val under = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OVER) }
        for (i in levels.size - 2 downTo 0) {
            var lv = levels[i]
            if (!lv.isMutable) {
                val mc = lv.copy(Bitmap.Config.ARGB_8888, true)
                lv.recycle()
                lv = mc
                levels[i] = lv
            }
            val up = Bitmap.createScaledBitmap(levels[i + 1], lv.width, lv.height, true)
            Canvas(lv).drawBitmap(up, 0f, 0f, under)
            if (up !== levels[i + 1]) up.recycle()
            levels[i + 1].recycle()
        }
        return levels[0]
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
