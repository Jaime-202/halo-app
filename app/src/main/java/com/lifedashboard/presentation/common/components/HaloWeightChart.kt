package com.lifedashboard.presentation.common.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifedashboard.core.util.Today
import com.lifedashboard.domain.progress.WeightTrend
import com.lifedashboard.presentation.theme.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

private val es = Locale("es", "ES")

/** Periodos de la gráfica. */
enum class WeightRange(val label: String, val days: Long?) { M1("1M", 30), M3("3M", 90), M6("6M", 180), Y1("1A", 365), ALL("Todo", null) }

/**
 * Gráfica de peso de Halo: pesajes como puntos, tendencia como línea continua (sin
 * escalones), objetivo discontinuo, ejes con kilos y fechas, y al tocar o arrastrar se ve
 * el valor de cada pesaje. Se usa en Progreso, Hoy, Ajustes y Calendario.
 */
@Composable
fun HaloWeightChart(
    entries: List<Pair<LocalDate, Float>>,
    modifier: Modifier = Modifier,
    targetKg: Float? = null,
    height: androidx.compose.ui.unit.Dp = 200.dp,
    initialRange: WeightRange = WeightRange.M3,
    showRangePicker: Boolean = true,
    /** Si se indica, la gráfica muestra solo ese periodo (y no hay selector). */
    fixedFrom: LocalDate? = null,
    fixedTo: LocalDate? = null,
) {
    var range by remember { mutableStateOf(initialRange) }
    val today = Today.date.value
    val end = fixedTo ?: today
    val all = remember(entries) { entries.sortedBy { it.first } }
    if (all.isEmpty()) {
        Text("Pésate un par de veces y aquí verás tu evolución.", color = TextMute, style = MaterialTheme.typography.bodySmall, modifier = modifier)
        return
    }
    val start = fixedFrom ?: range.days?.let { end.minusDays(it) } ?: all.first().first
    // Tendencia calculada con todo el historial (así no arranca de cero en cada periodo)
    val trendAll = remember(all, end) { WeightTrend.trend(all, end) }
    val visibleRaw = all.filter { !it.first.isBefore(start) && !it.first.isAfter(end) }
    // Tendencia solo en los días con pesaje (más el último día): línea suave, sin escalones
    val trendPts = trendAll.filter { !it.date.isBefore(start) && (it.raw != null || it.date == end) }.map { it.date to it.trend }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (showRangePicker && fixedFrom == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WeightRange.entries.forEach { r ->
                    val on = r == range
                    val s = RoundedCornerShape(50)
                    Box(
                        Modifier.clip(s).background(if (on) PanelHigh else Color.Transparent).border(1.dp, if (on) Ion else LineStrong, s)
                            .clickable { range = r }.padding(horizontal = 12.dp, vertical = 5.dp)
                    ) { Text(r.label, color = if (on) Ion else TextMute, style = MaterialTheme.typography.labelMedium) }
                }
            }
        }
        if (visibleRaw.isEmpty()) {
            Text("No hay pesajes en este periodo.", color = TextMute, style = MaterialTheme.typography.bodySmall)
            return@Column
        }
        Chart(visibleRaw, trendPts, targetKg, start, end, height)
    }
}

