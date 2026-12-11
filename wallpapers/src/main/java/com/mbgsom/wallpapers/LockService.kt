package com.mbgsom.wallpapers

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Fica rodando em segundo plano e abre a tela de bloqueio MBG quando a tela apaga,
 * para ela já estar pronta quando você ligar a tela.
 */
class LockService : Service() {

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action != Intent.ACTION_SCREEN_OFF) return
            if (!Prefs.lockOn(Prefs.of(c))) return
            if (inCall(c)) return
            if (!Settings.canDrawOverlays(c)) return
            runCatching { LockActivity.show(c) }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Tela de bloqueio", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Mantém a tela de bloqueio MBG ativa"
                setShowBadge(false)
            },
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_lock)
            .setContentTitle("Tela de bloqueio MBG ativa")
            .setContentIntent(open)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, 1, n, type)
        ContextCompat.registerReceiver(
            this, screen, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Prefs.lockOn(Prefs.of(this))) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screen) }
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "lock"

        private fun inCall(c: Context): Boolean {
            val am = c.getSystemService(AudioManager::class.java) ?: return false
            return am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION
        }

        fun sync(ctx: Context) {
            val i = Intent(ctx, LockService::class.java)
            if (Prefs.lockOn(Prefs.of(ctx))) {
                runCatching { ContextCompat.startForegroundService(ctx, i) }
            } else {
                ctx.stopService(i)
            }
        }
    }
}

/** Liga a tela de bloqueio de novo depois de reiniciar o celular ou atualizar o app. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            LockService.sync(c)
        }
    }
}
