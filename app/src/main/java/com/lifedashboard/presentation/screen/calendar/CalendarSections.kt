package com.lifedashboard.presentation.screen.calendar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifedashboard.domain.history.CalendarMetric
import com.lifedashboard.domain.history.DaySummary
import com.lifedashboard.domain.history.HistoryMath
import com.lifedashboard.domain.progress.SleepStats
import com.lifedashboard.presentation.theme.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val es = Locale("es", "ES")
private val mono11 = TextStyle(fontFamily = MonoFamily, fontSize = 11.sp, letterSpacing = 1.2.sp)
private val zone = ZoneId.systemDefault()

private fun f1(v: Float) = "%.1f".format(es, v)
private fun n(v: Int) = "%,d".format(es, v)
private fun hm(h: Float) = "${h.toInt()} h ${"%02d".format(((h - h.toInt()) * 60).roundToInt().coerceAtMost(59))}"
private fun clock(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().let { "%02d:%02d".format(it.hour, it.minute) }

@Composable
private fun Card(border: Color = Line, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Panel).border(1.dp, border, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), content = content,
    )
}

@Composable
private fun Stat(label: String, value: String, color: Color = TextHigh, hint: String? = null) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = TextMute, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Text(value, color = color, style = TextStyle(fontFamily = MonoFamily, fontSize = 13.sp))
        }
        hint?.let { Text(it, color = TextDim, style = MaterialTheme.typography.labelSmall) }
        HorizontalDivider(color = Line, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun Big(label: String, value: String, unit: String, color: Color = TextHigh) {
    Column {
        Text(label.uppercase(), color = TextMute, style = mono11)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, color = color, style = MaterialTheme.typography.headlineMedium)
            if (unit.isNotEmpty()) Text(" $unit", color = TextMute, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 5.dp))
        }
    }
}

@Composable
private fun Legend(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color)); Spacer(Modifier.width(5.dp))
        Text(text, color = TextMute, style = MaterialTheme.typography.labelSmall)
    }
}

