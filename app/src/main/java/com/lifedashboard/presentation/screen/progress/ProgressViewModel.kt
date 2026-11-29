package com.lifedashboard.presentation.screen.progress

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifedashboard.core.util.Today
import com.lifedashboard.data.local.dao.BodyDao
import com.lifedashboard.data.local.dao.HealthDao
import com.lifedashboard.data.local.dao.WeightDao
import com.lifedashboard.data.local.entity.BodyMeasurementEntity
import com.lifedashboard.data.local.entity.HealthDataEntity
import com.lifedashboard.data.local.entity.ProgressPhotoEntity
import com.lifedashboard.data.local.entity.WeightEntryEntity
import com.lifedashboard.data.repository.HistoryRepository
import com.lifedashboard.data.repository.UserPreferencesRepository
import com.lifedashboard.domain.history.DaySummary
import com.lifedashboard.domain.history.HistoryMath
import com.lifedashboard.domain.history.StreakInfo
import com.lifedashboard.domain.insights.InsightEngine
import com.lifedashboard.domain.insights.WeeklySummary
import com.lifedashboard.domain.progress.SleepRegularity
import com.lifedashboard.domain.progress.SleepStats
import com.lifedashboard.domain.progress.TrendPoint
import com.lifedashboard.domain.progress.WeightOutlook
import com.lifedashboard.domain.progress.WeightTrend
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

enum class ProgressTab(val label: String) { PESO("Peso"), CUERPO("Cuerpo"), SUENO("Sueño"), SEMANA("Semana") }

/** Objetivo de la semana con su progreso. */
data class WeekGoal(val label: String, val done: Int, val goal: Int, val unit: String = "días")

data class ProgressUiState(
    // Peso
    val weights: List<WeightEntryEntity> = emptyList(),
    val trend: List<TrendPoint> = emptyList(),
    val outlook: WeightOutlook? = null,
    val targetWeightKg: Float = 0f,
    val profileWeightKg: Float = 75f,
    // Cuerpo
    val measurements: List<BodyMeasurementEntity> = emptyList(),
    val photos: List<ProgressPhotoEntity> = emptyList(),
    // Sueño y corazón
    val health: List<HealthDataEntity> = emptyList(),   // últimos 30 días, del más antiguo al más reciente
    val regularity: SleepRegularity? = null,
    val sleepDebt7: Float = 0f,
    val sleepTarget: Float = 8f,
    // Semana
    val weekMonday: LocalDate = Today.date.value.with(DayOfWeek.MONDAY),
    val week: WeeklySummary? = null,
    val weekDays: List<DaySummary> = emptyList(),
    val goals: List<WeekGoal> = emptyList(),
    val streak: StreakInfo? = null,
    val insight: String? = null,
)