@Composable
private fun Chart(
    raw: List<Pair<LocalDate, Float>>,
    trend: List<Pair<LocalDate, Float>>,
    targetKg: Float?,
    start: LocalDate,
    end: LocalDate,
    height: androidx.compose.ui.unit.Dp,
) {
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = TextDim, fontSize = 10.sp, fontFamily = MonoFamily)
    val ion = Ion; val dim = TextMute; val flux = Flux; val grid = Line; val panel = PanelHigh; val high = TextHigh

    // Rango vertical: datos visibles; el objetivo solo si está cerca (si no, se indica con una flecha)
    val values = raw.map { it.second } + trend.map { it.second }
    var lo = values.min(); var hi = values.max()
    val targetNear = targetKg != null && targetKg > 0f && targetKg >= lo - 3f && targetKg <= hi + 3f
    if (targetNear) { lo = minOf(lo, targetKg!!); hi = maxOf(hi, targetKg) }
    val pad = ((hi - lo) * 0.12f).coerceAtLeast(0.4f)
    lo -= pad; hi += pad
    val step = niceStep((hi - lo) / 4f)
    val ticks = generateSequence(ceil(lo / step) * step) { it + step }.takeWhile { it <= hi }.toList()

    val days = (end.toEpochDay() - start.toEpochDay()).coerceAtLeast(1)
    var selected by remember(raw) { mutableStateOf<Int?>(null) }
    val leftPad = 40.dp

    Box(Modifier.fillMaxWidth().height(height).semantics {
        contentDescription = "Gráfica de peso: de ${"%.1f".format(es, raw.first().second)} a ${"%.1f".format(es, raw.last().second)} kg"
    }) {
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(raw) {
                    fun pick(x: Float) {
                        val l = leftPad.toPx(); val w = size.width - l
                        selected = raw.indices.minByOrNull { i -> abs(l + (raw[i].first.toEpochDay() - start.toEpochDay()).toFloat() / days * w - x) }
                    }
                    detectTapGestures { pick(it.x) }
                }
                .pointerInput(raw) {
                    fun pick(x: Float) {
                        val l = leftPad.toPx(); val w = size.width - l
                        selected = raw.indices.minByOrNull { i -> abs(l + (raw[i].first.toEpochDay() - start.toEpochDay()).toFloat() / days * w - x) }
                    }
                    detectDragGestures(onDragEnd = { }, onDrag = { change, _ -> pick(change.position.x) })
                }
        ) {
            val l = leftPad.toPx()
            val bottomPad = 18.dp.toPx()
            val w = size.width - l
            val h = size.height - bottomPad
            fun x(d: LocalDate) = l + (d.toEpochDay() - start.toEpochDay()).toFloat() / days * w
            fun y(v: Float) = h * (1f - (v - lo) / (hi - lo))

            // Rejilla y kilos
            ticks.forEach { t ->
                val yy = y(t)
                drawLine(grid, Offset(l, yy), Offset(size.width, yy), 1f)
                val txt = if (step < 1f) "%.1f".format(es, t) else "${t.roundToInt()}"
                val m = measurer.measure(txt, labelStyle)
                drawText(m, topLeft = Offset(l - m.size.width - 6.dp.toPx(), yy - m.size.height / 2f))
            }
            // Fechas: inicio, mitad y fin
            listOf(start, start.plusDays(days / 2), end).forEachIndexed { i, d ->
                val m = measurer.measure(d.format(DateTimeFormatter.ofPattern(if (days > 400) "MMM yy" else "d MMM", es)), labelStyle)
                val xx = when (i) { 0 -> l; 2 -> size.width - m.size.width; else -> x(d) - m.size.width / 2f }
                drawText(m, topLeft = Offset(xx, h + 4.dp.toPx()))
            }
            // Objetivo
            if (targetNear) {
                val ty = y(targetKg!!)
                drawLine(flux, Offset(l, ty), Offset(size.width, ty), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)))
                val m = measurer.measure("Objetivo ${"%.1f".format(es, targetKg)}", labelStyle.copy(color = flux))
                drawText(m, topLeft = Offset(size.width - m.size.width, ty - m.size.height - 2.dp.toPx()))
            } else if (targetKg != null && targetKg > 0f) {
                val up = targetKg > hi
                val m = measurer.measure("Objetivo ${"%.1f".format(es, targetKg)} ${if (up) "↑" else "↓"}", labelStyle.copy(color = flux))
                drawText(m, topLeft = Offset(size.width - m.size.width, if (up) 0f else h - m.size.height))
            }
            // Área y línea de tendencia
            if (trend.size >= 2) {
                val line = Path().apply { trend.forEachIndexed { i, (d, v) -> if (i == 0) moveTo(x(d), y(v)) else lineTo(x(d), y(v)) } }
                val area = Path().apply { addPath(line); lineTo(x(trend.last().first), h); lineTo(x(trend.first().first), h); close() }
                drawPath(area, Brush.verticalGradient(listOf(ion.copy(alpha = 0.22f), ion.copy(alpha = 0f)), startY = 0f, endY = h))
                drawPath(line, ion, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            // Pesajes
            raw.forEach { (d, v) -> drawCircle(dim, 3.dp.toPx(), Offset(x(d), y(v))) }
            trend.lastOrNull()?.let { (d, v) -> drawCircle(ion, 5.dp.toPx(), Offset(x(d), y(v))) }
            // Selección
            selected?.let { i ->
                val (d, v) = raw[i]
                val xx = x(d)
                drawLine(high.copy(alpha = 0.4f), Offset(xx, 0f), Offset(xx, h), 1.5f)
                drawCircle(high, 5.dp.toPx(), Offset(xx, y(v)))
                val t = trend.lastOrNull { !it.first.isAfter(d) }?.second
                val label = "${d.format(DateTimeFormatter.ofPattern("d MMM", es))} · ${"%.1f".format(es, v)} kg" + (t?.let { " · tendencia ${"%.1f".format(es, it)}" } ?: "")
                val m = measurer.measure(label, TextStyle(color = high, fontSize = 11.sp))
                val bx = (xx - m.size.width / 2f).coerceIn(l, size.width - m.size.width - 12.dp.toPx())
                drawRoundRect(panel, Offset(bx - 6.dp.toPx(), 0f), androidx.compose.ui.geometry.Size(m.size.width + 12.dp.toPx(), m.size.height + 8.dp.toPx()),
                    androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()))
                drawText(m, topLeft = Offset(bx, 4.dp.toPx()))
            }
        }
    }
}

/** Paso "bonito" para la rejilla: 0,1 · 0,2 · 0,5 · 1 · 2 · 5 · 10 kg. */
private fun niceStep(raw: Float): Float {
    val options = listOf(0.1f, 0.2f, 0.5f, 1f, 2f, 5f, 10f, 20f)
    return options.firstOrNull { it >= raw } ?: 20f
}