/** Una barra por día (o por semana si el periodo es largo), con segmentos apilados y línea de objetivo. */
@Composable
private fun Bars(
    range: List<LocalDate>,
    days: Map<LocalDate, DaySummary>,
    segments: (DaySummary) -> List<Pair<Float, Color>>,
    target: Float? = null,
    marker: ((DaySummary) -> Float?)? = null,
    markerColor: Color = TextHigh,
) {
    val past = range.filter { !it.isAfter(LocalDate.now()) }
    if (past.isEmpty()) return
    // Periodos largos: media por semana
    val groups: List<List<LocalDate>> = if (past.size > 45) past.chunked(7) else past.map { listOf(it) }
    fun avg(g: List<LocalDate>, sel: (DaySummary) -> List<Pair<Float, Color>>): List<Pair<Float, Color>> {
        val ds = g.mapNotNull { days[it] }.filter { s -> sel(s).sumOf { it.first.toDouble() } > 0 }
        if (ds.isEmpty()) return emptyList()
        val parts = ds.map(sel)
        return parts.first().indices.map { i -> parts.map { it.getOrNull(i)?.first ?: 0f }.average().toFloat() to parts.first()[i].second }
    }
    val bars = groups.map { g -> avg(g, segments) }
    val marks = groups.map { g -> marker?.let { m -> g.mapNotNull { days[it]?.let(m) }.filter { it > 0f }.takeIf { it.isNotEmpty() }?.average()?.toFloat() } }
    val max = (bars.maxOfOrNull { b -> b.sumOf { it.first.toDouble() }.toFloat() } ?: 0f)
        .coerceAtLeast(target ?: 0f).coerceAtLeast(marks.filterNotNull().maxOrNull() ?: 0f).coerceAtLeast(1f) * 1.1f
    val track = Line; val dash = TextDim
    Canvas(Modifier.fillMaxWidth().height(120.dp)) {
        val n = bars.size
        val gap = if (n > 20) 2.dp.toPx() else 4.dp.toPx()
        val w = (size.width - gap * (n - 1)) / n
        target?.let { t ->
            val y = size.height * (1f - t / max)
            drawLine(dash, Offset(0f, y), Offset(size.width, y), 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
        }
        bars.forEachIndexed { i, segs ->
            val x = i * (w + gap)
            if (segs.isEmpty()) {
                drawRoundRect(track, Offset(x, size.height - 3.dp.toPx()), Size(w, 3.dp.toPx()), CornerRadius(2f))
                return@forEachIndexed
            }
            var top = size.height
            segs.forEach { (v, c) ->
                val hgt = size.height * (v / max)
                drawRect(c, Offset(x, top - hgt), Size(w, hgt))
                top -= hgt
            }
            marks[i]?.let { m ->
                val y = size.height * (1f - m / max)
                drawLine(markerColor, Offset(x - 1f, y), Offset(x + w + 1f, y), 3.dp.toPx())
            }
        }
    }
    val fmt = DateTimeFormatter.ofPattern(if (groups.size > 45 || past.size > 45) "d MMM" else "d", es)
    Row(Modifier.fillMaxWidth()) {
        Text(past.first().format(fmt), color = TextDim, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
        Text(past.last().format(fmt), color = TextDim, style = MaterialTheme.typography.labelSmall)
    }
}

// ─── Resumen del periodo por apartado ────────────────────────────────────────

@Composable
internal fun MetricPeriodCard(metric: CalendarMetric, state: CalendarUiState, range: List<LocalDate>, periodLabel: String) {
    val ds = range.mapNotNull { state.days[it] }
    when (metric) {
        CalendarMetric.HALO -> GlobalPeriod(state, range, ds, periodLabel)
        CalendarMetric.KCAL -> KcalPeriod(state, range, ds, periodLabel)
        CalendarMetric.PASOS -> StepsPeriod(state, range, ds, periodLabel)
        CalendarMetric.SUENO -> SleepPeriod(state, range, ds, periodLabel)
        CalendarMetric.ACTIVIDAD -> ActivityPeriod(state, range, ds, periodLabel)
        CalendarMetric.RECORDATORIOS -> RemindersPeriod(range, ds, periodLabel)
        CalendarMetric.ANIMO -> MoodPeriod(state, range, ds, periodLabel)
    }
}

@Composable
private fun GlobalPeriod(state: CalendarUiState, range: List<LocalDate>, ds: List<DaySummary>, label: String) {
    Card {
        Text("TODO HALO · $label", color = TextMute, style = mono11)
        val scores = ds.mapNotNull { it.dayScore }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Big("Halo medio", scores.takeIf { it.isNotEmpty() }?.average()?.roundToInt()?.toString() ?: "—", "")
            Big("Días buenos", "${ds.count { HistoryMath.isGoodDay(it) }}", "de ${range.count { !it.isAfter(LocalDate.now()) }}", Ion)
        }
        Bars(range, state.days, { d -> listOf((d.dayScore ?: 0).toFloat() to Ion) }, target = 60f)
        val complete = ds.filter { it.intakeComplete }
        complete.mapNotNull { it.balanceKcal }.takeIf { it.isNotEmpty() }?.average()?.let { Stat("Balance medio", fmtBal(it.toFloat()), if (it < 0) Ion else TextHigh) }
        ds.map { it.steps }.filter { it > 0 }.takeIf { it.isNotEmpty() }?.average()?.let { Stat("Pasos medios", n(it.roundToInt())) }
        ds.map { it.sleepHours }.filter { it > 0f }.takeIf { it.isNotEmpty() }?.average()?.let { Stat("Sueño medio", hm(it.toFloat())) }
        Stat("Entrenos", "${ds.count { it.trained }} · ${ds.sumOf { it.workoutMinutes }} min")
        val rem = ds.sumOf { it.remindersTotal }
        if (rem > 0) Stat("Recordatorios cumplidos", "${ds.sumOf { it.remindersDone }} / $rem")
        ds.mapNotNull { it.mood }.takeIf { it.isNotEmpty() }?.average()?.let { Stat("Ánimo medio", "${f1(it.toFloat())} / 5") }
        val weights = ds.mapNotNull { d -> d.weightKg?.let { d.date to it } }
        if (weights.size >= 2) {
            Text("PESO", color = TextMute, style = mono11)
            com.lifedashboard.presentation.common.components.HaloWeightChart(
                entries = state.days.values.mapNotNull { d -> d.weightKg?.let { d.date to it } },
                targetKg = state.targetWeightKg.takeIf { it > 0f },
                height = 150.dp, showRangePicker = false,
                fixedFrom = range.first(), fixedTo = minOf(range.last(), LocalDate.now()),
            )
        } else weights.singleOrNull()?.let { Stat("Peso", "${f1(it.second)} kg") }
    }
}

private fun fmtBal(v: Float) = (if (v > 0) "+" else "") + v.roundToInt() + " kcal"

@Composable
private fun KcalPeriod(state: CalendarUiState, range: List<LocalDate>, ds: List<DaySummary>, label: String) {
    val complete = ds.filter { it.intakeComplete }
    Card {
        Text("CALORÍAS · $label", color = TextMute, style = mono11)
        if (complete.isEmpty()) {
            Text("No hay días con la comida registrada entera en este periodo. Cuenta un día cuando apuntas al menos la mitad de tu objetivo; hoy no cuenta hasta que acabe.", color = TextMute, style = MaterialTheme.typography.bodySmall)
        }
        val intake = complete.map { it.intakeKcal }.average().toFloat()
        val spent = complete.map { it.expenditureKcal }.average().toFloat()
        if (complete.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Big("Comido", "${intake.roundToInt()}", "kcal/día")
            Big("Gastado", "${spent.roundToInt()}", "kcal/día")
            Big("Balance", fmtBal(intake - spent).removeSuffix(" kcal"), "", if (intake - spent < 0) Ion else Ember)
        }
        Bars(range, state.days, { d -> if (d.intakeKcal > 0f) listOf(d.intakeKcal to (if (d.intakeComplete) Flux else Flux.copy(alpha = 0.35f))) else emptyList() },
            target = state.intakeTarget, marker = { it.expenditureKcal.takeIf { e -> e > 0f } }, markerColor = Ion)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Legend(Flux, "Comido"); Legend(Ion, "Gastado"); Legend(TextDim, "Objetivo") }
        if (complete.isNotEmpty()) {
            Stat("Días en objetivo (±10 %)", "${complete.count { kotlin.math.abs(it.intakeKcal - state.intakeTarget) <= state.intakeTarget * 0.1f }} / ${complete.size}")
            Stat("Proteína media", "${complete.map { it.proteinG }.average().roundToInt()} g", hint = "Objetivo ${state.proteinTarget.roundToInt()} g")
            Stat("Hidratos / grasa", "${complete.map { it.carbsG }.average().roundToInt()} g / ${complete.map { it.fatG }.average().roundToInt()} g")
            val withActive = complete.filter { it.activeKcal > 0f }
            if (withActive.isNotEmpty()) Stat("Gasto: basal + movimiento",
                "${withActive.map { it.basalKcal }.average().roundToInt()} + ${withActive.map { it.activeKcal }.average().roundToInt()}")
            val skipped = ds.count { !it.intakeComplete && it.intakeKcal > 0f && !it.isToday }
            if (skipped > 0) Text("$skipped ${if (skipped == 1) "día" else "días"} con poca comida apuntada no cuentan en las medias (barras claras).", color = TextDim, style = MaterialTheme.typography.labelSmall)
        }
        Text("El gasto es tu metabolismo basal (con tu peso de ese día) más las calorías en movimiento de Health Connect. Sin datos de movimiento se usa tu gasto estimado.", color = TextDim, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun StepsPeriod(state: CalendarUiState, range: List<LocalDate>, ds: List<DaySummary>, label: String) {
    val withSteps = ds.filter { it.steps > 0 }
    Card {
        Text("PASOS · $label", color = TextMute, style = mono11)
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Big("Media", withSteps.takeIf { it.isNotEmpty() }?.map { it.steps }?.average()?.roundToInt()?.let(::n) ?: "—", "al día")
            Big("En objetivo", "${withSteps.count { it.steps >= state.stepsTarget }}", "días", Ion)
        }
        Bars(range, state.days, { d -> if (d.steps > 0) listOf(d.steps.toFloat() to (if (d.steps >= state.stepsTarget) Ion else Ion.copy(alpha = 0.45f))) else emptyList() }, target = state.stepsTarget.toFloat())
        if (withSteps.isNotEmpty()) {
            Stat("Total", n(withSteps.sumOf { it.steps }))
            val best = withSteps.maxBy { it.steps }
            Stat("Mejor día", "${n(best.steps)} · ${best.date.format(DateTimeFormatter.ofPattern("EEE d MMM", es))}")
            val km = withSteps.sumOf { it.distanceMeters.toDouble() } / 1000.0
            if (km > 0) Stat("Distancia", "${f1(km.toFloat())} km · ${f1((km / withSteps.size).toFloat())} km/día")
            withSteps.map { it.activeKcal }.filter { it > 0f }.takeIf { it.isNotEmpty() }?.average()?.let { Stat("Calorías en movimiento", "${it.roundToInt()} kcal/día") }
        }
    }
}

@Composable
private fun SleepPeriod(state: CalendarUiState, range: List<LocalDate>, ds: List<DaySummary>, label: String) {
    val nights = ds.filter { it.sleepHours > 0f }
    Card {
        Text("SUEÑO · $label", color = TextMute, style = mono11)
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Big("Media", nights.takeIf { it.isNotEmpty() }?.map { it.sleepHours }?.average()?.toFloat()?.let(::hm) ?: "—", "")
            Big("En objetivo", "${nights.count { it.sleepHours >= state.sleepTarget - 0.25f }}", "noches", Ion)
        }
        Bars(range, state.days, { d ->
            when {
                d.sleepHours <= 0f -> emptyList()
                d.sleepDeepHours + d.sleepRemHours > 0f -> listOf(d.sleepDeepHours to Flux, d.sleepRemHours to Color(0xFFB4C6FF), d.sleepLightHours to Flux.copy(alpha = 0.35f))
                else -> listOf(d.sleepHours to Flux.copy(alpha = 0.6f))
            }
        }, target = state.sleepTarget)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Legend(Flux, "Profundo"); Legend(Color(0xFFB4C6FF), "REM"); Legend(Flux.copy(alpha = 0.35f), "Ligero") }
        val phased = nights.filter { it.sleepDeepHours + it.sleepRemHours > 0f }
        if (phased.isNotEmpty()) {
            val total = phased.map { it.sleepHours }.average().toFloat().coerceAtLeast(0.01f)
            val deep = phased.map { it.sleepDeepHours }.average().toFloat()
            val rem = phased.map { it.sleepRemHours }.average().toFloat()
            Stat("Profundo", "${hm(deep)} · ${(deep / total * 100).roundToInt()} %", hint = "Lo habitual en adultos: 13–23 %")
            Stat("REM", "${hm(rem)} · ${(rem / total * 100).roundToInt()} %", hint = "Lo habitual en adultos: 20–25 %")
            Stat("Ligero", "${hm((total - deep - rem).coerceAtLeast(0f))} · ${((total - deep - rem) / total * 100).roundToInt()} %")
        }
        SleepStats.regularity(nights.filter { it.sleepStartMillis > 0 && it.sleepEndMillis > it.sleepStartMillis }.map { it.sleepStartMillis to it.sleepEndMillis })?.let { r ->
            Stat("Te duermes / te despiertas", "${SleepStats.clock(r.avgBedMinutes)} / ${SleepStats.clock(r.avgWakeMinutes)}", hint = "${r.label}: varía ± ${maxOf(r.bedSpreadMin, r.wakeSpreadMin)} min")
        }
        if (nights.isNotEmpty()) Stat("Deuda en el periodo", "${f1(SleepStats.debtHours(nights.map { it.sleepHours }, state.sleepTarget))} h", hint = "Suma de lo que faltó cada noche para tu objetivo")
        nights.map { it.restingHr }.filter { it > 0 }.takeIf { it.isNotEmpty() }?.average()?.let { Stat("Pulso en reposo medio", "${it.roundToInt()} lpm") }
        nights.map { it.hrvMs }.filter { it > 0f }.takeIf { it.isNotEmpty() }?.average()?.let { Stat("Variabilidad cardiaca media", "${it.roundToInt()} ms") }
    }
}

