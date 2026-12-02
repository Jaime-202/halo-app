package com.lifedashboard.presentation.screen.insights

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifedashboard.core.report.PdfReportWriter
import com.lifedashboard.data.remote.gemini.GeminiApiService
import com.lifedashboard.data.repository.HistoryRepository
import com.lifedashboard.data.repository.UserGoals
import com.lifedashboard.data.repository.UserPreferencesRepository
import com.lifedashboard.domain.report.DataDigest
import com.lifedashboard.domain.report.MonthReport
import com.lifedashboard.domain.report.ReportTargets
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

data class AskEntry(val question: String, val answer: String? = null, val error: String? = null)

data class DataToolsState(
    val reportBusy: Boolean = false,
    val reportError: String? = null,
    val asking: Boolean = false,
    val history: List<AskEntry> = emptyList(),
    val hasApiKey: Boolean = true,
)

/** Informe mensual en PDF y "Pregúntale a tus datos". */
@HiltViewModel
class DataToolsViewModel @Inject constructor(
    private val history: HistoryRepository,
    private val prefs: UserPreferencesRepository,
    private val gemini: GeminiApiService,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(DataToolsState())
    val state: StateFlow<DataToolsState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val key = prefs.userGoals.first().geminiApiKey
            _state.update { it.copy(hasApiKey = key.isNotBlank() || com.lifedashboard.BuildConfig.GEMINI_API_KEY.let { k -> k.isNotBlank() && !k.contains("PEGA_AQUI") }) }
        }
    }

    private fun targets(g: UserGoals) = ReportTargets(
        steps = g.stepsTarget, sleepHours = g.sleepTargetHours, kcal = g.caloriesTarget,
        proteinG = g.proteinTargetGrams, workoutDays = g.workoutDaysTarget, targetWeightKg = g.targetWeightKg,
    )

    /** Crea el PDF del mes y abre el menú de compartir. */
    fun shareMonthReport(month: YearMonth) {
        if (_state.value.reportBusy) return
        _state.update { it.copy(reportBusy = true, reportError = null) }
        viewModelScope.launch {
            try {
                val g = prefs.userGoals.first()
                val days = history.observe(month.atDay(1), month.atEndOfMonth()).first()
                val stats = MonthReport.build(month, days.values, targets(g))
                if (stats.daysWithData == 0) {
                    _state.update { it.copy(reportBusy = false, reportError = "No hay datos en ese mes.") }
                    return@launch
                }
                val file = withContext(Dispatchers.IO) { PdfReportWriter.write(context, stats, targets(g), g.userName) }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "Informe de Halo · $month")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(send, "Compartir informe").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                _state.update { it.copy(reportBusy = false) }
            } catch (e: Exception) {
                _state.update { it.copy(reportBusy = false, reportError = "No se pudo crear el informe: ${e.message}") }
            }
        }
    }

    fun clearReportError() = _state.update { it.copy(reportError = null) }

    /** Pregunta a Gemini con un resumen de los últimos 60 días. */
    fun ask(question: String) {
        val q = question.trim()
        if (q.isBlank() || _state.value.asking) return
        _state.update { it.copy(asking = true, history = it.history + AskEntry(q)) }
        viewModelScope.launch {
            val g = prefs.userGoals.first()
            val today = LocalDate.now()
            val days = history.observe(today.minusDays(59), today).first()
            val digest = DataDigest.build(days.values, targets(g), g.primaryGoal, today)
            val result = gemini.askAboutData(DataDigest.prompt(digest, q))
            _state.update { s ->
                val last = s.history.last().let { e ->
                    result.fold({ e.copy(answer = it) }, { e.copy(error = it.message ?: "Error desconocido") })
                }
                s.copy(asking = false, history = s.history.dropLast(1) + last)
            }
        }
    }
}
