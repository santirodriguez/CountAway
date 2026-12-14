package com.santiagorodriguez.countaway.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.santiagorodriguez.countaway.countdown.CountdownTime
import com.santiagorodriguez.countaway.backup.AutoBackupScheduler
import com.santiagorodriguez.countaway.data.CountdownIo
import com.santiagorodriguez.countaway.data.CountdownLoadResult
import com.santiagorodriguez.countaway.data.CountdownRepository
import com.santiagorodriguez.countaway.notification.ArrivalNotificationScheduler
import com.santiagorodriguez.countaway.notification.ArrivalNotifier

class WidgetRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (!WidgetRefreshActionPolicy.shouldRefresh(intent?.action)) return

        val pending = goAsync()
        val appContext = context.applicationContext
        val snapshot = CountdownTime.snapshot()

        CountdownIo.execute {
            try {
                when (val result = CountdownRepository(appContext).loadResult()) {
                    is CountdownLoadResult.Success ->
                        ArrivalNotifier.reconcileVisibleNotifications(appContext, result.events, snapshot)
                    is CountdownLoadResult.Failure -> Unit
                }
                runCatching { CountdownWidgetProvider.updateAllWidgets(appContext, snapshot) }
                runCatching { UpcomingProvider.refresh(appContext, snapshot) }
                runCatching { TimeWidgetProvider.updateAllWidgets(appContext, snapshot) }
                    .onFailure { android.util.Log.e("CountAwayTimeWidget",
                        "Time widget refresh failed without affecting classic widgets", it) }
                WidgetUpdateScheduler.ensureScheduled(appContext, snapshot)
                if (intent?.action in setOf(Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
                        Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) {
                    ArrivalNotificationScheduler.invalidatePlan()
                }
                ArrivalNotificationScheduler.ensureScheduled(appContext, snapshot)
                if (intent?.action == Intent.ACTION_BOOT_COMPLETED ||
                    intent?.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                    runCatching { AutoBackupScheduler.ensureScheduled(appContext) }
                }
            } finally {
                pending.finish()
            }
        }
    }
}

internal object WidgetRefreshActionPolicy {
    private val refreshActions = setOf(
        WidgetUpdateScheduler.ACTION_DAILY_REFRESH,
        UpcomingProvider.ACTION,
        TimeWidgetBoundaryScheduler.ACTION_TARGET_BOUNDARY,
        Intent.ACTION_BOOT_COMPLETED,
        Intent.ACTION_MY_PACKAGE_REPLACED,
        Intent.ACTION_TIME_CHANGED,
        Intent.ACTION_TIMEZONE_CHANGED,
        Intent.ACTION_DATE_CHANGED,
        Intent.ACTION_LOCALE_CHANGED,
    )

    fun shouldRefresh(action: String?): Boolean = action in refreshActions
}
