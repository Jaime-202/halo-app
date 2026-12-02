package com.lifedashboard.domain.report

import com.lifedashboard.domain.history.DaySummary
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** Objetivos que se comparan en el informe. */
data class ReportTargets(
    val steps: Int,
    val sleepHours: Float,
    val kcal: Float,
    val proteinG: Float,
    val workoutDays: Int,
    val targetWeightKg: Float = 0f,
)

/** Resumen de un mes para el informe en PDF. Todo se calcula solo con días que tienen datos. */
data class MonthStats(
    val month: YearMonth,
    val daysWithData: Int,
    // Peso
    val weightStart: Float?,
    val weightEnd: Float?,
    val weightMin: Float?,
    val weightMax: Float?,
    val weighIns: Int,
    val weights: List<Pair<LocalDate, Float>>,
    // Comida (solo días con registro completo)
    val foodDays: Int,
    val avgKcal: Float?,
    val avgProtein: Float?,
    val avgCarbs: Float?,
    val avgFat: Float?,
    val avgBalance: Float?,
    val daysInKcalRange: Int,
    val daysProteinOk: Int,
    // Sueño
    val sleepNights: Int,
    val avgSleep: Float?,
    val avgDeep: Float?,
    val avgRem: Float?,
    val nightsSleepOk: Int,
    // Actividad
    val stepDays: Int,
    val avgSteps: Int?,
    val daysStepsOk: Int,
    val trainingDays: Int,
    val workoutMinutes: Int,
    val avgRestingHr: Int?,
    // Ánimo y nota
    val avgMood: Float?,
    val avgScore: Int?,
    val dailySteps: List<Pair<LocalDate, Int>>,
    val dailySleep: List<Pair<LocalDate, Float>>,
) {
    val weightChange: Float? get() = if (weightStart != null && weightEnd != null && weighIns >= 2) weightEnd - weightStart else null
}

object MonthReport {

    /** ±10 % del objetivo de calorías cuenta como "en rango". */
    const val KCAL_TOLERANCE = 0.10f

    fun build(month: YearMonth, days: Collection<DaySummary>, t: ReportTargets): MonthStats {
        val inMonth = days.filter { YearMonth.from(it.date) == month && !it.isToday }.sortedBy { it.date }
        val weights = inMonth.mapNotNull { d -> d.weightKg?.takeIf { it > 0f }?.let { d.date to it } }
        val food = inMonth.filter { it.intakeComplete && it.intakeKcal > 0f }
        val sleep = inMonth.filter { it.sleepHours >= 2f }
        val steps = inMonth.filter { it.steps > 0 }
        val phases = sleep.filter { it.sleepDeepHours + it.sleepRemHours > 0f }
        val hr = inMonth.filter { it.restingHr > 0 }
        val moods = inMonth.mapNotNull { it.mood }
        val scores = inMonth.mapNotNull { it.dayScore }

        fun avg(l: List<Float>) = if (l.isEmpty()) null else l.average().toFloat()

        return MonthStats(
            month = month,
            daysWithData = inMonth.count { it.hasData || it.steps > 0 || it.sleepHours > 0f || it.intakeKcal > 0f },
            weightStart = weights.firstOrNull()?.second,
            weightEnd = weights.lastOrNull()?.second,
            weightMin = weights.minOfOrNull { it.second },
            weightMax = weights.maxOfOrNull { it.second },
            weighIns = weights.size,
            weights = weights,
            foodDays = food.size,
            avgKcal = avg(food.map { it.intakeKcal }),
            avgProtein = avg(food.map { it.proteinG }),
            avgCarbs = avg(food.map { it.carbsG }),
            avgFat = avg(food.map { it.fatG }),
            avgBalance = avg(food.mapNotNull { it.balanceKcal }),
            daysInKcalRange = if (t.kcal > 0f) food.count { kotlin.math.abs(it.intakeKcal - t.kcal) <= t.kcal * KCAL_TOLERANCE } else 0,
            daysProteinOk = if (t.proteinG > 0f) food.count { it.proteinG >= t.proteinG * 0.9f } else 0,
            sleepNights = sleep.size,
            avgSleep = avg(sleep.map { it.sleepHours }),
            avgDeep = avg(phases.map { it.sleepDeepHours }),
            avgRem = avg(phases.map { it.sleepRemHours }),
            nightsSleepOk = sleep.count { it.sleepHours >= t.sleepHours - 0.25f },
            stepDays = steps.size,
            avgSteps = if (steps.isEmpty()) null else steps.map { it.steps }.average().roundToInt(),
            daysStepsOk = steps.count { it.steps >= t.steps },
            trainingDays = inMonth.count { it.trained },
            workoutMinutes = inMonth.sumOf { it.workoutMinutes },
            avgRestingHr = if (hr.isEmpty()) null else hr.map { it.restingHr }.average().roundToInt(),
            avgMood = if (moods.isEmpty()) null else moods.average().toFloat(),
            avgScore = if (scores.isEmpty()) null else scores.average().roundToInt(),
            dailySteps = inMonth.map { it.date to it.steps },
            dailySleep = inMonth.map { it.date to it.sleepHours },
        )
    }
}

