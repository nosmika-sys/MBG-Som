package com.mbgsom.wallpapers

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import java.io.File

/** Escopo que continua mesmo se a tela fechar (downloads em segundo plano). */
object AppScope : CoroutineScope by MainScope()

/**
 * Ligação entre a tela inicial e o bloqueio:
 * - modo 0: o mesmo wallpaper nas duas;
 * - modo 1: o bloqueio usa um wallpaper parecido com o da tela inicial e troca junto;
 * - modo 2: você escolhe o do bloqueio.
 * Cada wallpaper do bloqueio lembra o seu relógio.
 */
object LockLink {

    /** O wallpaper do bloqueio mudou: carrega o relógio que estava salvo para ele (se houver). */
    fun onLockChanged(ctx: Context) {
        val p = Prefs.of(ctx)
        val pre = clockPrefix(Prefs.lockId(p))
        if (pre != null && ClockStyle.has(p, pre)) ClockStyle.load(p, pre).save(p)
        p.edit().putLong(Prefs.LOCK_VER, System.currentTimeMillis()).apply()
    }

    /** Salva o relógio atual como o relógio deste wallpaper do bloqueio. */
    fun saveClock(ctx: Context, style: ClockStyle) {
        val p = Prefs.of(ctx)
        style.save(p)
        clockPrefix(Prefs.lockId(p))?.let { style.save(p, it) }
    }

    /** Wallpapers parecidos com o da tela inicial (mesmo estilo, cores e tema). */
    suspend fun similar(homeId: String): List<Wall> {
        if (homeId.contains('_')) return emptyList() // combinações só para imagens do Wallhaven
        val r = Wallhaven.search("like:$homeId", "relevance", "111", true, 1, null).items
            .filter { it.id != homeId }
        if (r.isNotEmpty()) return r
        return Wallhaven.search("like:$homeId", "relevance", "111", false, 1, null).items
            .filter { it.id != homeId }
    }

    /** Baixa, separa as camadas e coloca no bloqueio. */
    suspend fun applyLock(ctx: Context, wall: Wall, onStatus: (String) -> Unit = {}) {
        val dir = File(ctx.cacheDir, "lockdl")
        val f = File(dir, "${wall.id}.img")
        try {
            onStatus("Baixando…")
            Wallhaven.download(wall, f) {}
            onStatus("Calculando a profundidade…")
            Depth.makeDepth(ctx, f, onStatus)
            onStatus("Procurando o objeto principal…")
            Depth.makeMask(ctx, f, onStatus)
            Depth.makeLayers(ctx, f)
            onStatus("Redesenhando o fundo…")
            Depth.makeFill(ctx, f)
            Photos.setLock(ctx, f)
            val p = Prefs.of(ctx)
            val ed = p.edit().putString(Prefs.LOCK_ID, wall.id)
            if (Prefs.lockMode(p) == 0) ed.putInt(Prefs.LOCK_MODE, 2)
            ed.commit()
            onLockChanged(ctx)
        } finally {
            dir.listFiles()?.forEach { it.delete() }
            Saliency.release()
            Inpaint.release()
        }
    }

    /** Modo "combinando": escolhe sozinho um bloqueio parecido com a tela inicial nova. */
    suspend fun autoMatch(ctx: Context, homeId: String): Boolean {
        val w = similar(homeId).firstOrNull() ?: return false
        applyLock(ctx, w)
        return true
    }
}
