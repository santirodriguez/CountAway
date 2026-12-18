package com.santiagorodriguez.countaway.data

import android.content.Context
import com.santiagorodriguez.countaway.model.CountdownDocument
import com.santiagorodriguez.countaway.model.EventTag
import com.santiagorodriguez.countaway.countdown.CountdownTime
import com.santiagorodriguez.countaway.backup.AutoBackupScheduler
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.notification.ArrivalNotificationPolicy
import com.santiagorodriguez.countaway.notification.ArrivalNotificationScheduler
import com.santiagorodriguez.countaway.notification.ArrivalNotificationState
import com.santiagorodriguez.countaway.notification.ArrivalNotifier
import com.santiagorodriguez.countaway.widget.CountdownWidgetProvider
import com.santiagorodriguez.countaway.widget.TimeWidgetProvider
import com.santiagorodriguez.countaway.widget.WidgetUpdateScheduler

/** Called on CountdownIo: persistence and its follow-up work outlive the initiating UI. */
class CountdownMutations(context: Context) {
    private val context = context.applicationContext
    private val repository = CountdownRepository(this.context)

    fun save(expectedRevision: String?, previous: CountdownEvent?, event: CountdownEvent): CountdownMutationResult {
        val updated = when {
            previous?.archived == true && !event.archived ->
                ArrivalNotificationPolicy.restore(event, CountdownTime.snapshot().now)
            ArrivalNotificationPolicy.shouldResetDeliveryState(previous, event) -> event.copy(skippedReminderDate = null)
            else -> event
        }
        val result = repository.saveEventRevision(expectedRevision, updated)
        if (result == CountdownMutationResult.APPLIED) {
            if (ArrivalNotificationPolicy.shouldResetDeliveryState(previous, event)) {
                runCatching { ArrivalNotificationState(context).remove(event.id) }
            }
            runCatching { ArrivalNotifier.cancelEvent(context, event.id) }
            reconcile()
            AutoBackupScheduler.mutationCommitted(context)
        }
        return result
    }

    fun delete(id: String, expectedRevision: String): CountdownMutationResult {
        val result = repository.deleteEventRevision(id, expectedRevision)
        if (result == CountdownMutationResult.APPLIED) {
            runCatching { ArrivalNotificationState(context).remove(id) }
            runCatching { ArrivalNotifier.cancelEvent(context, id) }
            reconcile()
            AutoBackupScheduler.mutationCommitted(context)
        }
        return result
    }

    fun replaceCatalog(expected: CountdownDocument, tags: List<EventTag>): CountdownMutationResult {
        val result = repository.replaceCatalog(expected, tags)
        if (result == CountdownMutationResult.APPLIED) {
            reconcile()
            AutoBackupScheduler.mutationCommitted(context)
        }
        return result
    }

    fun applyImport(snapshot: CountdownImportSnapshot, expectedRevision: String) {
        try {
            repository.importPayload(snapshot.claimPayload(), expectedRevision)
            runCatching { ArrivalNotificationState(context).clear() }
            runCatching { ArrivalNotifier.cancelAllEventNotifications(context) }
            reconcile()
            AutoBackupScheduler.mutationCommitted(context)
        } finally {
            runCatching { snapshot.clear() }
        }
    }

    fun reconcile() {
        val time = CountdownTime.snapshot()
        ArrivalNotificationScheduler.invalidatePlan()
        runCatching { CountdownWidgetProvider.updateAllWidgets(context, time) }
        runCatching { TimeWidgetProvider.updateAllWidgets(context, time) }
        runCatching { com.santiagorodriguez.countaway.widget.UpcomingProvider.refresh(context, time) }
        runCatching { WidgetUpdateScheduler.ensureScheduled(context, time) }
        runCatching { ArrivalNotificationScheduler.ensureScheduled(context, time) }
    }
}
