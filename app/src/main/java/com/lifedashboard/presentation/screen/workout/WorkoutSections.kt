package com.lifedashboard.presentation.screen.workout

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lifedashboard.domain.training.ActivityLoad
import com.lifedashboard.domain.training.ExerciseStats
import com.lifedashboard.domain.training.Muscle
import com.lifedashboard.domain.training.Muscles
import com.lifedashboard.presentation.theme.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val es = Locale("es", "ES")
private val mono11 = TextStyle(fontFamily = MonoFamily, fontSize = 11.sp, letterSpacing = 1.2.sp)
private fun kg(v: Float) = if (v % 1f == 0f) v.roundToInt().toString() else "%.1f".format(es, v)

internal enum class ActivityTab(val label: String) { SEMANA("Semana"), EJERCICIOS("Ejercicios"), RECUPERACION("Recuperación") }

@Composable
internal fun ActivityTabs(selected: ActivityTab, onSelect: (ActivityTab) -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(Modifier.fillMaxWidth().clip(shape).border(1.dp, LineStrong, shape).padding(3.dp)) {
        ActivityTab.entries.forEach { t ->
            val on = t == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(if (on) PanelHigh else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(t) }.padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) { Text(t.label, color = if (on) TextHigh else TextMute, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
        }
    }
}

@Composable
private fun Card(border: Color = Line, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Panel).border(1.dp, border, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content,
    )
}

// ─── Semana: minutos activos y músculos ─────────────────────────────────────

@Composable
internal fun ActiveMinutesCard(state: ActivityUiState) {
    val total = state.weekWorkoutMinutes + state.weekWalkingMinutes
    val goal = ActivityLoad.WHO_MINUTES
    Card {
        Text("MINUTOS ACTIVOS · ESTA SEMANA", color = TextMute, style = mono11)
        Row(verticalAlignment = Alignment.Bottom) {
            Text("$total", color = if (total >= goal) Ion else TextHigh, style = MaterialTheme.typography.headlineMedium)
            Text(" de $goal min", color = TextMute, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 5.dp))
        }
        Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(Line)) {
            val w1 = (state.weekWorkoutMinutes.toFloat() / goal).coerceIn(0f, 1f)
            val w2 = (state.weekWalkingMinutes.toFloat() / goal).coerceIn(0f, 1f - w1)
            if (w1 > 0f) Box(Modifier.weight(w1).fillMaxHeight().background(Ember))
            if (w2 > 0f) Box(Modifier.weight(w2).fillMaxHeight().background(Ion.copy(alpha = 0.7f)))
            val rest = 1f - w1 - w2
            if (rest > 0f) Spacer(Modifier.weight(rest))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Legend(Ember, "Entrenos ${state.weekWorkoutMinutes} min")
            Legend(Ion.copy(alpha = 0.7f), "Caminar ~${state.weekWalkingMinutes} min")
        }
        Text("La OMS recomienda al menos 150 min de actividad moderada a la semana. Caminar se estima con los pasos que pasan de 4.000 al día.",
            color = TextDim, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun Legend(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color)); Spacer(Modifier.width(5.dp))
        Text(text, color = TextMute, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
internal fun MusclesCard(state: ActivityUiState, onImport: () -> Unit) {
    Card {
        Text("MÚSCULOS · SERIES ESTA SEMANA", color = TextMute, style = mono11)
        if (state.exercises.isEmpty()) {
            Text("Importa el CSV de Symmetry para ver cuántas series haces por músculo y cuáles se quedan cortos.", color = TextMute, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onImport) { Text("Importar CSV", color = Ion) }
            return@Card
        }
        Muscle.entries.forEach { m ->
            val sets = state.weekMuscles[m] ?: 0f
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(m.label, color = if (sets > 0f) TextHigh else TextMute, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(104.dp), maxLines = 1)
                Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Line)) {
                    // Franja de referencia 10–20 series
                    Row(Modifier.fillMaxSize()) {
                        Spacer(Modifier.weight(Muscles.MIN_SETS / 25f))
                        Box(Modifier.weight((Muscles.MAX_SETS - Muscles.MIN_SETS) / 25f).fillMaxHeight().background(Ion.copy(alpha = 0.12f)))
                        Spacer(Modifier.weight(1f - Muscles.MAX_SETS / 25f))
                    }
                    Box(Modifier.fillMaxWidth((sets / 25f).coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(4.dp))
                        .background(when { sets >= Muscles.MIN_SETS -> Ion; sets > 0f -> Flux; else -> Color.Transparent }))
                }
                Text(kg(sets), color = TextMute, style = TextStyle(fontFamily = MonoFamily, fontSize = 12.sp), modifier = Modifier.width(36.dp).padding(start = 8.dp))
            }
        }
        Text("Franja clara: 10–20 series por músculo a la semana, lo habitual para ganar músculo. Los ejercicios secundarios cuentan media serie.",
            color = TextDim, style = MaterialTheme.typography.labelSmall)
    }
}

// ─── Ejercicios ─────────────────────────────────────────────────────────────

