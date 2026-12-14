package com.santiagorodriguez.countaway.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews
import kotlin.math.roundToInt
import com.santiagorodriguez.countaway.countdown.CountdownTime
import com.santiagorodriguez.countaway.countdown.CountdownTimeSnapshot
import com.santiagorodriguez.countaway.data.CountdownIo
import com.santiagorodriguez.countaway.data.CountdownLoadResult
import com.santiagorodriguez.countaway.data.CountdownRepository
import com.santiagorodriguez.countaway.ui.LanguageManager

class UpcomingProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        val app = context.applicationContext
        CountdownIo.execute {
            try {
                refresh(app, CountdownTime.snapshot())
                WidgetUpdateScheduler.ensureScheduled(app)
            } finally {
                pending?.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        onUpdate(context, manager, intArrayOf(id))
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val edit = preferences(context).edit()
        appWidgetIds.forEach { edit.remove(it.toString()) }
        edit.apply()
        onUpdate(context, AppWidgetManager.getInstance(context), intArrayOf())
    }

    override fun onRestored(context: Context, oldWidgetIds: IntArray, newWidgetIds: IntArray) {
        val prefs = preferences(context)
        val saved = oldWidgetIds.map { prefs.getString(it.toString(), null) }
        val edit = prefs.edit()
        oldWidgetIds.forEach { edit.remove(it.toString()) }
        newWidgetIds.forEachIndexed { index, id -> edit.putString(id.toString(), saved.getOrNull(index)) }
        edit.apply()
        if (Build.VERSION.SDK_INT >= 30) {
            val manager = AppWidgetManager.getInstance(context)
            newWidgetIds.forEach { id ->
                runCatching { manager.updateAppWidgetOptions(id, Bundle().apply {
                    putBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED, true)
                }) }
            }
        }
    }

    internal companion object {
        fun preferences(context: Context) = context.getSharedPreferences("upcoming_widgets", Context.MODE_PRIVATE)

        fun owns(context: Context, id: Int) = WidgetInstanceValidator.isOwnedBy(
            AppWidgetManager.getInstance(context), id, ComponentName(context, UpcomingProvider::class.java))

        fun style(context: Context, id: Int) =
            UpcomingStyle.decode(preferences(context).getString(id.toString(), null))

        fun refresh(context: Context, snapshot: CountdownTimeSnapshot) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, UpcomingProvider::class.java))
            val next = manager.getAppWidgetIds(ComponentName(context, CountdownWidgetProvider::class.java))
                .any { WidgetPreferences(context).get(it)?.eventSelection == WidgetEventSelection.NEXT }
            val alarm = context.getSystemService(AlarmManager::class.java)
            val callback = PendingIntent.getBroadcast(context, 0,
                Intent(context, WidgetRefreshReceiver::class.java).setAction(ACTION),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            if (ids.isEmpty() && !next) {
                alarm.cancel(callback)
                return
            }
            val document = (CountdownRepository(context).loadResult() as? CountdownLoadResult.Success)?.document
            val boundary = UpcomingSelection.boundary(document?.events.orEmpty(), snapshot.now)
            runCatching { alarm.set(AlarmManager.RTC, boundary.toInstant().toEpochMilli(), callback) }
            val display = LanguageManager.localizedContext(context)
            WidgetBatchUpdate.forEach(ids, { id ->
                val renderer = UpcomingRenderer(display, id, document, snapshot, style(context, id))
                manager.updateAppWidget(id, views(renderer, manager.getAppWidgetOptions(id),
                    display.resources.displayMetrics.density))
            }, { id, _ ->
                runCatching { manager.updateAppWidget(id, RemoteViews(display.packageName,
                    com.santiagorodriguez.countaway.R.layout.widget_upcoming)) }
            })
        }

        const val ACTION = "com.santiagorodriguez.countaway.widget.UPCOMING_BOUNDARY"

        fun dimensions(options: Bundle) = WidgetHostGeometry.legacy(
            WidgetLegacyOptions(options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH),
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH),
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT),
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)),
            WidgetLegacyDefaults(280, 280, 210, 210))

        @Suppress("DEPRECATION")
        private fun views(renderer: UpcomingRenderer, options: Bundle, density: Float): RemoteViews {
            if (Build.VERSION.SDK_INT >= 31) {
                val candidates = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                    .orEmpty().map { WidgetHostDimensions(it.width, it.height) }
                val sizes = WidgetHostGeometry.responsive(candidates, density)
                if (sizes.isNotEmpty()) return RemoteViews(sizes.associate {
                    SizeF(it.widthDp, it.heightDp) to renderer.render(it.widthDp.roundToInt(), it.heightDp.roundToInt())
                })
            }
            val pair = dimensions(options)
            return RemoteViews(renderer.render(pair.landscape.widthDp, pair.landscape.heightDp),
                renderer.render(pair.portrait.widthDp, pair.portrait.heightDp))
        }
    }
}
