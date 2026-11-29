package com.lifedashboard.presentation.screen.progress

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.lifedashboard.core.util.Today
import com.lifedashboard.data.local.entity.BodyMeasurementEntity
import com.lifedashboard.data.local.entity.ProgressPhotoEntity
import com.lifedashboard.domain.progress.SleepStats
import com.lifedashboard.presentation.theme.*
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val es = Locale("es", "ES")
private val mono11 = TextStyle(fontFamily = MonoFamily, fontSize = 11.sp, letterSpacing = 1.2.sp)
private val zone = ZoneId.systemDefault()
private fun Long.toDate(): LocalDate = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()
private fun kg(v: Float) = "%.1f".format(es, v)

/** Progreso: peso con tendencia, cuerpo (medidas y fotos), sueño y revisión de la semana. */
@Composable
fun ProgressScreen(initialTab: String = "PESO", onBack: () -> Unit = {}, viewModel: ProgressViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by remember(initialTab) { mutableStateOf(ProgressTab.entries.firstOrNull { it.name == initialTab } ?: ProgressTab.PESO) }
    LazyColumn(
        Modifier.fillMaxSize().background(Obsidian),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 44.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.offset(x = (-12).dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = TextHigh)
                }
                Column {
                    Text("TU EVOLUCIÓN", color = TextMute, style = mono11)
                    Text("Progreso", color = TextHigh, style = MaterialTheme.typography.headlineMedium)
                }
            }
        }
        item { Tabs(tab) { tab = it } }
        when (tab) {
            ProgressTab.PESO -> weightTab(state, viewModel)
            ProgressTab.CUERPO -> bodyTab(state, viewModel)
            ProgressTab.SUENO -> sleepTab(state)
            ProgressTab.SEMANA -> weekTab(state, viewModel)
        }
    }
}

