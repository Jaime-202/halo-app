package com.lifedashboard.domain.score

import kotlin.math.abs
import kotlin.math.roundToInt

/** Una parte del Halo Score: cuánto cumple (0..1) y cuántos puntos daría completarla. */
data class ScorePart(val key: String, val label: String, val value: Float, val detail: String, val gainPoints: Int, val action: String?)

/** Recomendación del día: qué hacer y por qué. */
data class Advice(val kind: Kind, val title: String, val reason: String) {
    enum class Kind { DESCANSO, SUENO, MOVERSE, PROTEINA, COMIDA, BIEN }
}

/** Propuesta de cambiar un objetivo según lo que has cumplido. */
data class GoalSuggestion(val current: Int, val proposed: Int, val reason: String) {
    val isRaise: Boolean get() = proposed > current
}

/** Una línea del cierre del día. */
data class DayCheck(val label: String, val done: Boolean?, val detail: String)

private val es = java.util.Locale("es", "ES")
private fun n(v: Int) = "%,d".format(es, v)

object DayCoach {

    /** Desglose del Halo Score con lo que más lo subiría primero. Mismo cálculo que [HaloScores.dayScore]. */
    fun breakdown(d: DayInputs): List<ScorePart> {
        val raw = mutableListOf<Triple<String, String, Pair<Float, Pair<String, String?>>>>()
        if (d.steps != null && d.steps > 0 && d.stepsTarget > 0) {
            val v = (d.steps.toFloat() / d.stepsTarget).coerceAtMost(1f)
            val left = d.stepsTarget - d.steps
            raw += Triple("PASOS", "Pasos", v to ("${n(d.steps)} de ${n(d.stepsTarget)}" to (if (left > 0) "Camina ${n(left)} pasos más (unos ${(left / 100).coerceAtLeast(5)} min)" else null)))
        }
        if (d.sleepHours != null && d.sleepHours > 0f && d.sleepTarget > 0f) {
            val v = (d.sleepHours / d.sleepTarget).coerceAtMost(1f)
            raw += Triple("SUENO", "Sueño", v to ("${"%.1f".format(es, d.sleepHours)} de ${"%.0f".format(es, d.sleepTarget)} h" to (if (v < 1f) "Ya no se puede cambiar hoy: acuéstate antes esta noche" else null)))
        }
        if (d.intakeKcal != null && d.intakeKcal > 0f && d.intakeTargetKcal > 0f) {
            val dev = if (d.dayInProgress && d.intakeKcal <= d.intakeTargetKcal) 0f else abs(d.intakeKcal - d.intakeTargetKcal) / d.intakeTargetKcal
            val v = 1f - ((dev - 0.10f) / 0.40f).coerceIn(0f, 1f)
            val diff = (d.intakeTargetKcal - d.intakeKcal).roundToInt()
            raw += Triple("COMIDA", "Comida", v to ("${d.intakeKcal.roundToInt()} de ${d.intakeTargetKcal.roundToInt()} kcal" to when {
                v >= 1f -> null
                diff > 0 -> "Te quedan $diff kcal: completa las comidas del día"
                else -> "Te has pasado ${-diff} kcal: compénsalo mañana sin saltarte comidas"
            }))
        }
        if (d.remindersTotal > 0) {
            val v = d.remindersDone.toFloat() / d.remindersTotal
            val left = d.remindersTotal - d.remindersDone
            raw += Triple("RECORDATORIOS", "Recordatorios", v to ("${d.remindersDone} de ${d.remindersTotal}" to (if (left > 0) "Marca ${if (left == 1) "el recordatorio pendiente" else "los $left recordatorios pendientes"}" else null)))
        }
        val count = raw.size.coerceAtLeast(1)
        return raw.map { (k, label, p) ->
            val (v, t) = p
            ScorePart(k, label, v, t.first, ((1f - v) / count * 100f).roundToInt(), t.second)
        }.sortedByDescending { it.gainPoints }
    }