@Composable
private fun ActivityPeriod(state: CalendarUiState, range: List<LocalDate>, ds: List<DaySummary>, label: String) {
    val sessions = ds.flatMap { it.workouts }
    Card {
        Text("ACTIVIDAD · $label", color = TextMute, style = mono11)
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Big("Entrenos", "${sessions.size}", "")
            Big("Tiempo", "${sessions.sumOf { it.minutes }}", "min")
            Big("Días activos", "${ds.count { it.trained }}", "", Ion)
        }
        Bars(range, state.days, { d -> if (d.workoutMinutes > 0) listOf(d.workoutMinutes.toFloat() to Ember) else emptyList() })
        if (sessions.isNotEmpty()) {
            val strength = sessions.filter { it.type == "STRENGTH" }; val cardio = sessions.filter { it.type == "CARDIO" }
            if (strength.isNotEmpty()) Stat("Fuerza", "${strength.size} · ${strength.sumOf { it.minutes }} min")
            if (cardio.isNotEmpty()) Stat("Cardio", "${cardio.size} · ${cardio.sumOf { it.minutes }} min")
            Stat("Duración media", "${sessions.map { it.minutes }.average().roundToInt()} min")
            sessions.map { it.kcal }.filter { it > 0f }.takeIf { it.isNotEmpty() }?.let { Stat("Calorías en sesiones", "${it.sum().roundToInt()} kcal") }
            sessions.map { it.avgHr }.filter { it > 0 }.takeIf { it.isNotEmpty() }?.average()?.let { Stat("Pulso medio entrenando", "${it.roundToInt()} lpm") }
        } else Text("Sin entrenos registrados en Health Connect en este periodo.", color = TextMute, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun RemindersPeriod(range: List<LocalDate>, ds: List<DaySummary>, label: String) {
    val total = ds.sumOf { it.remindersTotal }; val done = ds.sumOf { it.remindersDone }
    Card {
        Text("RECORDATORIOS · $label", color = TextMute, style = mono11)
        if (total == 0) { Text("No hay recordatorios en este periodo.", color = TextMute, style = MaterialTheme.typography.bodySmall); return@Card }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Big("Cumplidos", "$done", "de $total")
            Big("Constancia", "${(done * 100f / total).roundToInt()}", "%", Ion)
        }
        Stat("Días con todo hecho", "${ds.count { it.remindersTotal > 0 && it.remindersDone >= it.remindersTotal }} / ${ds.count { it.remindersTotal > 0 }}")
    }
}

@Composable
private fun MoodPeriod(state: CalendarUiState, range: List<LocalDate>, ds: List<DaySummary>, label: String) {
    val moods = ds.filter { it.mood != null }
    Card {
        Text("ÁNIMO · $label", color = TextMute, style = mono11)
        if (moods.isEmpty()) { Text("Aún no has apuntado cómo te sientes en este periodo (tarjeta \"¿Qué tal el día?\" de Hoy).", color = TextMute, style = MaterialTheme.typography.bodySmall); return@Card }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Big("Ánimo", f1(moods.mapNotNull { it.mood }.average().toFloat()), "/ 5")
            Big("Energía", moods.mapNotNull { it.energy }.takeIf { it.isNotEmpty() }?.average()?.toFloat()?.let(::f1) ?: "—", "/ 5")
        }
        Bars(range, state.days, { d -> d.mood?.let { listOf(it.toFloat() to Ion) } ?: emptyList() }, marker = { it.energy?.toFloat() }, markerColor = Ember)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Legend(Ion, "Ánimo"); Legend(Ember, "Energía") }
        val good = moods.filter { (it.mood ?: 0) >= 4 }; val bad = moods.filter { (it.mood ?: 5) <= 2 }
        if (good.isNotEmpty() && bad.isNotEmpty()) {
            val gs = good.map { it.sleepHours }.filter { it > 0f }; val bs = bad.map { it.sleepHours }.filter { it > 0f }
            if (gs.isNotEmpty() && bs.isNotEmpty()) Stat("Sueño en días buenos / malos", "${hm(gs.average().toFloat())} / ${hm(bs.average().toFloat())}")
        }
    }
}

