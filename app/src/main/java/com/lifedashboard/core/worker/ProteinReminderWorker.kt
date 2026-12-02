package com.lifedashboard.core.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.lifedashboard.core.notification.NotificationHelper
import com.lifedashboard.data.local.dao.MealDao
import com.lifedashboard.data.repository.UserPreferencesRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Aviso de proteína (opcional): entre las 16 y las 19 h, una vez al día, si ya has apuntado
 * algo y llevas menos de la mitad de tu objetivo de proteína.
 */
@HiltWorker
class ProteinReminderWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val prefs: UserPreferencesRepository,
    private val mealDao: MealDao,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val g = prefs.userGoals.first()
        if (!g.proteinReminder || g.proteinTargetGrams <= 0f) return Result.success()
        if (LocalTime.now().hour !in 16..19) return Result.success()
        val today = LocalDate.now()
        val sp = context.getSharedPreferences("protein_reminder", Context.MODE_PRIVATE)
        if (sp.getLong("day", 0L) == today.toEpochDay()) return Result.success()
        val zone = ZoneId.systemDefault()
        val meals = mealDao.getMealsBetween(today.atStartOfDay(zone).toInstant().toEpochMilli(), today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1)
        if (meals.isEmpty()) return Result.success()
        val protein = meals.sumOf { it.protein.toDouble() }.toFloat()
        if (shouldRemind(protein, g.proteinTargetGrams)) {
            NotificationHelper.showProteinReminder(context, (g.proteinTargetGrams - protein).roundToInt())
            sp.edit().putLong("day", today.toEpochDay()).apply()
        }
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "halo_protein_reminder"
        fun shouldRemind(proteinG: Float, targetG: Float) = targetG > 0f && proteinG < targetG * 0.5f
    }
}
