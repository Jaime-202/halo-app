package com.lifedashboard.core.worker

import android.content.Context
import androidx.work.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Centraliza el registro y programación de todos los Workers.
 * Se llama desde MainActivity al arrancar la app y en onBoot.
 */
@Singleton
class WorkManagerScheduler @Inject constructor(
    private val context: Context
) {
    private val workManager by lazy { WorkManager.getInstance(context) }

    /** Programa todos los workers si no están ya activos */
    fun scheduleAll() {
        scheduleHealthConnectSync()
        scheduleWidgetUpdates()
        scheduleAutomaticReminders()
    }

    /**
     * Avisos automáticos de la app (dormir, resumen, revisión nocturna, agua).
     * Son plantillas opcionales: solo se programan si están activadas en Ajustes.
     */
    fun scheduleAutomaticReminders() {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val g = com.lifedashboard.data.repository.UserPreferencesRepository(context).userGoals.first()
            if (g.bedtimeReminderEnabled) {
                scheduleBedtimeReminder(g.wakeUpHour, g.wakeUpMinute, g.sleepTargetHours, g.bedtimeReminderMinutesBefore)
            } else cancelBedtimeReminder()
            if (g.dailyReminders) scheduleDailySummaryReminder() else cancelDailySummaryReminder()
            if (g.eveningReview) scheduleEveningReviewReminder() else cancelEveningReviewReminder()
            if (g.hydrationReminder) scheduleHydrationReminder() else cancelHydrationReminder()
            if (g.proteinReminder) scheduleProteinReminder() else cancelProteinReminder()
            if (g.weeklySummary) scheduleWeeklySummary() else cancelWeeklySummary()
        }
    }

    fun scheduleBedtimeReminder(
        wakeUpHour: Int = 8,
        wakeUpMinute: Int = 30,
        sleepTargetHours: Float = 8.0f,
        minutesBefore: Int = 30
    ) {
        val calendar = java.util.Calendar.getInstance()
        val nowMillis = calendar.timeInMillis

        val wakeUpMinutes = wakeUpHour * 60 + wakeUpMinute
        val sleepMinutes = (sleepTargetHours * 60).toInt()
        var bedtimeMinutes = (wakeUpMinutes - sleepMinutes) % 1440
        if (bedtimeMinutes < 0) bedtimeMinutes += 1440

        var reminderMinutes = (bedtimeMinutes - minutesBefore) % 1440
        if (reminderMinutes < 0) reminderMinutes += 1440

        val reminderHour = reminderMinutes / 60
        val reminderMinute = reminderMinutes % 60

        val targetCalendar = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, reminderHour)
            set(java.util.Calendar.MINUTE, reminderMinute)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }

        if (targetCalendar.timeInMillis <= nowMillis) {
            targetCalendar.add(java.util.Calendar.DAY_OF_YEAR, 1)
        }

        val initialDelayMillis = targetCalendar.timeInMillis - nowMillis

        val request = OneTimeWorkRequestBuilder<BedtimeReminderWorker>()
            .setInitialDelay(initialDelayMillis, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()

        workManager.enqueueUniqueWork(
            BedtimeReminderWorker.WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun cancelBedtimeReminder() {
        workManager.cancelUniqueWork(BedtimeReminderWorker.WORK_NAME)
    }

    fun scheduleDailySummaryReminder(
        wakeUpHour: Int = 8,
        wakeUpMinute: Int = 30
    ) {
        val calendar = java.util.Calendar.getInstance()
        val nowMillis = calendar.timeInMillis

        val targetCalendar = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, wakeUpHour)
            set(java.util.Calendar.MINUTE, wakeUpMinute)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }

        if (targetCalendar.timeInMillis <= nowMillis) {
            targetCalendar.add(java.util.Calendar.DAY_OF_YEAR, 1)
        }

        val initialDelayMillis = targetCalendar.timeInMillis - nowMillis

        val request = OneTimeWorkRequestBuilder<DailySummaryWorker>()
            .setInitialDelay(initialDelayMillis, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()

        workManager.enqueueUniqueWork(
            DailySummaryWorker.WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun cancelDailySummaryReminder() {
        workManager.cancelUniqueWork(DailySummaryWorker.WORK_NAME)
    }

    fun scheduleEveningReviewReminder(
        hour: Int = 21,
        minute: Int = 30
    ) {
        val calendar = java.util.Calendar.getInstance()
        val nowMillis = calendar.timeInMillis

        val targetCalendar = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, hour)
            set(java.util.Calendar.MINUTE, minute)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }

        if (targetCalendar.timeInMillis <= nowMillis) {
            targetCalendar.add(java.util.Calendar.DAY_OF_YEAR, 1)
        }

        val initialDelayMillis = targetCalendar.timeInMillis - nowMillis

        val request = OneTimeWorkRequestBuilder<EveningReviewWorker>()
            .setInitialDelay(initialDelayMillis, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()

        workManager.enqueueUniqueWork(
            EveningReviewWorker.WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun cancelEveningReviewReminder() {
        workManager.cancelUniqueWork(EveningReviewWorker.WORK_NAME)
    }

    /** Aviso de agua: se comprueba cada hora y solo avisa si vas por detrás. */
    fun scheduleHydrationReminder() {
        val request = androidx.work.PeriodicWorkRequestBuilder<HydrationReminderWorker>(1, java.util.concurrent.TimeUnit.HOURS).build()
        workManager.enqueueUniquePeriodicWork(HydrationReminderWorker.WORK_NAME, androidx.work.ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Resumen semanal: el próximo domingo a las 20:00. */
    fun scheduleWeeklySummary() {
        val now = java.time.LocalDateTime.now()
        var next = now.toLocalDate().with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.SUNDAY)).atTime(20, 0)
        if (!next.isAfter(now)) next = next.plusWeeks(1)
        val delay = java.time.Duration.between(now, next).toMillis()
        val request = OneTimeWorkRequestBuilder<WeeklySummaryWorker>()
            .setInitialDelay(delay, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()
        workManager.enqueueUniqueWork(WeeklySummaryWorker.WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancelWeeklySummary() {
        workManager.cancelUniqueWork(WeeklySummaryWorker.WORK_NAME)
    }

    /** Aviso de proteína: se comprueba cada hora y avisa como mucho una vez al día. */
    fun scheduleProteinReminder() {
        val request = androidx.work.PeriodicWorkRequestBuilder<ProteinReminderWorker>(1, java.util.concurrent.TimeUnit.HOURS).build()
        workManager.enqueueUniquePeriodicWork(ProteinReminderWorker.WORK_NAME, androidx.work.ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun cancelProteinReminder() = workManager.cancelUniqueWork(ProteinReminderWorker.WORK_NAME)

    fun cancelHydrationReminder() {
        workManager.cancelUniqueWork(HydrationReminderWorker.WORK_NAME)
    }

    fun scheduleHealthConnectSync(frequency: String = "30_MIN") {
        if (frequency == "MANUAL") {
            workManager.cancelUniqueWork(HealthConnectSyncWorker.WORK_NAME)
            return
        }

        val intervalMinutes = when (frequency) {
            "15_MIN" -> 15L
            "30_MIN" -> 30L
            "60_MIN" -> 60L
            else -> 30L
        }

        workManager.enqueueUniquePeriodicWork(
            HealthConnectSyncWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            HealthConnectSyncWorker.buildRequest(intervalMinutes)
        )
    }

    fun scheduleWidgetUpdates() {
        workManager.enqueueUniquePeriodicWork(
            WidgetUpdateWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            WidgetUpdateWorker.buildPeriodicRequest()
        )
    }

    /** Fuerza ejecución inmediata de Health Connect y actualiza los widgets al instante */
    fun runHealthSyncNow() {
        val syncRequest = OneTimeWorkRequestBuilder<HealthConnectSyncWorker>().build()
        val widgetRequest = OneTimeWorkRequestBuilder<WidgetUpdateWorker>().build()
        workManager.beginWith(syncRequest)
            .then(widgetRequest)
            .enqueue()
    }

    fun cancelAll() {
        workManager.cancelAllWork()
    }
}