// ─── Detalle del día por apartado ────────────────────────────────────────────

@Composable
internal fun MetricDayCard(metric: CalendarMetric, date: LocalDate, d: DaySummary?, state: CalendarUiState) {
    val title = date.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", es)).replaceFirstChar { it.uppercase() }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = TextHigh, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            d?.dayScore?.let {
                Box(Modifier.clip(CircleShape).background(PanelHigh).padding(horizontal = 10.dp, vertical = 4.dp)) {
                    Text("Halo $it", color = Ion, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        if (d == null) { Text("Sin datos este día.", color = TextMute, style = MaterialTheme.typography.bodySmall); return@Card }
        when (metric) {
            CalendarMetric.HALO -> GlobalDay(d)
            CalendarMetric.KCAL -> KcalDay(d, state)
            CalendarMetric.PASOS -> StepsDay(d, state)
            CalendarMetric.SUENO -> SleepDay(d, state)
            CalendarMetric.ACTIVIDAD -> ActivityDay(d)
            CalendarMetric.RECORDATORIOS -> if (d.remindersTotal > 0) Stat("Cumplidos", "${d.remindersDone} / ${d.remindersTotal}") else Text("Sin recordatorios este día.", color = TextMute, style = MaterialTheme.typography.bodySmall)
            CalendarMetric.ANIMO -> MoodDay(d)
        }
    }
}

@Composable
private fun GlobalDay(d: DaySummary) {
    if (!d.hasData && d.steps == 0 && d.sleepHours == 0f) { Text("Sin datos este día.", color = TextMute, style = MaterialTheme.typography.bodySmall); return }
    if (d.intakeKcal > 0f) Stat("Comido / gastado", "${d.intakeKcal.roundToInt()} / ${d.expenditureKcal.roundToInt()} kcal")
    if (d.intakeComplete) d.balanceKcal?.let { Stat("Balance", fmtBal(it), if (it < 0) Ion else TextHigh) }
    if (d.steps > 0) Stat("Pasos", n(d.steps))
    if (d.sleepHours > 0f) Stat("Sueño", hm(d.sleepHours))
    Stat("Entreno", if (d.trained) "${d.workoutMinutes} min" else "Descanso", if (d.trained) Ion else TextMute)
    if (d.remindersTotal > 0) Stat("Recordatorios", "${d.remindersDone} / ${d.remindersTotal}")
    d.weightKg?.let { Stat("Peso", "${f1(it)} kg") }
    if (d.mood != null) Stat("Ánimo y energía", "${d.mood} / 5 · ${d.energy ?: "—"} / 5")
}

@Composable
private fun KcalDay(d: DaySummary, state: CalendarUiState) {
    if (d.intakeKcal <= 0f) { Text("No hay comida apuntada este día.", color = TextMute, style = MaterialTheme.typography.bodySmall); return }
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Big("Comido", "${d.intakeKcal.roundToInt()}", "kcal")
        Big(if (d.isToday) "Gastado hasta ahora" else "Gastado", "${d.expenditureKcal.roundToInt()}", "kcal")
    }
    when {
        d.isToday -> Text("Hoy aún no ha terminado: el balance se calcula al acabar el día.", color = TextDim, style = MaterialTheme.typography.labelSmall)
        !d.intakeComplete -> Text("Poca comida apuntada (menos de la mitad de tu objetivo): el balance de este día no es fiable y no cuenta en las medias.", color = Ember, style = MaterialTheme.typography.labelSmall)
        else -> d.balanceKcal?.let { Stat("Balance", fmtBal(it), if (it < 0) Ion else Ember, hint = if (it < 0) "Déficit" else "Superávit") }
    }
    if (d.activeKcal > 0f) Stat("Gasto", "${d.basalKcal.roundToInt()} basal + ${d.activeKcal.roundToInt()} movimiento")
    else Stat("Gasto", "Estimado (sin datos de movimiento)")
    Stat("Objetivo de comida", "${state.intakeTarget.roundToInt()} kcal")
    Stat("Proteína", "${d.proteinG.roundToInt()} g", if (d.proteinG >= state.proteinTarget * 0.9f) Ion else TextHigh, hint = "Objetivo ${state.proteinTarget.roundToInt()} g")
    Stat("Hidratos / grasa", "${d.carbsG.roundToInt()} g / ${d.fatG.roundToInt()} g")
    Stat("Alimentos apuntados", "${d.mealsCount}")
}