@HiltViewModel
class ProgressViewModel @Inject constructor(
    private val weightDao: WeightDao,
    private val bodyDao: BodyDao,
    private val healthDao: HealthDao,
    private val history: HistoryRepository,
    private val prefs: UserPreferencesRepository,
    private val energyTargets: com.lifedashboard.data.repository.EnergyTargetsManager,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(ProgressUiState())
    val state: StateFlow<ProgressUiState> = _state.asStateFlow()

    val photoDir: File get() = File(context.filesDir, "progress").apply { mkdirs() }
    private val zone = ZoneId.systemDefault()

    init {
        combine(weightDao.observeAllWeights(), prefs.userGoals) { w, g -> w to g }.onEach { (w, g) ->
            val today = Today.date.value
            val entries = w.map { Instant.ofEpochMilli(it.dateMillis).atZone(zone).toLocalDate() to it.weightKg }
            val trend = WeightTrend.trend(entries, today)
            _state.update {
                it.copy(
                    weights = w, trend = trend, targetWeightKg = g.targetWeightKg, profileWeightKg = g.weightKg,
                    outlook = WeightTrend.outlook(trend, g.targetWeightKg.takeIf { t -> t > 0f }, today),
                    sleepTarget = g.sleepTargetHours,
                )
            }
        }.launchIn(viewModelScope)

        bodyDao.observeMeasurements().onEach { l -> _state.update { it.copy(measurements = l) } }.launchIn(viewModelScope)
        bodyDao.observePhotos().onEach { l -> _state.update { it.copy(photos = l) } }.launchIn(viewModelScope)

        combine(healthDao.observeLastNDays(30), prefs.userGoals) { h, g -> h to g }.onEach { (h, g) ->
            val sorted = h.sortedBy { it.dateMillis }
            val nights = sorted.filter { it.sleepStartMillis > 0 && it.sleepEndMillis > it.sleepStartMillis }
                .takeLast(14).map { it.sleepStartMillis to it.sleepEndMillis }
            _state.update {
                it.copy(
                    health = sorted,
                    regularity = SleepStats.regularity(nights),
                    sleepDebt7 = SleepStats.debtHours(sorted.takeLast(7).map { d -> d.sleepHours }, g.sleepTargetHours),
                )
            }
        }.launchIn(viewModelScope)

        setWeek(_state.value.weekMonday)
    }

    // ─── Peso ────────────────────────────────────────────────────────────────

    fun setTargetWeight(kg: Float) { viewModelScope.launch { prefs.updateTargetWeight(kg) } }

    fun logWeight(kg: Float) {
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val id = weightDao.upsert(WeightEntryEntity(dateMillis = now, weightKg = kg))
            com.lifedashboard.core.health.HealthConnectWriter.writeWeight(context, id, kg, now)
            prefs.updateWeight(kg)
            energyTargets.recalculate()
            com.lifedashboard.core.worker.WidgetUpdateWorker.updateAllWidgets(context)
        }
    }

    fun deleteWeight(w: WeightEntryEntity) {
        viewModelScope.launch(Dispatchers.IO) { weightDao.deleteById(w.id); com.lifedashboard.core.health.HealthConnectWriter.deleteWeight(context, w.id) }
    }

    // ─── Medidas y fotos ─────────────────────────────────────────────────────

    fun saveMeasurement(m: BodyMeasurementEntity) { viewModelScope.launch(Dispatchers.IO) { bodyDao.upsertMeasurement(m) } }
    fun deleteMeasurement(m: BodyMeasurementEntity) { viewModelScope.launch(Dispatchers.IO) { bodyDao.deleteMeasurement(m.id) } }

    /** Copia la foto a la carpeta privada de la app, reducida a 1600 px, y la apunta. */
    fun addPhoto(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val bmp = context.contentResolver.openInputStream(uri)?.use { decodeScaled(it.readBytes(), 1600) } ?: return@launch
                val name = "foto-${System.currentTimeMillis()}.jpg"
                File(photoDir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                bodyDao.insertPhoto(ProgressPhotoEntity(dateMillis = System.currentTimeMillis(), fileName = name))
            } catch (_: Exception) { }
        }
    }

    fun deletePhoto(p: ProgressPhotoEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            File(photoDir, p.fileName).delete()
            bodyDao.deletePhoto(p.id)
        }
    }

    private fun decodeScaled(bytes: ByteArray, max: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= max) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val rotated = rotateFromExif(bytes, bmp)
        val scale = max.toFloat() / maxOf(rotated.width, rotated.height)
        return if (scale < 1f) Bitmap.createScaledBitmap(rotated, (rotated.width * scale).toInt(), (rotated.height * scale).toInt(), true) else rotated
    }

    private fun rotateFromExif(bytes: ByteArray, bmp: Bitmap): Bitmap = try {
        val exif = androidx.exifinterface.media.ExifInterface(bytes.inputStream())
        val deg = when (exif.getAttributeInt(androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION, 1)) {
            androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (deg == 0f) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, android.graphics.Matrix().apply { postRotate(deg) }, true)
    } catch (_: Exception) { bmp }

    // ─── Semana ──────────────────────────────────────────────────────────────

    private var weekJob: Job? = null

    fun setWeek(monday: LocalDate) {
        _state.update { it.copy(weekMonday = monday) }
        weekJob?.cancel()
        val today = Today.date.value
        weekJob = combine(history.observe(today.minusDays(400), today), prefs.userGoals) { days, g -> days to g }
            .onEach { (days, g) ->
                val week = (0..6).mapNotNull { days[monday.plusDays(it.toLong())] }
                val elapsed = (0..6).count { !monday.plusDays(it.toLong()).isAfter(today) }
                val goals = listOf(
                    WeekGoal("Pasos (${"%,d".format(java.util.Locale("es", "ES"), g.stepsTarget)} o más)", week.count { it.steps >= g.stepsTarget }, 5),
                    WeekGoal("Dormir ${"%.0f".format(g.sleepTargetHours - 0.5f)} h o más", week.count { it.sleepHours >= g.sleepTargetHours - 0.5f }, 5),
                    WeekGoal("Comidas registradas", week.count { it.intakeKcal > 0f }, elapsed.coerceAtLeast(1)),
                    WeekGoal("Entrenos", week.count { it.trained }, g.workoutDaysTarget.coerceIn(1, 7), "sesiones"),
                )
                val insight = withContext(Dispatchers.Default) {
                    InsightEngine.analyze(days.filterKeys { it.isAfter(today.minusDays(60)) }, g.sleepTargetHours, g.stepsTarget).firstOrNull()?.text
                }
                _state.update {
                    it.copy(
                        week = WeeklySummary.build(days, monday),
                        weekDays = (0..6).map { i -> days[monday.plusDays(i.toLong())] ?: DaySummary(monday.plusDays(i.toLong())) },
                        goals = goals,
                        streak = HistoryMath.streak(days, today),
                        insight = insight,
                    )
                }
            }.flowOn(Dispatchers.IO).launchIn(viewModelScope)
    }
}