/**
 * Resumen compacto de tus datos para preguntarle a Gemini. Solo cifras agregadas por día
 * (sin nombres de comidas, notas ni ubicación) y medias por día de la semana.
 */
object DataDigest {

    private val es = Locale("es", "ES")

    fun build(days: Collection<DaySummary>, t: ReportTargets, goal: String, today: LocalDate = LocalDate.now()): String {
        val list = days.filter { !it.date.isAfter(today) }.sortedBy { it.date }
        val sb = StringBuilder()
        sb.appendLine("OBJETIVOS: pasos ${t.steps}, sueño ${fmt(t.sleepHours)} h, ${t.kcal.roundToInt()} kcal, proteína ${t.proteinG.roundToInt()} g, ${t.workoutDays} entrenos/semana" +
            (if (t.targetWeightKg > 0f) ", peso objetivo ${fmt(t.targetWeightKg)} kg" else "") + ", meta: $goal")
        sb.appendLine("DÍAS (fecha;día;pasos;sueño h;profundo h;REM h;hora dormir;kcal comidas;proteína g;gasto kcal;entreno min;pulso reposo;peso kg;ánimo 1-5;nota Halo)")
        sb.appendLine("Vacío = sin dato. kcal solo si el día está completo. Hoy va a medias.")
        for (d in list) {
            val bed = if (d.sleepStartMillis > 0) java.time.Instant.ofEpochMilli(d.sleepStartMillis)
                .atZone(java.time.ZoneId.systemDefault()).toLocalTime().let { "%02d:%02d".format(it.hour, it.minute) } else ""
            val food = d.intakeComplete && d.intakeKcal > 0f
            sb.appendLine(listOf(
                d.date.toString(),
                d.date.dayOfWeek.getDisplayName(TextStyle.SHORT, es),
                if (d.steps > 0) d.steps.toString() else "",
                if (d.sleepHours > 0f) fmt(d.sleepHours) else "",
                if (d.sleepDeepHours > 0f) fmt(d.sleepDeepHours) else "",
                if (d.sleepRemHours > 0f) fmt(d.sleepRemHours) else "",
                bed,
                if (food) d.intakeKcal.roundToInt().toString() else "",
                if (food) d.proteinG.roundToInt().toString() else "",
                if (d.expenditureKcal > 0f && !d.isToday) d.expenditureKcal.roundToInt().toString() else "",
                if (d.workoutMinutes > 0) d.workoutMinutes.toString() else "",
                if (d.restingHr > 0) d.restingHr.toString() else "",
                d.weightKg?.let { fmt(it) } ?: "",
                d.mood?.toString() ?: "",
                d.dayScore?.toString() ?: "",
            ).joinToString(";"))
        }
        // Medias por día de la semana: ayudan con preguntas tipo "¿por qué duermo peor los domingos?"
        sb.appendLine("MEDIAS POR DÍA DE LA SEMANA (sueño h; pasos)")
        for (dow in DayOfWeek.values()) {
            val ds = list.filter { it.date.dayOfWeek == dow && !it.isToday }
            val s = ds.filter { it.sleepHours >= 2f }.map { it.sleepHours }
            val p = ds.filter { it.steps > 0 }.map { it.steps }
            sb.appendLine("${dow.getDisplayName(TextStyle.FULL, es)}: ${if (s.isEmpty()) "-" else fmt(s.average().toFloat())}; ${if (p.isEmpty()) "-" else p.average().roundToInt()}")
        }
        return sb.toString()
    }

    fun prompt(digest: String, question: String): String = """
        Eres el asistente de Halo, una app personal de salud. Responde en español, en 3 a 6 frases o una lista corta.
        Usa SOLO los datos de abajo. Si no bastan para responder, dilo y explica qué faltaría registrar.
        Cita cifras concretas (medias, días) y da una recomendación práctica. No hagas diagnósticos médicos.
        Sin introducciones ni saludos. Sin markdown con almohadillas; puedes usar guiones para listas.

        DATOS:
        $digest

        PREGUNTA: $question
    """.trimIndent()

    private fun fmt(f: Float) = String.format(Locale.US, "%.1f", f)
}
