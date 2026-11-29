package com.lifedashboard.domain.progress

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// ─── Peso ────────────────────────────────────────────────────────────────────

/** Un punto de la tendencia: el peso del día (si te pesaste) y el valor suavizado. */
data class TrendPoint(val date: LocalDate, val raw: Float?, val trend: Float)

data class WeightOutlook(
    val trendKg: Float,
    /** kg por semana según la tendencia de las últimas 3 semanas (negativo = bajando). */
    val weeklyRateKg: Float?,
    /** Fecha estimada para el peso objetivo; null si no vas hacia él o no hay datos. */
    val etaDate: LocalDate?,
    val remainingKg: Float?,
)

object WeightTrend {
    /** Suavizado diario: cada día la tendencia se acerca un 10 % al peso real (como un promedio móvil de unas dos semanas). */
    private const val ALPHA = 0.1f

    /**
     * Tendencia día a día. Entre pesajes se mantiene el último valor, así un día de
     * retención de líquidos no mueve la línea más que un poco.
     */
    fun trend(entries: List<Pair<LocalDate, Float>>, until: LocalDate): List<TrendPoint> {
        if (entries.isEmpty()) return emptyList()
        // Si hay varios pesajes el mismo día, se usa la media
        val byDay = entries.groupBy { it.first }.mapValues { (_, l) -> l.map { it.second }.average().toFloat() }
        val start = byDay.keys.min()
        val out = mutableListOf<TrendPoint>()
        var t = byDay.getValue(start)
        var d = start
        var lastWeigh = start
        while (!d.isAfter(until)) {
            val raw = byDay[d]
            if (raw != null) {
                // Si pasaron varios días sin pesarte, el nuevo pesaje pesa como esos días juntos
                val gap = (d.toEpochDay() - lastWeigh.toEpochDay()).coerceIn(1, 14).toInt()
                val a = 1f - Math.pow((1f - ALPHA).toDouble(), gap.toDouble()).toFloat()
                t += a * (raw - t)
                lastWeigh = d
            }
            out += TrendPoint(d, raw, t)
            d = d.plusDays(1)
        }
        return out
    }

    /** Ritmo semanal (pendiente de la tendencia en los últimos 21 días) y fecha estimada al objetivo. */
    fun outlook(points: List<TrendPoint>, targetKg: Float?, today: LocalDate): WeightOutlook? {
        val last = points.lastOrNull() ?: return null
        val window = points.filter { !it.date.isBefore(today.minusDays(21)) }
        val weighIns = window.count { it.raw != null }
        val rate = if (window.size >= 10 && weighIns >= 3) slopePerDay(window) * 7f else null
        val remaining = targetKg?.takeIf { it > 0f }?.let { it - last.trend }
        val eta = if (remaining != null && rate != null && abs(remaining) > 0.2f && rate != 0f && remaining / rate > 0f) {
            val weeks = remaining / rate
            if (weeks <= 156f) today.plusDays((weeks * 7).roundToInt().toLong()) else null
        } else null
        return WeightOutlook(last.trend, rate, eta, remaining)
    }

    private fun slopePerDay(p: List<TrendPoint>): Float {
        val xs = p.indices.map { it.toDouble() }
        val ys = p.map { it.trend.toDouble() }
        val mx = xs.average(); val my = ys.average()
        val num = xs.indices.sumOf { (xs[it] - mx) * (ys[it] - my) }
        val den = xs.sumOf { (it - mx) * (it - mx) }
        return if (den == 0.0) 0f else (num / den).toFloat()
    }
}

// ─── Sueño ───────────────────────────────────────────────────────────────────

data class SleepRegularity(
    /** Minutos desde medianoche (pueden ser > 1440 para horas de madrugada, normalizados a 0..1439). */
    val avgBedMinutes: Int,
    val avgWakeMinutes: Int,
    /** Desviación típica (min) de la hora de acostarse y de levantarse. */
    val bedSpreadMin: Int,
    val wakeSpreadMin: Int,
    val nights: Int,
) {
    /** Regular: variaciones de menos de 30 min; irregular: más de una hora. */
    val label: String get() = when (maxOf(bedSpreadMin, wakeSpreadMin)) {
        in 0..30 -> "Muy regular"
        in 31..60 -> "Bastante regular"
        else -> "Irregular"
    }
}

object SleepStats {
    /** Horario medio y variabilidad. Usa media circular para que 23:30 y 00:30 den 00:00. */
    fun regularity(nights: List<Pair<Long, Long>>, zone: ZoneId = ZoneId.systemDefault()): SleepRegularity? {
        val valid = nights.filter { (s, e) -> s > 0 && e > s }
        if (valid.size < 3) return null
        fun minutes(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().let { it.hour * 60 + it.minute }
        val beds = valid.map { minutes(it.first) }
        val wakes = valid.map { minutes(it.second) }
        val (bedMean, bedSd) = circular(beds)
        val (wakeMean, wakeSd) = circular(wakes)
        return SleepRegularity(bedMean, wakeMean, bedSd, wakeSd, valid.size)
    }

    private fun circular(mins: List<Int>): Pair<Int, Int> {
        val angles = mins.map { it / 1440.0 * 2 * Math.PI }
        val s = angles.sumOf { sin(it) } / angles.size
        val c = angles.sumOf { cos(it) } / angles.size
        var mean = atan2(s, c)
        if (mean < 0) mean += 2 * Math.PI
        val meanMin = (mean / (2 * Math.PI) * 1440).roundToInt() % 1440
        val diffs = mins.map { m -> val d = abs(m - meanMin); minOf(d, 1440 - d).toDouble() }
        val sd = sqrt(diffs.sumOf { it * it } / diffs.size).roundToInt()
        return meanMin to sd
    }

    /** Deuda de sueño: horas que faltaron para el objetivo en las noches registradas (sin compensar excesos). */
    fun debtHours(hours: List<Float>, target: Float): Float = hours.filter { it > 0f }.sumOf { (target - it).coerceAtLeast(0f).toDouble() }.toFloat()

    fun clock(minutes: Int): String = "%02d:%02d".format((minutes / 60) % 24, minutes % 60)
}