@Composable
private fun Tabs(selected: ProgressTab, onSelect: (ProgressTab) -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(Modifier.fillMaxWidth().clip(shape).border(1.dp, LineStrong, shape).padding(3.dp)) {
        ProgressTab.entries.forEach { t ->
            val on = t == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(if (on) PanelHigh else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(t) }.padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) { Text(t.label, color = if (on) TextHigh else TextMute, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

@Composable
private fun Card(modifier: Modifier = Modifier, border: Color = Line, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).background(Panel).border(1.dp, border, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), content = content,
    )
}

// ─── Peso ────────────────────────────────────────────────────────────────────

private fun LazyListScope.weightTab(s: ProgressUiState, vm: ProgressViewModel) {
    item {
        var weigh by remember { mutableStateOf(false) }
        var target by remember { mutableStateOf(false) }
        Card {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text("TENDENCIA", color = TextMute, style = mono11)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(s.outlook?.let { kg(it.trendKg) } ?: "—", color = TextHigh, style = MaterialTheme.typography.displaySmall)
                        Text(" kg", color = TextMute, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp))
                    }
                    val rate = s.outlook?.weeklyRateKg
                    Text(
                        when {
                            rate == null -> "Pésate unas cuantas veces para ver tu ritmo"
                            abs(rate) < 0.05f -> "Estable"
                            else -> "${if (rate > 0) "+" else "−"}${kg(abs(rate))} kg por semana"
                        },
                        color = if (rate != null && abs(rate) >= 0.05f) Ion else TextMute, style = MaterialTheme.typography.labelLarge,
                    )
                }
                Button(onClick = { weigh = true }, colors = ButtonDefaults.buttonColors(containerColor = Ion, contentColor = OnAccent), shape = RoundedCornerShape(14.dp)) {
                    Text("Pesarme")
                }
            }
            HorizontalDivider(color = Line)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { target = true }.padding(vertical = 4.dp)) {
                Icon(Icons.Outlined.Flag, contentDescription = null, tint = Flux, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    if (s.targetWeightKg <= 0f) {
                        Text("Poner peso objetivo", color = TextHigh, style = MaterialTheme.typography.bodyMedium)
                        Text("Halo calcula cuándo llegarías con tu ritmo actual", color = TextMute, style = MaterialTheme.typography.labelSmall)
                    } else {
                        Text("Objetivo ${kg(s.targetWeightKg)} kg" + (s.outlook?.remainingKg?.let { " · te quedan ${kg(abs(it))} kg" } ?: ""), color = TextHigh, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            s.outlook?.etaDate?.let { "Al ritmo actual, hacia el ${it.format(DateTimeFormatter.ofPattern("d 'de' MMMM", es))}" }
                                ?: if ((s.outlook?.remainingKg?.let { abs(it) } ?: 1f) <= 0.2f) "Estás en tu objetivo" else "Sin fecha: el ritmo actual no va hacia el objetivo",
                            color = TextMute, style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
                Icon(Icons.Outlined.Edit, contentDescription = "Cambiar objetivo", tint = TextMute, modifier = Modifier.size(18.dp))
            }
        }
        if (weigh) com.lifedashboard.presentation.quicklog.QuickWeightDialog(
            initialKg = s.weights.firstOrNull()?.weightKg ?: s.profileWeightKg,
            onSave = { vm.logWeight(it); weigh = false }, onDismiss = { weigh = false },
        )
        if (target) NumberDialog("Peso objetivo", "kg", s.targetWeightKg.takeIf { it > 0f } ?: s.profileWeightKg,
            onSave = { vm.setTargetWeight(it); target = false }, onClear = { vm.setTargetWeight(0f); target = false }, onDismiss = { target = false })
    }
    item {
        Card {
            Text("ÚLTIMOS 90 DÍAS", color = TextMute, style = mono11)
            WeightChart(s)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Legend(Ion, "Tendencia"); Legend(TextDim, "Pesajes"); if (s.targetWeightKg > 0f) Legend(Flux, "Objetivo")
            }
            Text("La tendencia suaviza los cambios del día a día (agua, sal, digestión) para que veas hacia dónde vas.", color = TextMute, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (s.weights.isNotEmpty()) {
        item { Text("PESAJES", color = TextMute, style = mono11) }
        items(s.weights.take(12), key = { "w_${it.id}" }) { w ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Panel).padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(w.dateMillis.toDate().format(DateTimeFormatter.ofPattern("EEE d MMM", es)), color = TextMute, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text("${kg(w.weightKg)} kg", color = TextHigh, style = TextStyle(fontFamily = MonoFamily, fontSize = 14.sp))
                IconButton(onClick = { vm.deleteWeight(w) }) { Icon(Icons.Outlined.Close, contentDescription = "Borrar pesaje", tint = TextMute, modifier = Modifier.size(16.dp)) }
            }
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

@Composable
private fun WeightChart(s: ProgressUiState) {
    val today = Today.date.value
    val pts = s.trend.filter { !it.date.isBefore(today.minusDays(90)) }
    if (pts.size < 2) {
        Text("Cuando tengas al menos dos pesajes verás aquí la gráfica.", color = TextMute, style = MaterialTheme.typography.bodySmall)
        return
    }
    val values = pts.flatMap { listOfNotNull(it.raw, it.trend) } + listOfNotNull(s.targetWeightKg.takeIf { it > 0f })
    val lo = values.min() - 0.5f; val hi = values.max() + 0.5f
    val start = pts.first().date
    val days = (pts.last().date.toEpochDay() - start.toEpochDay()).coerceAtLeast(1)
    val ion = Ion; val dim = TextDim; val flux = Flux; val line = Line
    Box {
        Canvas(Modifier.fillMaxWidth().height(170.dp)) {
            fun x(d: LocalDate) = (d.toEpochDay() - start.toEpochDay()).toFloat() / days * size.width
            fun y(v: Float) = size.height * (1f - (v - lo) / (hi - lo))
            for (i in 0..3) { val yy = size.height * i / 3f; drawLine(line, Offset(0f, yy), Offset(size.width, yy), 1f) }
            if (s.targetWeightKg > 0f) drawLine(flux, Offset(0f, y(s.targetWeightKg)), Offset(size.width, y(s.targetWeightKg)), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
            pts.forEach { p -> p.raw?.let { drawCircle(dim, 3.5.dp.toPx(), Offset(x(p.date), y(it))) } }
            val path = Path().apply { pts.forEachIndexed { i, p -> if (i == 0) moveTo(x(p.date), y(p.trend)) else lineTo(x(p.date), y(p.trend)) } }
            drawPath(path, ion, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            drawCircle(ion, 5.dp.toPx(), Offset(x(pts.last().date), y(pts.last().trend)))
        }
        Text("${kg(hi)}", color = TextDim, style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.TopEnd))
        Text("${kg(lo)}", color = TextDim, style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.BottomEnd))
    }
}

@Composable
private fun NumberDialog(title: String, unit: String, initial: Float, onSave: (Float) -> Unit, onClear: (() -> Unit)?, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(kg(initial)) }
    val v = text.replace(',', '.').toFloatOrNull()
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Panel,
        title = { Text(title, color = TextHigh) },
        text = {
            OutlinedTextField(text, { t -> text = t.filter { it.isDigit() || it == ',' || it == '.' } }, singleLine = true,
                suffix = { Text(unit) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        },
        confirmButton = { TextButton(onClick = { v?.let(onSave) }, enabled = v != null && v in 30f..300f) { Text("Guardar", color = Ion) } },
        dismissButton = {
            Row {
                if (onClear != null) TextButton(onClick = onClear) { Text("Quitar", color = TextMute) }
                TextButton(onClick = onDismiss) { Text("Cancelar", color = TextMute) }
            }
        },
    )
}

// ─── Cuerpo ──────────────────────────────────────────────────────────────────

private val parts = listOf("Cintura", "Cadera", "Pecho", "Brazo", "Muslo")
private fun BodyMeasurementEntity.values() = listOf(waistCm, hipCm, chestCm, armCm, thighCm)

private fun LazyListScope.bodyTab(s: ProgressUiState, vm: ProgressViewModel) {
    item {
        var add by remember { mutableStateOf(false) }
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("MEDIDAS (CM)", color = TextMute, style = mono11, modifier = Modifier.weight(1f))
                TextButton(onClick = { add = true }) { Text("Añadir", color = Ion) }
            }
            val latest = s.measurements.firstOrNull()
            val first = s.measurements.lastOrNull()
            if (latest == null) {
                Text("Mide cintura, cadera y lo que quieras cada 2–4 semanas. Con el peso estable, que baje la cintura es señal de que pierdes grasa.", color = TextMute, style = MaterialTheme.typography.bodySmall)
            } else {
                parts.forEachIndexed { i, label ->
                    val now = latest.values()[i]
                    if (now > 0f) Row {
                        Text(label, color = TextMute, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        val before = first?.values()?.get(i) ?: 0f
                        if (first != null && first.id != latest.id && before > 0f) {
                            val d = now - before
                            Text("${if (d > 0) "+" else if (d < 0) "−" else ""}${kg(abs(d))}  ", color = if (d < 0) Ion else TextMute, style = MaterialTheme.typography.labelMedium)
                        }
                        Text(kg(now), color = TextHigh, style = TextStyle(fontFamily = MonoFamily, fontSize = 14.sp))
                    }
                }
                Text("Última: ${latest.dateMillis.toDate().format(DateTimeFormatter.ofPattern("d MMM", es))}" + if (first != null && first.id != latest.id) " · cambio desde el ${first.dateMillis.toDate().format(DateTimeFormatter.ofPattern("d MMM", es))}" else "",
                    color = TextDim, style = MaterialTheme.typography.labelSmall)
            }
        }
        if (add) MeasurementDialog(s.measurements.firstOrNull(), onSave = { vm.saveMeasurement(it); add = false }, onDismiss = { add = false })
    }
    item { PhotosCard(s, vm) }
}

@Composable
private fun MeasurementDialog(last: BodyMeasurementEntity?, onSave: (BodyMeasurementEntity) -> Unit, onDismiss: () -> Unit) {
    val fields = remember { mutableStateListOf("", "", "", "", "") }
    fun num(t: String) = t.replace(',', '.').toFloatOrNull() ?: 0f
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Panel,
        title = { Text("Medidas de hoy", color = TextHigh) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                parts.forEachIndexed { i, label ->
                    OutlinedTextField(
                        fields[i], { t -> fields[i] = t.filter { it.isDigit() || it == ',' || it == '.' } },
                        label = { Text(label) }, singleLine = true, suffix = { Text("cm") },
                        placeholder = { last?.values()?.get(i)?.takeIf { it > 0f }?.let { Text("Antes ${kg(it)}") } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            val any = fields.any { num(it) > 0f }
            TextButton(enabled = any, onClick = {
                onSave(BodyMeasurementEntity(dateMillis = System.currentTimeMillis(), waistCm = num(fields[0]), hipCm = num(fields[1]),
                    chestCm = num(fields[2]), armCm = num(fields[3]), thighCm = num(fields[4])))
            }) { Text("Guardar", color = if (any) Ion else TextDim) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = TextMute) } },
    )
}

@Composable
private fun PhotosCard(s: ProgressUiState, vm: ProgressViewModel) {
    val context = LocalContext.current
    var pendingCamera by remember { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) pendingCamera?.let(vm::addPhoto) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(vm::addPhoto) }
    var open by remember { mutableStateOf<ProgressPhotoEntity?>(null) }
    var compare by remember { mutableStateOf(false) }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("FOTOS DE PROGRESO", color = TextMute, style = mono11, modifier = Modifier.weight(1f))
            if (s.photos.size >= 2) TextButton(onClick = { compare = true }) { Text("Comparar", color = Ion) }
        }
        Text("Solo se guardan en tu móvil, dentro de Halo. No salen en la galería ni en las copias.", color = TextMute, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                val dir = File(context.cacheDir, "camera").apply { mkdirs() }
                val f = File(dir, "progreso.jpg")
                val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                pendingCamera = uri; camera.launch(uri)
            }, modifier = Modifier.weight(1f), border = androidx.compose.foundation.BorderStroke(1.dp, LineStrong)) {
                Icon(Icons.Outlined.PhotoCamera, contentDescription = null, tint = Ion, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Cámara", color = TextHigh)
            }
            OutlinedButton(onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.weight(1f), border = androidx.compose.foundation.BorderStroke(1.dp, LineStrong)) {
                Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, tint = Ion, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Galería", color = TextHigh)
            }
        }
        s.photos.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { p ->
                    Box(Modifier.weight(1f).aspectRatio(0.75f).clip(RoundedCornerShape(12.dp)).background(PanelHigh).clickable { open = p }) {
                        AsyncImage(File(vm.photoDir, p.fileName), contentDescription = "Foto del ${p.dateMillis.toDate()}", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        Text(p.dateMillis.toDate().format(DateTimeFormatter.ofPattern("d MMM", es)), color = Color.White, style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.align(Alignment.BottomStart).background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    open?.let { p ->
        Dialog(onDismissRequest = { open = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { open = null }) { Icon(Icons.Outlined.Close, contentDescription = "Cerrar", tint = Color.White) }
                    Text(p.dateMillis.toDate().format(DateTimeFormatter.ofPattern("d 'de' MMMM yyyy", es)), color = Color.White, modifier = Modifier.weight(1f))
                    IconButton(onClick = { vm.deletePhoto(p); open = null }) { Icon(Icons.Outlined.Delete, contentDescription = "Borrar foto", tint = Color.White) }
                }
                AsyncImage(File(vm.photoDir, p.fileName), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
        }
    }
    if (compare && s.photos.size >= 2) {
        val before = s.photos.last(); val now = s.photos.first()
        Dialog(onDismissRequest = { compare = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { compare = false }) { Icon(Icons.Outlined.Close, contentDescription = "Cerrar", tint = Color.White) }
                    Text("Primera y última", color = Color.White)
                }
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Antes" to before, "Ahora" to now).forEach { (label, p) ->
                        Column(Modifier.weight(1f)) {
                            Text("$label · ${p.dateMillis.toDate().format(DateTimeFormatter.ofPattern("d MMM yy", es))}", color = Color.White, style = MaterialTheme.typography.labelMedium)
                            AsyncImage(File(vm.photoDir, p.fileName), contentDescription = label, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
    }
}

// ─── Sueño ───────────────────────────────────────────────────────────────────

private fun LazyListScope.sleepTab(s: ProgressUiState) {
    item {
        Card {
            Text("HORARIO", color = TextMute, style = mono11)
            val r = s.regularity
            if (r == null) {
                Text("Hacen falta al menos 3 noches con hora de dormir y despertar de Health Connect. Se irán guardando con cada sincronización.", color = TextMute, style = MaterialTheme.typography.bodySmall)
            } else {
                Row {
                    Column(Modifier.weight(1f)) {
                        Text("Te duermes", color = TextMute, style = MaterialTheme.typography.labelMedium)
                        Text(SleepStats.clock(r.avgBedMinutes), color = TextHigh, style = MaterialTheme.typography.headlineSmall)
                        Text("± ${r.bedSpreadMin} min", color = TextMute, style = MaterialTheme.typography.labelSmall)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Te despiertas", color = TextMute, style = MaterialTheme.typography.labelMedium)
                        Text(SleepStats.clock(r.avgWakeMinutes), color = TextHigh, style = MaterialTheme.typography.headlineSmall)
                        Text("± ${r.wakeSpreadMin} min", color = TextMute, style = MaterialTheme.typography.labelSmall)
                    }
                }
                Text("${r.label} · últimas ${r.nights} noches. Acostarte y levantarte a la misma hora (también el fin de semana) mejora la calidad del sueño.", color = TextMute, style = MaterialTheme.typography.bodySmall)
                NightsChart(s)
            }
        }
    }
    item {
        Card(border = if (s.sleepDebt7 >= 5f) Ember.copy(alpha = 0.5f) else Line) {
            Text("DEUDA DE SUEÑO · 7 NOCHES", color = TextMute, style = mono11)
            Row(verticalAlignment = Alignment.Bottom) {
                Text("%.1f".format(es, s.sleepDebt7), color = if (s.sleepDebt7 >= 5f) Ember else TextHigh, style = MaterialTheme.typography.displaySmall)
                Text(" h", color = TextMute, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp))
            }
            Text("Suma de lo que faltó cada noche para llegar a ${"%.0f".format(s.sleepTarget)} h.", color = TextMute, style = MaterialTheme.typography.bodySmall)
        }
    }
    item { HeartCard("PULSO EN REPOSO · 30 DÍAS", "lpm", s.health.map { it.restingHeartRate.toFloat() }, Ember, lowerIsBetter = true) }
    item { HeartCard("VARIABILIDAD CARDIACA · 30 DÍAS", "ms", s.health.map { it.hrvMs }, Flux, lowerIsBetter = false) }
}

/** Cada noche como una barra entre las 20:00 y las 12:00. */
@Composable
private fun NightsChart(s: ProgressUiState) {
    val nights = s.health.filter { it.sleepStartMillis > 0 && it.sleepEndMillis > it.sleepStartMillis }.takeLast(14)
    val ion = Ion; val line = Line
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        nights.forEach { n ->
            fun pos(ms: Long): Float {
                val t = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime()
                var m = t.hour * 60 + t.minute - 20 * 60
                if (m < 0) m += 1440
                return (m / (16f * 60)).coerceIn(0f, 1f)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(n.dateMillis.toDate().format(DateTimeFormatter.ofPattern("EEEEE d", es)), color = TextMute, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(44.dp))
                Canvas(Modifier.weight(1f).height(10.dp)) {
                    drawLine(line, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1f)
                    drawLine(ion, Offset(pos(n.sleepStartMillis) * size.width, size.height / 2), Offset(pos(n.sleepEndMillis) * size.width, size.height / 2), size.height, cap = StrokeCap.Round)
                }
            }
        }
        Row(Modifier.padding(start = 44.dp)) {
            listOf("20h", "0h", "4h", "8h", "12h").forEachIndexed { i, t ->
                Text(t, color = TextDim, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HeartCard(title: String, unit: String, values: List<Float>, color: Color, lowerIsBetter: Boolean) {
    val v = values.filter { it > 0f }
    Card {
        Text(title, color = TextMute, style = mono11)
        if (v.size < 3) {
            Text("Sin datos suficientes. Necesita un reloj o pulsera que lo mida y el permiso en Health Connect.", color = TextMute, style = MaterialTheme.typography.bodySmall)
        } else {
            val recent = v.takeLast(7).average().toFloat(); val base = v.average().toFloat()
            val diff = recent - base
            val good = if (lowerIsBetter) diff <= 0 else diff >= 0
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${recent.roundToInt()}", color = TextHigh, style = MaterialTheme.typography.headlineMedium)
                Text(" $unit · media 7 días", color = TextMute, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(bottom = 4.dp))
            }
            Text(
                if (abs(diff) < base * 0.03f) "Igual que tu media del mes (${base.roundToInt()} $unit)"
                else "${if (diff > 0) "Por encima" else "Por debajo"} de tu media del mes (${base.roundToInt()} $unit)" + if (good) ": buena señal de recuperación" else ": puede ser cansancio, estrés o poco sueño",
                color = if (abs(diff) < base * 0.03f) TextMute else if (good) Ion else Ember, style = MaterialTheme.typography.labelMedium,
            )
            val lo = v.min(); val hi = v.max().coerceAtLeast(lo + 1f)
            Canvas(Modifier.fillMaxWidth().height(60.dp)) {
                val pts = values.mapIndexedNotNull { i, x -> if (x > 0f) Offset(i.toFloat() / (values.size - 1).coerceAtLeast(1) * size.width, size.height * (1f - (x - lo) / (hi - lo))) else null }
                val path = Path().apply { pts.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
                drawPath(path, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
                pts.lastOrNull()?.let { drawCircle(color, 4.dp.toPx(), it) }
            }
        }
    }
}

// ─── Semana ──────────────────────────────────────────────────────────────────

private fun LazyListScope.weekTab(s: ProgressUiState, vm: ProgressViewModel) {
    val today = Today.date.value
    item {
        val f = DateTimeFormatter.ofPattern("d MMM", es)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.setWeek(s.weekMonday.minusWeeks(1)) }) { Icon(Icons.Outlined.ChevronLeft, contentDescription = "Semana anterior", tint = TextHigh) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (s.weekMonday == today.with(java.time.DayOfWeek.MONDAY)) "ESTA SEMANA" else "SEMANA", color = TextMute, style = mono11)
                Text("${s.weekMonday.format(f)} – ${s.weekMonday.plusDays(6).format(f)}", color = TextHigh, style = MaterialTheme.typography.titleMedium)
            }
            val canForward = s.weekMonday.plusWeeks(1) <= today
            IconButton(onClick = { vm.setWeek(s.weekMonday.plusWeeks(1)) }, enabled = canForward) {
                Icon(Icons.Outlined.ChevronRight, contentDescription = "Semana siguiente", tint = if (canForward) TextHigh else TextDim)
            }
        }
    }
    s.streak?.let { st ->
        item {
            Card(border = if (st.current >= 3) Ion.copy(alpha = 0.5f) else Line) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.LocalFireDepartment, contentDescription = null, tint = if (st.current > 0) Ember else TextDim, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${st.current} ${if (st.current == 1) "día" else "días"} de racha", color = TextHigh, style = MaterialTheme.typography.titleMedium)
                        Text("Récord: ${st.longest} · un día flojo por semana no la rompe", color = TextMute, style = MaterialTheme.typography.labelSmall)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    s.weekDays.forEach { d ->
                        val good = com.lifedashboard.domain.history.HistoryMath.isGoodDay(d)
                        val future = d.date.isAfter(today)
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(26.dp).clip(CircleShape).background(if (good) Ion else Color.Transparent).border(1.dp, if (good) Ion else if (future) Line else LineStrong, CircleShape))
                            Text(d.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, es).uppercase(), color = TextMute, style = mono11)
                        }
                    }
                }
            }
        }
    }
    item {
        Card {
            Text("OBJETIVOS DE LA SEMANA", color = TextMute, style = mono11)
            s.goals.forEach { g ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row {
                        Text(g.label, color = TextHigh, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text("${g.done} / ${g.goal} ${g.unit}", color = if (g.done >= g.goal) Ion else TextMute, style = MaterialTheme.typography.labelMedium)
                    }
                    Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(Line)) {
                        Box(Modifier.fillMaxWidth((g.done.toFloat() / g.goal).coerceIn(0f, 1f)).fillMaxHeight().background(if (g.done >= g.goal) Ion else Flux))
                    }
                }
            }
        }
    }
    s.week?.let { w ->
        item {
            Card {
                Text("RESUMEN", color = TextMute, style = mono11)
                val rows = listOfNotNull(
                    w.avgHalo?.let { "Halo medio" to ("$it" + (w.haloDelta?.let { d -> if (d >= 0) "  (+$d)" else "  ($d)" } ?: "")) },
                    w.avgBalance?.let { "Balance medio" to "${if (it > 0) "+" else ""}$it kcal/día" },
                    w.avgSteps?.let { "Pasos medios" to "%,d".format(es, it) },
                    w.avgSleep?.let { "Sueño medio" to "%.1f h".format(es, it) },
                    "Entrenos" to "${w.trainedDays} (${w.workoutMinutes} min)",
                    w.weightChange?.let { "Peso" to "${if (it > 0) "+" else ""}${kg(it)} kg" },
                    "Días buenos (Halo 60+)" to "${w.goodDays} / 7",
                )
                rows.forEachIndexed { i, (k, v) ->
                    Row {
                        Text(k, color = TextMute, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(v, color = TextHigh, style = TextStyle(fontFamily = MonoFamily, fontSize = 14.sp))
                    }
                    if (i < rows.lastIndex) HorizontalDivider(color = Line)
                }
            }
        }
    }
    s.insight?.let { text ->
        item {
            Card(border = Flux.copy(alpha = 0.4f)) {
                Text("LO QUE DICEN TUS DATOS", color = TextMute, style = mono11)
                Text(text, color = TextHigh, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
