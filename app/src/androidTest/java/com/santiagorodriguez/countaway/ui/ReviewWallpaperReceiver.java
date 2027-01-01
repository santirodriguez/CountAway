package com.santiagorodriguez.countaway.ui;

import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;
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
            Bitmap scene = BitmapFactory.decodeStream(image);
            if (scene == null) {
                throw new IOException("Cannot decode sled wallpaper");
            }
            int id = manager.setBitmap(frameAboveDock(scene), null, false, WallpaperManager.FLAG_SYSTEM);
            int current = manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM);
            setResultData(id > 0 && id == current
                    ? "sled-installed-" + id
                    : "sled-mismatch-requested-" + id + "-current-" + current);
        } catch (IOException | RuntimeException error) {
            setResultData("sled-failed-" + error.getClass().getSimpleName());
        }
    }

    private static Bitmap frameAboveDock(Bitmap scene) {
        int width = scene.getWidth();
        int height = scene.getHeight();
        // Lift the sled clear of Pixel Launcher's dock. Extend only the empty snow
        // below it, keeping the illustration at its original scale.
        Bitmap framed = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint();
        paint.setShader(new BitmapShader(scene, Shader.TileMode.CLAMP, Shader.TileMode.MIRROR));
        Canvas canvas = new Canvas(framed);
        int lift = height / 10;
        canvas.translate(0, -lift);
        canvas.drawRect(0, 0, width, height + lift, paint);
        return framed;
    }
}
