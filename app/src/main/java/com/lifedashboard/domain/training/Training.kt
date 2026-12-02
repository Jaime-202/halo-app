package com.lifedashboard.domain.training

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/** Una serie con su fecha (de los CSV importados de Symmetry u otra app). */
data class SetRecord(val date: LocalDate, val exercise: String, val setNumber: Int, val reps: Int, val weightKg: Float)

/** Resumen de un ejercicio en un día. */
data class ExerciseSession(
    val date: LocalDate,
    val sets: List<SetRecord>,
    val topWeightKg: Float,
    val bestE1rm: Float,
    val volumeKg: Float,
    val isRecord: Boolean,     // mejor 1RM estimado hasta esa fecha
)

data class ExerciseStats(
    val name: String,
    val sessions: List<ExerciseSession>,   // de la más antigua a la más reciente
) {
    val last: ExerciseSession get() = sessions.last()
    val bestE1rm: Float get() = sessions.maxOf { it.bestE1rm }
    val bestWeight: Float get() = sessions.maxOf { it.topWeightKg }
    val muscles: List<Pair<Muscle, Float>> get() = Muscles.of(name)
    /** Cambio del 1RM estimado de la última sesión frente a la de hace ~4 semanas. */
    fun change4w(): Float? {
        val ref = sessions.lastOrNull { !it.date.isAfter(last.date.minusDays(25)) } ?: return null
        return if (ref.bestE1rm > 0f) (last.bestE1rm - ref.bestE1rm) / ref.bestE1rm * 100f else null
    }
}

object Strength {
    /**
     * 1RM estimado (Epley): peso × (1 + reps / 30). Fiable hasta ~12 repeticiones;
     * más allá se limita a 12 para no inflarlo. Series sin peso cuentan 0.
     */
    fun e1rm(weightKg: Float, reps: Int): Float = when {
        weightKg <= 0f || reps <= 0 -> 0f
        reps == 1 -> weightKg
        else -> weightKg * (1f + reps.coerceAtMost(12) / 30f)
    }

    fun stats(sets: List<SetRecord>): List<ExerciseStats> =
        sets.groupBy { it.exercise }.map { (name, list) ->
            var best = 0f
            val sessions = list.groupBy { it.date }.toSortedMap().map { (date, s) ->
                val e = s.maxOf { e1rm(it.weightKg, it.reps) }
                val record = e > best && best > 0f
                if (e > best) best = e
                ExerciseSession(date, s.sortedBy { it.setNumber }, s.maxOf { it.weightKg }, e, s.sumOf { (it.weightKg * it.reps).toDouble() }.toFloat(), record)
            }
            ExerciseStats(name, sessions)
        }.sortedByDescending { it.last.date }
}

// ─── Músculos ───────────────────────────────────────────────────────────────

enum class Muscle(val label: String) {
    PECHO("Pecho"), ESPALDA("Espalda"), HOMBROS("Hombros"), BICEPS("Bíceps"), TRICEPS("Tríceps"),
    CUADRICEPS("Cuádriceps"), ISQUIOS("Isquiotibiales"), GLUTEOS("Glúteos"), GEMELOS("Gemelos"), ABDOMEN("Abdomen"),
}

/**
 * Qué músculos trabaja cada ejercicio, por palabras clave en español o inglés.
 * Principal = 1 serie; secundario = media serie (forma habitual de contar el volumen).
 */
object Muscles {
    private val rules: List<Pair<List<String>, List<Pair<Muscle, Float>>>> = listOf(
        listOf("peso muerto rumano", "romanian", "rdl", "stiff", "buenos días", "good morning") to listOf(Muscle.ISQUIOS to 1f, Muscle.GLUTEOS to 0.5f, Muscle.ESPALDA to 0.5f),
        listOf("peso muerto", "deadlift") to listOf(Muscle.ESPALDA to 1f, Muscle.GLUTEOS to 1f, Muscle.ISQUIOS to 0.5f),
        listOf("hip thrust", "puente de glúteo", "glute") to listOf(Muscle.GLUTEOS to 1f, Muscle.ISQUIOS to 0.5f),
        listOf("curl femoral", "leg curl", "femoral") to listOf(Muscle.ISQUIOS to 1f),
        listOf("extensión de cuádriceps", "extension de cuadriceps", "leg extension", "cuádriceps") to listOf(Muscle.CUADRICEPS to 1f),
        listOf("sentadilla", "squat", "prensa", "leg press", "zancada", "lunge", "hack", "búlgara", "bulgarian") to listOf(Muscle.CUADRICEPS to 1f, Muscle.GLUTEOS to 0.5f),
        listOf("gemelo", "calf", "pantorrilla") to listOf(Muscle.GEMELOS to 1f),
        listOf("press inclinado", "incline", "press de pecho", "chest press", "press banca", "bench", "aperturas", "fly", "pec deck", "fondos", "dip") to listOf(Muscle.PECHO to 1f, Muscle.TRICEPS to 0.5f, Muscle.HOMBROS to 0.5f),
        listOf("press de hombros", "shoulder press", "press militar", "overhead") to listOf(Muscle.HOMBROS to 1f, Muscle.TRICEPS to 0.5f),
        listOf("elevaciones laterales", "lateral raise", "pájaros", "rear delt", "face pull") to listOf(Muscle.HOMBROS to 1f),
        listOf("jalón", "lat pulldown", "dominada", "pull up", "pull-up", "chin") to listOf(Muscle.ESPALDA to 1f, Muscle.BICEPS to 0.5f),
        listOf("remo", "row") to listOf(Muscle.ESPALDA to 1f, Muscle.BICEPS to 0.5f),
        listOf("curl", "bíceps", "biceps") to listOf(Muscle.BICEPS to 1f),
        listOf("tríceps", "triceps", "extensión de tríceps", "pushdown", "press francés", "skull") to listOf(Muscle.TRICEPS to 1f),
        listOf("abdominal", "crunch", "plancha", "plank", "core", "rueda") to listOf(Muscle.ABDOMEN to 1f),
    )

