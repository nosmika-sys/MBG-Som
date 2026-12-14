package com.mbgsom.wallpapers

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A tela de bloqueio MBG. Fica por cima do bloqueio do sistema; o desbloqueio continua sendo o da Samsung. */
class LockActivity : ComponentActivity() {
    private lateinit var tilt: TiltSensor

    private val unlocked = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            // desbloqueou pela digital/rosto/PIN: some junto
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.navigationBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {}
        })
        ContextCompat.registerReceiver(
            this, unlocked, IntentFilter(Intent.ACTION_USER_PRESENT), ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        tilt = TiltSensor(this) {}
        tilt.recenter = Prefs.recenter(Prefs.of(this))
        setContent { LockScreen(tilt, onUnlock = { unlock() }) }
    }

    override fun onResume() {
        super.onResume()
        tilt.start()
        // opcional: deixa o leitor da Samsung pronto assim que a tela liga (um toque só para desbloquear)
        val p = Prefs.of(this)
        if (Prefs.unlock(p) == 3 && Prefs.fpEager(p)) {
            val km = getSystemService(KeyguardManager::class.java)
            if (km != null && km.isKeyguardLocked && km.isKeyguardSecure) {
                window.decorView.postDelayed({
                    if (!isFinishing) runCatching {
                        km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                            override fun onDismissSucceeded() { finish() }
                        })
                    }
                }, 350)
            }
        }
    }

    override fun onPause() {
        tilt.stop()
        super.onPause()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(unlocked) }
        super.onDestroy()
    }

    private fun unlock() {
        val km = getSystemService(KeyguardManager::class.java)
        if (km != null && km.isKeyguardLocked) {
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    finish()
                }
            })
        } else {
            finish()
        }
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, android.R.anim.fade_out)
    }

    companion object {
        fun show(ctx: Context) {
            ctx.startActivity(
                Intent(ctx, LockActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
            )
        }

        fun battery(ctx: Context): Int? = runCatching {
            ctx.getSystemService(BatteryManager::class.java)
                .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                .takeIf { it in 0..100 }
        }.getOrNull()
    }
}

@Composable
private fun LockScreen(tilt: TiltSensor, onUnlock: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { Prefs.of(ctx) }
    val style = remember { ClockStyle.load(prefs) }
    val scope = rememberCoroutineScope()

    val wPx = ctx.resources.displayMetrics.widthPixels.coerceAtLeast(1)
    val hPx = ctx.resources.displayMetrics.heightPixels.coerceAtLeast(1)

    var scene by remember { mutableStateOf<Scene?>(null) }
    var colors by remember { mutableStateOf<WallColors?>(null) }
    LaunchedEffect(Unit) {
        val f = Photos.lockSource(ctx)
        withContext(Dispatchers.Default) {
            colors = WallColors.from(f)
            scene = runCatching { Photos.loadScene(f, wPx, hPx, Prefs.intensity(prefs), Prefs.layers(prefs), Prefs.blurBg(prefs), depthAmt = Prefs.depthAmt(prefs)) }.getOrNull()
        }
    }
    var battery by remember { mutableStateOf(LockActivity.battery(ctx)) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(60_000)
            battery = LockActivity.battery(ctx)
        }
    }

    val spring = remember { Spring2D() }
    val rot3d = remember { Prefs.rot3d(prefs) }
    var fx by remember { mutableFloatStateOf(0f) }
    var fy by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            val now = withFrameNanos { it }
            spring.step(tilt.x, tilt.y, now)
            fx = spring.x
            fy = spring.y
        }
    }

    // desbloqueio: arrastar sempre funciona; toque/dois toques conforme o ajuste
    val unlockMode = remember { Prefs.unlock(prefs) }
    val drag = remember { Animatable(0f) }
    val exit = remember { Animatable(0f) }
    val limit = hPx * 0.22f
    fun unlockNow() {
        scope.launch {
            exit.animateTo(1f, tween(200))
            onUnlock()
            kotlinx.coroutines.delay(700)
            exit.snapTo(0f)
            drag.snapTo(0f)
        }
    }
    val fpY = remember { Prefs.fpY(prefs) }
    var fpPending by remember { mutableStateOf(false) }
    fun unlockFingerprint() {
        if (fpPending) return
        fpPending = true
        scope.launch {
            // 1) dá um instante para o leitor da própria Samsung: se ele já estiver lendo por baixo,
            //    o celular desbloqueia com este toque e a tela MBG fecha sozinha (um toque só)
            kotlinx.coroutines.delay(650)
            // 2) se não desbloqueou, chama a tela de digital da Samsung
            onUnlock()
            exit.animateTo(1f, tween(200))
            kotlinx.coroutines.delay(900)
            exit.snapTo(0f)
            fpPending = false
        }
    }
    val hint = when (unlockMode) {
        3 -> "Encoste na digital para desbloquear"
        1 -> "Toque duas vezes para desbloquear"
        2 -> "Toque para desbloquear"
        else -> "Arraste para cima para desbloquear"
    }
    LockContent(
        scene = scene,
        style = style,
        colors = colors,
        fx = fx,
        fy = fy,
        scale = 1f,
        battery = battery,
        hint = hint,
        rot3d = rot3d,
        fingerprintY = if (unlockMode == 3) fpY else null,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = drag.value
                alpha = (1f + drag.value / (limit * 2f)).coerceIn(0.3f, 1f) * (1f - exit.value)
                scaleX = 1f + 0.12f * exit.value
                scaleY = 1f + 0.12f * exit.value
            }
            .pointerInput(unlockMode) {
                val tap: (Offset) -> Unit = { unlockNow() }
                val radius = 70.dp.toPx()
                val box = size
                detectTapGestures(
                    onPress = { pos ->
                        if (unlockMode == 3 &&
                            kotlin.math.abs(pos.x - box.width / 2f) < radius &&
                            kotlin.math.abs(pos.y - box.height * fpY) < radius
                        ) unlockFingerprint()
                    },
                    onDoubleTap = tap.takeIf { unlockMode == 1 },
                    onTap = tap.takeIf { unlockMode == 2 },
                )
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            if (drag.value < -limit) {
                                unlockNow()
                            } else {
                                drag.animateTo(0f)
                            }
                        }
                    },
                    onDragCancel = { scope.launch { drag.animateTo(0f) } },
                    onVerticalDrag = { change, dy ->
                        change.consume()
                        scope.launch { drag.snapTo((drag.value + dy).coerceAtMost(0f)) }
                    },
                )
            },
    )
}
