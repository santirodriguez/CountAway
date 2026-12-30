package com.santiagorodriguez.countaway.ui

import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

/** Runs in the test APK's own process, never under CountAway's UID. */
class ReviewWallpaperReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Build.HARDWARE !in setOf("ranchu", "goldfish") ||
            !context.packageName.endsWith(".test") || intent.action != "countaway.REVIEW_SLED") return
        val manager = WallpaperManager.getInstance(context)
        val id = context.assets.open("sled.webp").use {
            manager.setStream(it, null, false, WallpaperManager.FLAG_SYSTEM)
        }
        if (id > 0 && manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM) == id) {
            resultData = "sled-installed-$id"
        }
    }
}