    /**
     * Recomendación del día, por prioridad: recuperación baja, poco sueño, proteína, pasos
     * por la tarde, pasarse de calorías. Si todo va bien, lo dice.
     */
    fun advice(
        hour: Int,
        recovery: Int?,
        sleepHours: Float, sleepTarget: Float,
        steps: Int, stepsTarget: Int,
        proteinG: Float, proteinTarget: Float,
        intake: Float, intakeTarget: Float,
    ): Advice {
        if (recovery != null && recovery < 50) return Advice(Advice.Kind.DESCANSO, "Hoy, un día suave",
            "Tu recuperación está en $recovery. Mejor caminar o entrenar ligero y dormir bien esta noche.")
        if (sleepHours in 0.5f..(sleepTarget - 1f)) return Advice(Advice.Kind.SUENO, "Acuéstate antes esta noche",
            "Anoche dormiste ${"%.1f".format(es, sleepHours)} h, ${"%.1f".format(es, sleepTarget - sleepHours)} menos de tu objetivo. Intenta estar en la cama 45 min antes de lo habitual.")
        val proteinLeft = (proteinTarget - proteinG).roundToInt()
        if (hour >= 13 && proteinTarget > 0f && proteinLeft > 30) return Advice(Advice.Kind.PROTEINA, "Prioriza la proteína",
            "Te faltan $proteinLeft g. Una ración de pollo, atún, huevos o un yogur griego en cada comida que te queda te acerca al objetivo.")
        val stepsLeft = stepsTarget - steps
        if (hour >= 16 && stepsLeft in 1..4000) return Advice(Advice.Kind.MOVERSE, "Un paseo y lo tienes",
            "Te faltan ${n(stepsLeft)} pasos: unos ${(stepsLeft / 100).coerceAtLeast(5)} minutos caminando a buen ritmo.")
        if (intakeTarget > 0f && intake > intakeTarget * 1.1f) return Advice(Advice.Kind.COMIDA, "Cena ligera",
            "Llevas ${(intake - intakeTarget).roundToInt()} kcal por encima del objetivo. Verdura y algo de proteína para cenar.")
        if (recovery != null && recovery >= 75) return Advice(Advice.Kind.BIEN, "Buen día para entrenar fuerte",
            "Tu recuperación está en $recovery: aprovecha para una sesión exigente.")
        return Advice(Advice.Kind.BIEN, "Vas bien", "Mantén el ritmo: come lo que tienes previsto y muévete un poco cada hora.")
    }

    /**
     * Objetivo de pasos que se ajusta solo. Sube si lo cumples casi siempre (10 de los
     * últimos 14 días y tu mediana está por encima); baja si casi nunca llegas (2 o menos).
     * Cambios de 500 en 500 y como mucho 1.500 de golpe.
     */
    fun stepsSuggestion(last14: List<Int>, target: Int): GoalSuggestion? {
        val days = last14.filter { it > 0 }
        if (days.size < 10 || target <= 0) return null
        val met = days.count { it >= target }
        val median = days.sorted()[days.size / 2]
        fun round500(v: Int) = ((v + 250) / 500) * 500
        return when {
            met >= 10 && median >= target * 1.05f -> {
                val p = round500(median).coerceIn(target + 500, target + 1500)
                GoalSuggestion(target, p, "Has llegado a tu objetivo $met de los últimos ${days.size} días.")
            }
            met <= 2 -> {
                val p = round500(median).coerceIn(maxOf(3000, target - 1500), target - 500)
                GoalSuggestion(target, p, "Solo has llegado $met de los últimos ${days.size} días. Un objetivo alcanzable motiva más.")
            }
            else -> null
        }
    }

    /** Cierre del día: qué objetivos se han cumplido (null = sin datos). */
    fun dayClose(
        steps: Int, stepsTarget: Int, sleepHours: Float, sleepTarget: Float,
        intake: Float, intakeTarget: Float, proteinG: Float, proteinTarget: Float,
        waterMl: Int, waterTarget: Int, remindersDone: Int, remindersTotal: Int, trained: Boolean,
    ): List<DayCheck> = listOf(
        DayCheck("Pasos", if (steps > 0) steps >= stepsTarget else null, "${n(steps)} / ${n(stepsTarget)}"),
        DayCheck("Sueño", if (sleepHours > 0f) sleepHours >= sleepTarget - 0.25f else null, "${"%.1f".format(es, sleepHours)} / ${"%.0f".format(es, sleepTarget)} h"),
        DayCheck("Calorías", if (intake > 0f) abs(intake - intakeTarget) <= intakeTarget * 0.1f else null, "${intake.roundToInt()} / ${intakeTarget.roundToInt()} kcal"),
        DayCheck("Proteína", if (intake > 0f && proteinTarget > 0f) proteinG >= proteinTarget * 0.9f else null, "${proteinG.roundToInt()} / ${proteinTarget.roundToInt()} g"),
        DayCheck("Agua", if (waterTarget > 0) waterMl >= waterTarget else null, "${"%.1f".format(es, waterMl / 1000f)} / ${"%.1f".format(es, waterTarget / 1000f)} L"),
        DayCheck("Recordatorios", if (remindersTotal > 0) remindersDone >= remindersTotal else null, "$remindersDone / $remindersTotal"),
        DayCheck("Entreno", if (trained) true else null, if (trained) "Hecho" else "Descanso"),
    )
}