@Composable
private fun StepsDay(d: DaySummary, state: CalendarUiState) {
    if (d.steps <= 0) { Text("Sin pasos este día.", color = TextMute, style = MaterialTheme.typography.bodySmall); return }
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Big("Pasos", n(d.steps), "")
        Big("Objetivo", "${(d.steps * 100f / state.stepsTarget).roundToInt()}", "%", if (d.steps >= state.stepsTarget) Ion else TextHigh)
    }
    if (d.distanceMeters > 0f) Stat("Distancia", "${f1(d.distanceMeters / 1000f)} km")
    if (d.activeKcal > 0f) Stat("Calorías en movimiento", "${d.activeKcal.roundToInt()} kcal")
    if (d.steps < state.stepsTarget) Stat("Faltaron", n(state.stepsTarget - d.steps), TextMute)
}

@Composable
private fun SleepDay(d: DaySummary, state: CalendarUiState) {
    if (d.sleepHours <= 0f) { Text("Sin datos de sueño esta noche.", color = TextMute, style = MaterialTheme.typography.bodySmall); return }
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Big("Dormido", hm(d.sleepHours), "", if (d.sleepHours >= state.sleepTarget - 0.25f) Ion else TextHigh)
        if (d.sleepStartMillis > 0 && d.sleepEndMillis > d.sleepStartMillis) Big("Horario", "${clock(d.sleepStartMillis)}–${clock(d.sleepEndMillis)}", "")
    }
    if (d.sleepDeepHours + d.sleepRemHours > 0f) {
        // Barra de fases proporcional
        val total = d.sleepHours.coerceAtLeast(0.01f)
        Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))) {
            listOf(d.sleepDeepHours to Flux, d.sleepRemHours to Color(0xFFB4C6FF), d.sleepLightHours to Flux.copy(alpha = 0.35f))
                .filter { it.first > 0f }.forEach { (h, c) -> Box(Modifier.weight(h / total).fillMaxHeight().background(c)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Legend(Flux, "Profundo"); Legend(Color(0xFFB4C6FF), "REM"); Legend(Flux.copy(alpha = 0.35f), "Ligero") }
        Stat("Profundo", "${hm(d.sleepDeepHours)} · ${(d.sleepDeepHours / total * 100).roundToInt()} %")
        Stat("REM", "${hm(d.sleepRemHours)} · ${(d.sleepRemHours / total * 100).roundToInt()} %")
        Stat("Ligero", "${hm(d.sleepLightHours)} · ${(d.sleepLightHours / total * 100).roundToInt()} %")
    } else Text("Sin fases: la app que registra tu sueño no las envía a Health Connect.", color = TextDim, style = MaterialTheme.typography.labelSmall)
    if (d.restingHr > 0) Stat("Pulso en reposo", "${d.restingHr} lpm")
    if (d.hrvMs > 0f) Stat("Variabilidad cardiaca", "${d.hrvMs.roundToInt()} ms")
    if (d.sleepHours < state.sleepTarget) Stat("Faltó para el objetivo", hm(state.sleepTarget - d.sleepHours), TextMute)
}