    fun of(exercise: String): List<Pair<Muscle, Float>> {
        val n = exercise.lowercase()
        return rules.firstOrNull { (keys, _) -> keys.any { n.contains(it) } }?.second ?: emptyList()
    }

    /** Series efectivas por músculo en esas series (principal 1, secundario 0,5). */
    fun weeklySets(sets: List<SetRecord>): Map<Muscle, Float> {
        val out = mutableMapOf<Muscle, Float>()
        sets.forEach { s -> of(s.exercise).forEach { (m, w) -> out[m] = (out[m] ?: 0f) + w } }
        return out
    }

    /** Referencia habitual para ganar músculo: 10–20 series por músculo a la semana. */
    const val MIN_SETS = 10f
    const val MAX_SETS = 20f
}

// ─── Minutos activos y carga ────────────────────────────────────────────────

object ActivityLoad {
    /** Recomendación de la OMS para adultos: 150 min de actividad moderada a la semana. */
    const val WHO_MINUTES = 150

    /**
     * Minutos de caminar a buen paso estimados por los pasos: los que pasan de 4.000 al día
     * (la vida diaria) a unos 100 pasos por minuto. Es una estimación.
     */
    fun walkingMinutes(steps: Int): Int = ((steps - 4000).coerceAtLeast(0) / 100f).roundToInt()

    /**
     * Carga de una sesión: minutos × intensidad. Con pulso medio, la intensidad es el % de
     * tu pulso máximo (220 − edad) en una escala de 1 a 10; sin pulso se usa 6 (moderada).
     */
    fun sessionLoad(minutes: Int, avgHr: Int, age: Int): Float {
        val intensity = if (avgHr > 0) ((avgHr.toFloat() / (220 - age)) * 10f).coerceIn(3f, 10f) else 6f
        return minutes * intensity
    }

    enum class Status(val label: String, val advice: String) {
        FRESCO("Recuperado", "Buen momento para entrenar fuerte."),
        NORMAL("Normal", "Tu carga y tu recuperación están en equilibrio."),
        CARGADO("Acumulando cansancio", "Esta semana llevas más carga de la habitual y tu cuerpo lo nota. Prioriza dormir y valora una sesión suave."),
        BAJO("Poca carga", "Has entrenado menos que en las últimas semanas."),
    }

    data class Recovery(
        val acuteLoad: Float,        // últimos 7 días
        val chronicLoad: Float,      // media semanal de las 4 semanas anteriores
        val ratio: Float?,           // aguda / crónica
        val rhrDelta: Float?,        // pulso en reposo 3 días frente a 30 días (lpm)
        val hrvDeltaPct: Float?,     // variabilidad 3 días frente a 30 días (%)
        val sleepDebt7: Float,
        val status: Status,
        val reasons: List<String>,
    )

    /**
     * Estado de recuperación: relación entre la carga de la última semana y la habitual
     * (por encima de 1,3 suele indicar sobrecarga) más señales del cuerpo: pulso en reposo
     * más alto de lo normal, variabilidad más baja y deuda de sueño.
     */
    fun recovery(
        weeklyLoads: List<Float>,           // 5 semanas, la última es la actual (7 días)
        rhr: List<Int>, hrv: List<Float>,   // últimos 30 días, del más antiguo al más reciente
        sleepDebt7: Float,
    ): Recovery {
        val acute = weeklyLoads.lastOrNull() ?: 0f
        val chronic = weeklyLoads.dropLast(1).takeIf { it.isNotEmpty() }?.average()?.toFloat() ?: 0f
        val ratio = if (chronic > 0f) acute / chronic else null
        val r = rhr.filter { it > 0 }
        val rhrDelta = if (r.size >= 7) r.takeLast(3).average().toFloat() - r.average().toFloat() else null
        val h = hrv.filter { it > 0f }
        val hrvDelta = if (h.size >= 7) (h.takeLast(3).average().toFloat() - h.average().toFloat()) / h.average().toFloat() * 100f else null

        val reasons = mutableListOf<String>()
        var tired = 0
        if (ratio != null && ratio > 1.3f) { tired++; reasons += "Carga de la semana un ${((ratio - 1) * 100).roundToInt()} % por encima de tu media" }
        if (rhrDelta != null && rhrDelta >= 3f) { tired++; reasons += "Pulso en reposo ${rhrDelta.roundToInt()} lpm más alto de lo normal" }
        if (hrvDelta != null && hrvDelta <= -10f) { tired++; reasons += "Variabilidad cardiaca un ${abs(hrvDelta).roundToInt()} % más baja" }
        if (sleepDebt7 >= 5f) { tired++; reasons += "Deuda de sueño de ${"%.1f".format(java.util.Locale("es", "ES"), sleepDebt7)} h en 7 noches" }
        val fresh = (rhrDelta == null || rhrDelta <= 0f) && (hrvDelta == null || hrvDelta >= 0f) && sleepDebt7 < 3f

        val status = when {
            tired >= 2 || (ratio != null && ratio > 1.5f) -> Status.CARGADO
            ratio != null && ratio < 0.7f && acute < chronic -> Status.BAJO.also { reasons += "Carga un ${((1 - ratio) * 100).roundToInt()} % por debajo de tu media" }
            fresh && tired == 0 -> Status.FRESCO
            else -> Status.NORMAL
        }
        return Recovery(acute, chronic, ratio, rhrDelta, hrvDelta, sleepDebt7, status, reasons)
    }
}
