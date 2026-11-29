package com.lifedashboard.core.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.lifedashboard.core.notification.NotificationHelper
import com.lifedashboard.core.water.WaterLogger
import com.lifedashboard.data.repository.UserPreferencesRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.time.LocalTime

/**
 * Aviso de agua: entre las 9 y las 21 h, como mucho cada 2 horas, y solo si vas por detrás
 * del ritmo para llegar a tu objetivo. La notificación trae botones para sumar agua.
 */
@HiltWorker
class HydrationReminderWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted workerParams: WorkerParameters,
    private val userPreferences: UserPreferencesRepository
) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        val g = userPreferences.userGoals.first()
        if (!g.hydrationReminder || g.waterTargetMl <= 0) return Result.success()
        val now = LocalTime.now()
        val minutes = now.hour * 60 + now.minute
        if (minutes !in START..END) return Result.success()
        val prefs = context.getSharedPreferences("water_reminder", Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - prefs.getLong("last", 0L) < 2 * 3_600_000L) return Result.success()
        val drunk = WaterLogger.todayMl(context)
        if (drunk + 250 >= expected(g.waterTargetMl, minutes)) return Result.success()
        NotificationHelper.showWaterReminder(context, drunk, g.waterTargetMl)
        prefs.edit().putLong("last", System.currentTimeMillis()).apply()
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "vital_hydration_reminder_work"
        private const val START = 9 * 60
        private const val END = 21 * 60

        /** Lo que deberías llevar a esta hora para llegar al objetivo a las 21 h. */
        fun expected(targetMl: Int, minutes: Int): Int =
            (targetMl * ((minutes - START).coerceIn(0, END - START).toFloat() / (END - START))).toInt()
    }
}