@Composable
internal fun ExercisesTab(state: ActivityUiState, onImport: () -> Unit) {
    var open by remember { mutableStateOf<ExerciseStats?>(null) }
    if (state.exercises.isEmpty()) {
        Card {
            Text("Sin ejercicios todavía", color = TextHigh, style = MaterialTheme.typography.titleMedium)
            Text("Health Connect solo trae la duración de cada sesión. Para ver el progreso de cada ejercicio (récords, 1RM estimado y volumen), exporta el historial de Symmetry en CSV e impórtalo.",
                color = TextMute, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onImport) { Text("Importar CSV", color = Ion) }
        }
        return
    }
    val records = state.exercises.filter { it.last.isRecord && !it.last.date.isBefore(LocalDate.now().minusDays(14)) }
    if (records.isNotEmpty()) Card(border = Ember.copy(alpha = 0.5f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.EmojiEvents, contentDescription = null, tint = Ember)
            Spacer(Modifier.width(8.dp))
            Text("${records.size} ${if (records.size == 1) "récord" else "récords"} en las últimas 2 semanas", color = TextHigh, style = MaterialTheme.typography.titleSmall)
        }
        Text(records.joinToString(" · ") { it.name }, color = TextMute, style = MaterialTheme.typography.bodySmall)
    }
    Text("${state.exercises.size} EJERCICIOS", color = TextMute, style = mono11)
    state.exercises.forEach { ex -> ExerciseRow(ex) { open = ex } }
    open?.let { ExerciseDetail(it) { open = null } }
}

