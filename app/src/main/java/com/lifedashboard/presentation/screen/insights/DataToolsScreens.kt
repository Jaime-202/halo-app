package com.lifedashboard.presentation.screen.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifedashboard.presentation.theme.*
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

private val es = Locale("es", "ES")

/** Elige el mes y comparte el informe en PDF. */
@Composable
fun MonthReportDialog(viewModel: DataToolsViewModel, onDismiss: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val now = YearMonth.now()
    // El mes en curso solo si ya van unos días; si no, por defecto el anterior
    val options = listOf(now, now.minusMonths(1), now.minusMonths(2))
    var chosen by remember { mutableStateOf(if (java.time.LocalDate.now().dayOfMonth >= 10) now else now.minusMonths(1)) }
    AlertDialog(
        onDismissRequest = { viewModel.clearReportError(); onDismiss() },
        containerColor = Panel,
        title = { Text("Informe mensual", color = TextHigh) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Un PDF de una página con peso, comida, sueño y actividad del mes, para tu nutricionista o tu médico.",
                    color = TextMute, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEach { m ->
                        FilterChip(
                            selected = chosen == m,
                            onClick = { chosen = m },
                            label = { Text(m.month.getDisplayName(TextStyle.SHORT_STANDALONE, es).replaceFirstChar { it.titlecase(es) } + if (m.year != now.year) " ${m.year % 100}" else "") },
                        )
                    }
                }
                state.reportError?.let { Text(it, color = Ember, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = { viewModel.shareMonthReport(chosen) }, enabled = !state.reportBusy) {
                if (state.reportBusy) CircularProgressIndicator(Modifier.size(16.dp), color = Ion, strokeWidth = 2.dp)
                else Text("Crear y compartir", color = Ion)
            }
        },
        dismissButton = { TextButton(onClick = { viewModel.clearReportError(); onDismiss() }) { Text("Cerrar", color = TextMute) } },
    )
}

private val suggestions = listOf(
    "¿Por qué duermo peor algunos días?",
    "¿Cómo influyen los pasos en mi sueño?",
    "¿Voy bien para mi objetivo de peso?",
    "¿Qué días como peor?",
)

/** "Pregúntale a tus datos": preguntas libres a Gemini con un resumen de los últimos 60 días. */
@Composable
fun AskDataScreen(viewModel: DataToolsViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsState()
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(state.history.size, state.asking) {
        if (state.history.isNotEmpty()) listState.animateScrollToItem(state.history.size)
    }
    Column(Modifier.fillMaxSize().background(Obsidian).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = TextHigh) }
            Column {
                Text("GEMINI · ÚLTIMOS 60 DÍAS", color = TextMute,
                    style = androidx.compose.ui.text.TextStyle(fontFamily = MonoFamily, fontSize = 11.sp, letterSpacing = 1.2.sp))
                Text("Pregúntale a tus datos", color = TextHigh, style = MaterialTheme.typography.titleLarge)
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Solo se envían cifras por día (pasos, sueño, calorías, peso, ánimo…). Nunca nombres de comidas, notas ni fotos.",
                        color = TextMute, style = MaterialTheme.typography.bodySmall)
                    if (!state.hasApiKey) Text("Necesitas tu clave gratuita de Gemini en Ajustes → Gemini.", color = Ember, style = MaterialTheme.typography.bodyMedium)
                    if (state.history.isEmpty()) suggestions.forEach { s ->
                        SuggestionChip(onClick = { viewModel.ask(s) }, label = { Text(s) }, enabled = state.hasApiKey && !state.asking)
                    }
                }
            }
            items(state.history) { e ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(e.question, color = TextHigh, style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.align(Alignment.End).clip(RoundedCornerShape(14.dp)).background(PanelHigh).padding(horizontal = 12.dp, vertical = 8.dp))
                    when {
                        e.answer != null -> Text(e.answer, color = TextHigh, style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(1.dp, Line, RoundedCornerShape(14.dp)).padding(14.dp))
                        e.error != null -> Text(e.error, color = Ember, style = MaterialTheme.typography.bodyMedium)
                        else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(Modifier.size(16.dp), color = Ion, strokeWidth = 2.dp)
                            Text("Mirando tus datos…", color = TextMute, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input, onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Escribe tu pregunta") },
                enabled = state.hasApiKey,
                maxLines = 3,
                shape = RoundedCornerShape(16.dp),
            )
            IconButton(onClick = { viewModel.ask(input); input = "" }, enabled = input.isNotBlank() && !state.asking && state.hasApiKey) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Preguntar", tint = if (input.isNotBlank()) Ion else TextDim)
            }
        }
    }
}
