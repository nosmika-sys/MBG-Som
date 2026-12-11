package com.mbgsom.wallpapers

import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.service.wallpaper.WallpaperService
import android.view.Choreographer
import android.view.SurfaceHolder
import kotlin.math.abs

class ParallaxWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = ParallaxEngine()

    inner class ParallaxEngine : Engine(), Choreographer.FrameCallback,
        SharedPreferences.OnSharedPreferenceChangeListener {

        private val prefs = Prefs.of(this@ParallaxWallpaperService)
        private val tilt = TiltSensor(this@ParallaxWallpaperService) { onTilt() }
        private val choreographer = Choreographer.getInstance()

        private var scene: Scene? = null
        private var surfaceW = 0
        private var surfaceH = 0
        private var visible = false
        private var frameRequested = false

        // posição suavizada que está na tela
        private var sx = 0f
        private var sy = 0f
        // deslocamento por troca de página da tela inicial (-0.5..0.5)
        private var scrollTarget = 0f
        private var scrollNow = 0f

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(false)
            setOffsetNotificationsEnabled(true)
            tilt.recenter = Prefs.recenter(prefs)
            prefs.registerOnSharedPreferenceChangeListener(this)
        }

        override fun onDestroy() {
            prefs.unregisterOnSharedPreferenceChangeListener(this)
            tilt.stop()
            choreographer.removeFrameCallback(this)
            scene?.recycle()
            scene = null
            super.onDestroy()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            if (width != surfaceW || height != surfaceH || scene == null) {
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
            frameRequested = false
            super.onSurfaceDestroyed(holder)
        }

        override fun onVisibilityChanged(v: Boolean) {
            visible = v
            if (v) {
                tilt.start()
                requestFrame()
            } else {
                tilt.stop()
                choreographer.removeFrameCallback(this)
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
            when (key) {
                Prefs.THEME, Prefs.INTENSITY -> { rebuild(); drawFrame() }
                Prefs.RECENTER -> tilt.recenter = Prefs.recenter(prefs)
                Prefs.SCROLL -> requestFrame()
            }
        }

        private fun rebuild() {
            if (surfaceW <= 0 || surfaceH <= 0) return
            // Em resolução QHD+ desenha a 75% e amplia: economiza memória sem perder nitidez visível.
            val k = if (surfaceW > 1200) 0.75f else 1f
            val w = (surfaceW * k).toInt()
            val h = (surfaceH * k).toInt()
            val theme = Themes.byId(Prefs.theme(prefs))
            val old = scene
            scene = null
            old?.recycle()
            scene = try {
                Themes.buildScene(theme, w, h, Prefs.intensity(prefs))
            } catch (e: OutOfMemoryError) {
                Themes.buildScene(theme, w / 2, h / 2, Prefs.intensity(prefs))
            }
        }

        private fun onTilt() {
            if (!visible) return
            if (abs(tilt.x - sx) > 0.002f || abs(tilt.y - sy) > 0.002f) requestFrame()
        }

        private fun requestFrame() {
            if (!visible || frameRequested) return
            frameRequested = true
            choreographer.postFrameCallback(this)
        }

        override fun doFrame(frameTimeNanos: Long) {
            frameRequested = false
            if (!visible) return
            sx += (tilt.x - sx) * 0.16f
            sy += (tilt.y - sy) * 0.16f
            scrollNow += (scrollTarget - scrollNow) * 0.2f
            drawFrame()
            val moving = abs(tilt.x - sx) > 0.001f || abs(tilt.y - sy) > 0.001f ||
                abs(scrollTarget - scrollNow) > 0.001f
            if (moving) requestFrame()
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
                val s = scene
                if (s != null) s.draw(canvas, sx + scrollNow, sy, surfaceW, surfaceH)
                else canvas.drawColor(Color.BLACK)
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