@Composable
private fun ActivityDay(d: DaySummary) {
    if (d.workouts.isEmpty()) { Text("Descanso: sin entrenos este día.", color = TextMute, style = MaterialTheme.typography.bodySmall); return }
    d.workouts.forEach { w ->
        val kind = when (w.type) { "STRENGTH" -> "Fuerza"; "CARDIO" -> "Cardio"; else -> "Entreno" }
        Stat(
            listOfNotNull(kind, w.title?.takeIf { it.isNotBlank() }).joinToString(" · "),
            "${w.minutes} min" + (if (w.kcal > 0f) " · ${w.kcal.roundToInt()} kcal" else ""),
            hint = if (w.avgHr > 0) "Pulso medio ${w.avgHr} · máximo ${w.maxHr} lpm" else null,
        )
    }
    if (d.steps > 0) Stat("Pasos del día", n(d.steps))
}

@Composable
private fun MoodDay(d: DaySummary) {
    if (d.mood == null) { Text("No apuntaste cómo te sentías este día.", color = TextMute, style = MaterialTheme.typography.bodySmall); return }
    Stat("Ánimo", com.lifedashboard.presentation.common.components.moodLabel(d.mood) + " · ${d.mood} / 5")
    d.energy?.let { Stat("Energía", com.lifedashboard.presentation.common.components.energyLabel(it) + " · $it / 5") }
    if (d.moodNote.isNotBlank()) Text("\"${d.moodNote}\"", color = TextHigh, style = MaterialTheme.typography.bodyMedium)
    if (d.sleepHours > 0f) Stat("Sueño la noche anterior", hm(d.sleepHours))
    if (d.steps > 0) Stat("Pasos", n(d.steps))
}
