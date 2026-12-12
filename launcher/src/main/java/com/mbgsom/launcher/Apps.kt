package com.mbgsom.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.net.Uri
import android.os.Process
import android.provider.MediaStore
import android.provider.Settings

class AppItem(val info: LauncherActivityInfo) {
    val component: ComponentName = info.componentName
    val pkg: String = component.packageName
    val key: String = component.flattenToString()
    val label: String = info.label?.toString() ?: pkg
}

object Apps {
    fun la(ctx: Context): LauncherApps = ctx.getSystemService(LauncherApps::class.java)

    fun load(ctx: Context): List<AppItem> =
        la(ctx).getActivityList(null, Process.myUserHandle())
            .filter { it.componentName.packageName != ctx.packageName }
            .map { AppItem(it) }
            .sortedBy { it.label.lowercase() }

    fun launch(ctx: Context, a: AppItem, bounds: Rect? = null) {
        runCatching { la(ctx).startMainActivity(a.component, Process.myUserHandle(), bounds, null) }
    }

    fun details(ctx: Context, a: AppItem) {
        runCatching { la(ctx).startAppDetailsActivity(a.component, Process.myUserHandle(), null, null) }.onFailure {
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.pkg}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun uninstall(ctx: Context, a: AppItem) {
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${a.pkg}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun pkgFor(ctx: Context, i: Intent): String? =
        runCatching { ctx.packageManager.resolveActivity(i, 0)?.activityInfo?.packageName }.getOrNull()
            ?.takeIf { it != "android" }

    /** Primeira vez: dock com telefone, mensagens, navegador e câmera; tela inicial com apps populares. */
    fun defaults(ctx: Context, apps: List<AppItem>): Pair<List<String>, List<String>> {
        fun keyOf(pkg: String?) = apps.firstOrNull { it.pkg == pkg }?.key
        val dock = listOfNotNull(
            keyOf(pkgFor(ctx, Intent(Intent.ACTION_DIAL))),
            keyOf(pkgFor(ctx, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING))),
            keyOf(pkgFor(ctx, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER))),
            keyOf(pkgFor(ctx, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))),
        ).distinct()
        val popular = listOf(
            "com.whatsapp", "com.instagram.android", "com.google.android.youtube", "com.spotify.music",
            "com.google.android.gm", "com.google.android.apps.maps", "com.android.vending",
            "com.sec.android.gallery3d", "com.google.android.apps.photos", "com.sec.android.app.clockpackage",
            "com.samsung.android.calendar", "com.google.android.calendar", "com.netflix.mediaclient",
            "com.zhiliaoapp.musically", "com.twitter.android", "com.discord", "com.android.settings",
            "com.mbgsom.wallpapers", "com.mbgsom.led",
        )
        val pinned = ArrayList<String>()
        for (p in popular) keyOf(p)?.let { if (it !in dock && it !in pinned) pinned += it }
        for (a in apps) { if (pinned.size >= 12) break; if (a.key !in dock && a.key !in pinned) pinned += a.key }
        return pinned to dock
    }

    /** Puxa a barra de notificações (gesto de arrastar para baixo). */
    fun expandNotifications(ctx: Context) {
        runCatching {
            val sb = ctx.getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sb)
        }
    }
}
