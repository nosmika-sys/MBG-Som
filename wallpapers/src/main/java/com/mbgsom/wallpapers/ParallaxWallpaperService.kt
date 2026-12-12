package com.mbgsom.wallpapers

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.Choreographer
import android.view.SurfaceHolder
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * Wallpaper com parallax. Funciona na tela inicial E no bloqueio da Samsung:
 * bloqueado mostra a imagem do bloqueio (com o relógio MBG entre as camadas);
 * ao desbloquear (digital, rosto, PIN) passa suavemente para a imagem da tela inicial.
 */
class ParallaxWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = ParallaxEngine()

    inner class ParallaxEngine : Engine(), Choreographer.FrameCallback,
        SharedPreferences.OnSharedPreferenceChangeListener {

        private val ctx: Context get() = this@ParallaxWallpaperService
        private val prefs = Prefs.of(this@ParallaxWallpaperService)
        private val tilt = TiltSensor(this@ParallaxWallpaperService) { onTilt() }
        private val choreographer = Choreographer.getInstance()
        private val loader = Executors.newSingleThreadExecutor()
        private val main = Handler(Looper.getMainLooper())
        private val km = getSystemService(KeyguardManager::class.java)
        private val clock = ClockPainter(resources.displayMetrics.density, resources.displayMetrics.scaledDensity)

        private var loadToken = 0
        private var destroyed = false

        private var homeScene: Scene? = null
        private var lockScene: Scene? = null       // null = usa a da tela inicial
        private var lockColors: WallColors? = null
        /** Cores da imagem da tela inicial, informadas ao sistema (a MBG Launcher usa para pintar os ícones). */
        private var sysColors: android.app.WallpaperColors? = null
        private var style = ClockStyle.load(prefs)

        private var surfaceW = 0
        private var surfaceH = 0
        private var visible = false
        private var frameRequested = false

        private val spring = Spring2D()
        private val sx get() = spring.x
        private val sy get() = spring.y
        private var zoomStart = 0L
        private var rot3d = Prefs.rot3d(prefs)
        private var scrollTarget = 0f
        private var scrollNow = 0f

        // estado de bloqueio e transição
        private var locked = false
        private var fadeFrom = false
        private var fadeStart = 0L
        private val fadeMs = 380L

        /** Em qual tela este wallpaper está aplicado (Android 14+). 1 = inicial, 2 = bloqueio, 3 = as duas. */
        private val flags: Int
            get() = runCatching {
                WallpaperService.Engine::class.java.getMethod("getWallpaperFlags").invoke(this) as Int
            }.getOrDefault(3)

        private val screenReceiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                when (i?.action) {
                    Intent.ACTION_SCREEN_OFF -> setLocked(true, animate = false)
                    Intent.ACTION_SCREEN_ON -> { startZoom(); setLocked(isLockedNow(), animate = false) }
                    Intent.ACTION_USER_PRESENT -> { startZoom(); setLocked(false, animate = true) }
                }
            }
        }

        private val tick = object : Runnable {
            override fun run() {
                if (!visible) return
                drawFrame()
                scheduleTick()
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(false)
            setOffsetNotificationsEnabled(true)
            tilt.recenter = Prefs.recenter(prefs)
            prefs.registerOnSharedPreferenceChangeListener(this)
            locked = isLockedNow()
            val f = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            ContextCompat.registerReceiver(ctx, screenReceiver, f, ContextCompat.RECEIVER_NOT_EXPORTED)
        }

        override fun onDestroy() {
            destroyed = true
            loadToken++
            loader.shutdown()
            runCatching { ctx.unregisterReceiver(screenReceiver) }
            prefs.unregisterOnSharedPreferenceChangeListener(this)
            tilt.stop()
            choreographer.removeFrameCallback(this)
            main.removeCallbacks(tick)
            recycleScenes()
            super.onDestroy()
        }

        override fun onComputeColors(): android.app.WallpaperColors? = sysColors

        private fun recycleScenes() {
            val h = homeScene
            val l = lockScene
            homeScene = null
            lockScene = null
            h?.recycle()
            if (l !== h) l?.recycle()
        }

        private fun startZoom() {
            if (!Prefs.zoomWake(prefs)) return
            zoomStart = SystemClock.uptimeMillis()
            requestFrame()
        }

        private fun isLockedNow(): Boolean = km?.isKeyguardLocked == true

        private fun setLocked(v: Boolean, animate: Boolean) {
            if (v == locked) return
            if (animate) {
                fadeFrom = locked
                fadeStart = SystemClock.uptimeMillis()
            } else {
                fadeStart = 0L
            }
            locked = v
            requestFrame()
            drawFrame()
            scheduleTick()
        }

        /** O que mostrar: bloqueio ou tela inicial, levando em conta onde o wallpaper foi aplicado. */
        private fun showLock(lockedState: Boolean): Boolean = when (flags) {
            2 -> true
            1 -> false
            else -> lockedState
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            if (width != surfaceW || height != surfaceH || homeScene == null) {
                surfaceW = width
                surfaceH = height
                rebuild()
            }
            drawFrame()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            visible = false
            tilt.stop()
            choreographer.removeFrameCallback(this)
            main.removeCallbacks(tick)
            frameRequested = false
            super.onSurfaceDestroyed(holder)
        }

        override fun onVisibilityChanged(v: Boolean) {
            visible = v
            if (v) {
                spring.reset()
                setLocked(isLockedNow(), animate = false)
                tilt.start()
                requestFrame()
                scheduleTick()
            } else {
                tilt.stop()
                choreographer.removeFrameCallback(this)
                main.removeCallbacks(tick)
                frameRequested = false
            }
        }

        override fun onOffsetsChanged(
            xOffset: Float, yOffset: Float, xOffsetStep: Float, yOffsetStep: Float,
            xPixelOffset: Int, yPixelOffset: Int,
        ) {
            scrollTarget = if (Prefs.scroll(prefs)) (xOffset - 0.5f) * 0.6f else 0f
            requestFrame()
        }

        override fun onSharedPreferenceChanged(p: SharedPreferences?, key: String?) {
            when {
                key == Prefs.EFFECT -> { rot3d = Prefs.rot3d(prefs); requestFrame(); drawFrame() }
                key == Prefs.PHOTO || key == Prefs.INTENSITY || key == Prefs.LAYERS || key == Prefs.BLUR_BG || key == Prefs.DEPTH_AMT ||
                    key == Prefs.LOCK_VER || key == Prefs.LOCK_MODE -> rebuild()
                key == Prefs.RECENTER -> tilt.recenter = Prefs.recenter(prefs)
                key == Prefs.SCROLL -> requestFrame()
                key == Prefs.WALL_CLOCK -> { drawFrame(); scheduleTick() }
                key != null && key.startsWith("clock_") -> {
                    style = ClockStyle.load(prefs)
                    drawFrame()
                    scheduleTick()
                }
            }
        }

        /** Carrega as imagens (tela inicial e bloqueio) em segundo plano. */
        private fun rebuild() {
            if (surfaceW <= 0 || surfaceH <= 0 || destroyed) return
            val token = ++loadToken
            val w = surfaceW
            val h = surfaceH
            val intensity = Prefs.intensity(prefs)
            val layers = Prefs.layers(prefs)
            val blur = Prefs.blurBg(prefs)
            val homeFile = Photos.currentFile(ctx)
            val lockFile = Photos.lockSource(ctx)
            loader.execute {
                fun load(f: java.io.File): Scene? = try {
                    Photos.loadScene(f, w, h, intensity, layers, blur, depthAmt = Prefs.depthAmt(prefs))
                } catch (e: OutOfMemoryError) {
                    try { Photos.loadScene(f, w / 2, h / 2, intensity, false, depthAmt = Prefs.depthAmt(prefs)) } catch (e2: Throwable) { null }
                } catch (e: Throwable) {
                    null
                }
                val hs = load(homeFile)
                val ls = if (lockFile.path == homeFile.path) null else load(lockFile)
                val lc = runCatching { WallColors.from(lockFile) }.getOrNull()
                val sc = if (android.os.Build.VERSION.SDK_INT >= 27) runCatching {
                    val o = android.graphics.BitmapFactory.Options().apply { inSampleSize = 16 }
                    android.graphics.BitmapFactory.decodeFile(homeFile.path, o)?.let { b ->
                        android.app.WallpaperColors.fromBitmap(b).also { b.recycle() }
                    }
                }.getOrNull() else null
                main.post {
                    if (token != loadToken || destroyed) {
                        hs?.recycle(); ls?.recycle()
                        return@post
                    }
                    recycleScenes()
                    homeScene = hs
                    lockScene = ls
                    lockColors = lc
                    sysColors = sc
                    if (android.os.Build.VERSION.SDK_INT >= 27) runCatching { notifyColorsChanged() }
                    style = ClockStyle.load(prefs)
                    drawFrame()
                }
            }
        }

        private fun onTilt() {
            if (!visible) return
            if (abs(tilt.x - sx) > 0.001f || abs(tilt.y - sy) > 0.001f) requestFrame()
        }

        private fun requestFrame() {
            if (!visible || frameRequested) return
            frameRequested = true
            choreographer.postFrameCallback(this)
        }

        /** Relógio: redesenha a cada minuto (ou segundo) enquanto aparece. */
        private fun scheduleTick() {
            main.removeCallbacks(tick)
            if (!visible || !clockVisible()) return
            val t = System.currentTimeMillis()
            main.postDelayed(tick, if (style.seconds) 1000 - t % 1000 else 60000 - t % 60000 + 20)
        }

        private fun clockVisible() = Prefs.wallClock(prefs) && showLock(locked) && !isPreview

        override fun doFrame(frameTimeNanos: Long) {
            frameRequested = false
            if (!visible) return
            val springing = spring.step(tilt.x, tilt.y, frameTimeNanos)
            scrollNow += (scrollTarget - scrollNow) * 0.2f
            drawFrame()
            val now = SystemClock.uptimeMillis()
            val fading = fadeStart != 0L && now - fadeStart < fadeMs
            val zooming = zoomStart != 0L && now - zoomStart < 700L
            if (!zooming) zoomStart = 0L
            val moving = springing || abs(scrollTarget - scrollNow) > 0.001f || fading || zooming
            if (moving) requestFrame()
        }

        private fun drawState(canvas: Canvas, lockedState: Boolean, alpha: Int) {
            val isLock = showLock(lockedState)
            val scene = if (isLock) lockScene ?: homeScene else homeScene
            val fx = if (isLock) sx else sx + scrollNow
            val withClock = isLock && Prefs.wallClock(prefs) && !isPreview
            if (alpha < 255) canvas.saveLayerAlpha(null, alpha)
            if (scene == null) {
                canvas.drawColor(Color.BLACK)
            } else {
                val split = withClock && style.behind && scene.layerCount > 1
                val z = wakeZoom(zoomStart, SystemClock.uptimeMillis())
                scene.draw(canvas, fx, sy, surfaceW, surfaceH, to = if (split) scene.layerCount - 1 else scene.layerCount, rot3d = rot3d, zoom = z)
                if (withClock) clock.draw(canvas, style, lockColors, surfaceW, surfaceH, sx, sy)
                if (split) scene.draw(canvas, fx, sy, surfaceW, surfaceH, from = scene.layerCount - 1, clear = false, rot3d = rot3d, zoom = z)
            }
            if (alpha < 255) canvas.restore()
        }

        private fun drawFrame() {
            val holder = surfaceHolder
            var canvas: Canvas? = null
            try {
                canvas = try {
                    holder.lockHardwareCanvas()
                } catch (e: Exception) {
                    null
                } ?: holder.lockCanvas()
                if (canvas == null) return
                canvas.drawColor(Color.BLACK)
                val elapsed = if (fadeStart == 0L) fadeMs else SystemClock.uptimeMillis() - fadeStart
                if (elapsed < fadeMs) {
                    val t = elapsed.toFloat() / fadeMs
                    drawState(canvas, fadeFrom, 255)
                    drawState(canvas, locked, (t * 255).toInt().coerceIn(0, 255))
                } else {
                    fadeStart = 0L
                    drawState(canvas, locked, 255)
                }
            } catch (e: Exception) {
                // superfície pode ter sido destruída no meio; ignora este quadro
            } finally {
                if (canvas != null) {
                    try { holder.unlockCanvasAndPost(canvas) } catch (_: Exception) {}
                }
            }
        }
    }
}