@Composable
private fun ExerciseRow(ex: ExerciseStats, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val change = ex.change4w()
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Panel).border(1.dp, Line, shape).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ex.name, color = TextHigh, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (ex.last.isRecord) { Spacer(Modifier.width(6.dp)); Icon(Icons.Outlined.EmojiEvents, contentDescription = "Récord", tint = Ember, modifier = Modifier.size(16.dp)) }
            }
            Text(
                "${ex.last.date.format(DateTimeFormatter.ofPattern("d MMM", es))} · ${ex.last.sets.joinToString(" ") { "${kg(it.weightKg)}×${it.reps}" }}",
                color = TextMute, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${kg(ex.last.bestE1rm.roundToInt().toFloat())} kg", color = TextHigh, style = TextStyle(fontFamily = MonoFamily, fontSize = 13.sp))
            change?.let { Text("${if (it >= 0) "+" else "−"}${abs(it).roundToInt()} % 4 sem", color = if (it > 0.5f) Ion else if (it < -0.5f) Ember else TextMute, style = MaterialTheme.typography.labelSmall) }
                ?: Text("1RM est.", color = TextDim, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun ExerciseDetail(ex: ExerciseStats, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(Obsidian).systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose, modifier = Modifier.offset(x = (-12).dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = TextHigh) }
                Column(Modifier.weight(1f)) {
                    Text(ex.muscles.joinToString(" · ") { it.first.label }.ifBlank { "EJERCICIO" }.uppercase(), color = TextMute, style = mono11)
                    Text(ex.name, color = TextHigh, style = MaterialTheme.typography.headlineSmall)
                }
            }
            Card {
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Big("1RM estimado", "${ex.bestE1rm.roundToInt()}", "kg")
                    Big("Peso máximo", kg(ex.bestWeight), "kg")
                    Big("Sesiones", "${ex.sessions.size}", "")
                }
                if (ex.sessions.size >= 2) {
                    Text("1RM ESTIMADO POR SESIÓN", color = TextMute, style = mono11)
                    E1rmChart(ex)
                }
                Text("El 1RM estimado es el peso que podrías levantar una vez, calculado con tus series (fórmula de Epley). Sirve para comparar sesiones aunque cambies peso y repeticiones.",
                    color = TextDim, style = MaterialTheme.typography.labelSmall)
            }
            Text("HISTORIAL", color = TextMute, style = mono11)
            ex.sessions.asReversed().forEach { s ->
                val shape = RoundedCornerShape(16.dp)
                Column(Modifier.fillMaxWidth().clip(shape).background(Panel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.date.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", es)), color = TextHigh, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        if (s.isRecord) Text("Récord", color = Ember, style = MaterialTheme.typography.labelMedium)
                    }
                    Text(s.sets.joinToString("   ") { "${kg(it.weightKg)} kg × ${it.reps}" }, color = TextMute, style = TextStyle(fontFamily = MonoFamily, fontSize = 12.sp))
                    Text("1RM ${s.bestE1rm.roundToInt()} kg · volumen ${s.volumeKg.roundToInt()} kg", color = TextDim, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun Big(label: String, value: String, unit: String) {
    Column {
        Text(label.uppercase(), color = TextMute, style = mono11, maxLines = 1)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, color = TextHigh, style = MaterialTheme.typography.headlineSmall)
            if (unit.isNotEmpty()) Text(" $unit", color = TextMute, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(bottom = 4.dp))
        }
    }
}

@Composable
private fun E1rmChart(ex: ExerciseStats) {
    val pts = ex.sessions
    val lo = pts.minOf { it.bestE1rm } * 0.95f; val hi = pts.maxOf { it.bestE1rm } * 1.03f
    val start = pts.first().date.toEpochDay(); val span = (pts.last().date.toEpochDay() - start).coerceAtLeast(1)
    val ion = Ion; val ember = Ember; val grid = Line
    Canvas(Modifier.fillMaxWidth().height(140.dp)) {
        fun x(d: LocalDate) = (d.toEpochDay() - start).toFloat() / span * size.width
        fun y(v: Float) = size.height * (1f - (v - lo) / (hi - lo).coerceAtLeast(0.1f))
        for (i in 0..3) { val yy = size.height * i / 3f; drawLine(grid, Offset(0f, yy), Offset(size.width, yy), 1f) }
        val path = Path().apply { pts.forEachIndexed { i, s -> if (i == 0) moveTo(x(s.date), y(s.bestE1rm)) else lineTo(x(s.date), y(s.bestE1rm)) } }
        drawPath(path, ion, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
        pts.forEach { s -> drawCircle(if (s.isRecord) ember else ion, (if (s.isRecord) 5f else 3.5f).dp.toPx(), Offset(x(s.date), y(s.bestE1rm))) }
    }
    Row(Modifier.fillMaxWidth()) {
        Text(pts.first().date.format(DateTimeFormatter.ofPattern("d MMM", es)), color = TextDim, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
        Text("${lo.roundToInt()}–${hi.roundToInt()} kg", color = TextDim, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
        Text(pts.last().date.format(DateTimeFormatter.ofPattern("d MMM", es)), color = TextDim, style = MaterialTheme.typography.labelSmall)
    }
}

// ─── Recuperación ───────────────────────────────────────────────────────────

@Composable
internal fun RecoveryTab(state: ActivityUiState) {
    val r = state.recovery ?: return
    val color = when (r.status) {
        ActivityLoad.Status.CARGADO -> Ember; ActivityLoad.Status.FRESCO -> Ion; ActivityLoad.Status.BAJO -> Flux; else -> TextHigh
    }
    Card(border = color.copy(alpha = 0.5f)) {
        Text("CÓMO ESTÁS", color = TextMute, style = mono11)
        Text(r.status.label, color = color, style = MaterialTheme.typography.headlineMedium)
        Text(r.status.advice, color = TextHigh, style = MaterialTheme.typography.bodyMedium)
        r.reasons.forEach { Text("· $it", color = TextMute, style = MaterialTheme.typography.bodySmall) }
    }
    Card {
        Text("CARGA DE ENTRENO · 5 SEMANAS", color = TextMute, style = mono11)
        val max = (state.weeklyLoads.maxOfOrNull { it.second } ?: 0f).coerceAtLeast(1f)
        Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
            state.weeklyLoads.forEachIndexed { i, (start, load) ->
                val current = i == state.weeklyLoads.lastIndex
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${load.roundToInt()}", color = if (current) TextHigh else TextMute, style = TextStyle(fontFamily = MonoFamily, fontSize = 10.sp))
                    Spacer(Modifier.height(4.dp))
                    Box(Modifier.fillMaxWidth().height((80f * load / max).coerceAtLeast(3f).dp).clip(RoundedCornerShape(5.dp))
                        .background(if (current) (if (r.status == ActivityLoad.Status.NORMAL) Ion else color) else Flux.copy(alpha = 0.35f)))
                    Text(if (current) "Últimos 7 d" else start.format(DateTimeFormatter.ofPattern("d MMM", es)), color = TextDim, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
        r.ratio?.let { Text("Esta semana: ${(it * 100).roundToInt()} % de tu carga habitual (entre 80 % y 130 % es lo normal).", color = TextMute, style = MaterialTheme.typography.bodySmall) }
        Text("Carga = minutos × intensidad (según tu pulso durante la sesión; sin pulso, intensidad moderada).", color = TextDim, style = MaterialTheme.typography.labelSmall)
    }
    Card {
        Text("SEÑALES DEL CUERPO", color = TextMute, style = mono11)
        Signal("Pulso en reposo", r.rhrDelta?.let { "${if (it > 0) "+" else ""}${it.roundToInt()} lpm vs tu media" }, r.rhrDelta?.let { it < 3f })
        Signal("Variabilidad cardiaca", r.hrvDeltaPct?.let { "${if (it > 0) "+" else ""}${it.roundToInt()} % vs tu media" }, r.hrvDeltaPct?.let { it > -10f })
        Signal("Deuda de sueño (7 noches)", "${"%.1f".format(es, r.sleepDebt7)} h", r.sleepDebt7 < 5f)
        Text("Se comparan los últimos 3 días con tu media de 30. Pulso más alto o variabilidad más baja de lo normal suelen indicar cansancio o estrés.",
            color = TextDim, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun Signal(label: String, value: String?, good: Boolean?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(when (good) { true -> Ion; false -> Ember; null -> Line }))
        Spacer(Modifier.width(10.dp))
        Text(label, color = TextMute, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Text(value ?: "Sin datos", color = if (value == null) TextDim else TextHigh, style = TextStyle(fontFamily = MonoFamily, fontSize = 13.sp))
    }
}
