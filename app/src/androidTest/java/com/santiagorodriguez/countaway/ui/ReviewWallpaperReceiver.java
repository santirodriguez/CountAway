package com.santiagorodriguez.countaway.ui;

import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.io.IOException;
import java.io.InputStream;

/**
 * Android starts the test APK alone for this broadcast. Its class loader does
 * not include CountAway or the Kotlin runtime provided by the target APK.
 * Keep this entry point entirely on platform APIs.
 */
public final class ReviewWallpaperReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!"countaway.REVIEW_SLED".equals(intent.getAction())
                || !context.getPackageName().endsWith(".test")
                || !("ranchu".equals(Build.HARDWARE) || "goldfish".equals(Build.HARDWARE))) {
            setResultData("sled-skipped");
            return;
        }

        try (InputStream image = context.getAssets().open("sled.webp")) {
            WallpaperManager manager = WallpaperManager.getInstance(context);
            int id = manager.setStream(image, null, false, WallpaperManager.FLAG_SYSTEM);
            int current = manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM);
            setResultData(id > 0 && id == current
                    ? "sled-installed-" + id
                    : "sled-mismatch-requested-" + id + "-current-" + current);
        } catch (IOException | RuntimeException error) {
            setResultData("sled-failed-" + error.getClass().getSimpleName());
        }
    }
}
