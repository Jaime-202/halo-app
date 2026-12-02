package com.lifedashboard.presentation.screen.dashboard.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifedashboard.domain.score.Advice
import com.lifedashboard.domain.score.DayCheck
import com.lifedashboard.domain.score.GoalSuggestion
import com.lifedashboard.domain.score.ScorePart
import com.lifedashboard.presentation.theme.*
import kotlin.math.roundToInt

private val mono11 = TextStyle(fontFamily = MonoFamily, fontSize = 11.sp, letterSpacing = 1.2.sp)
private val es = java.util.Locale("es", "ES")

/** Línea bajo el anillo: qué subiría más el Halo Score. Al tocarla, el desglose. */
@Composable
fun ScoreWhyRow(score: Int?, parts: List<ScorePart>, onClick: () -> Unit) {
    if (score == null || parts.isEmpty()) return
    val top = parts.firstOrNull { it.gainPoints > 0 && it.action != null }
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Panel).border(1.dp, Line, shape).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.TrendingUp, contentDescription = null, tint = Ion, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("Por qué tienes $score", color = TextHigh, style = MaterialTheme.typography.bodyMedium)
            Text(top?.let { "${it.action} (+${it.gainPoints})" } ?: "Todo lo que cuenta está completo hoy", color = TextMute, style = MaterialTheme.typography.labelSmall, maxLines = 2)
        }
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = TextMute)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScoreSheet(score: Int, parts: List<ScorePart>, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Obsidian) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("HALO SCORE", color = TextMute, style = mono11)
            Row(verticalAlignment = Alignment.Bottom) {
                Text("$score", color = TextHigh, style = MaterialTheme.typography.displaySmall)
                Text(" / 100", color = TextMute, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp))
            }
            Text("Es la media de lo que cumples hoy en pasos, sueño, comida (cerca de tu objetivo) y recordatorios. Lo que no tiene datos no cuenta. A partir de 60 el día suma a tu racha.",
                color = TextMute, style = MaterialTheme.typography.bodySmall)
            parts.forEach { p ->
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.label, color = TextHigh, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(p.detail, color = TextMute, style = TextStyle(fontFamily = MonoFamily, fontSize = 12.sp))
                    }
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Line)) {
                        Box(Modifier.fillMaxWidth(p.value.coerceIn(0f, 1f)).fillMaxHeight().background(if (p.value >= 1f) Ion else Flux))
                    }
                    if (p.action != null && p.gainPoints > 0) Text("${p.action} · +${p.gainPoints} puntos", color = if (p == parts.first()) Ion else TextMute, style = MaterialTheme.typography.labelSmall)
                    else if (p.value >= 1f) Text("Completo", color = Ion, style = MaterialTheme.typography.labelSmall)
                }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("Entendido", color = Ion) }
        }
    }
}

/** Recomendación del día. */
@Composable
fun AdviceCard(a: Advice) {
    val (icon, color) = when (a.kind) {
        Advice.Kind.DESCANSO -> Icons.Outlined.SelfImprovement to Flux
        Advice.Kind.SUENO -> Icons.Outlined.Bedtime to Flux
        Advice.Kind.MOVERSE -> Icons.Outlined.DirectionsWalk to Ion
        Advice.Kind.PROTEINA -> Icons.Outlined.Egg to Ember
        Advice.Kind.COMIDA -> Icons.Outlined.Restaurant to Ember
        Advice.Kind.BIEN -> Icons.Outlined.ThumbUp to Ion
    }
    val shape = RoundedCornerShape(20.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(Panel).border(1.dp, color.copy(alpha = 0.45f), shape).padding(16.dp)) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(color.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("PARA HOY", color = TextMute, style = mono11)
            Text(a.title, color = TextHigh, style = MaterialTheme.typography.titleSmall)
            Text(a.reason, color = TextMute, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Propuesta de ajustar el objetivo de pasos. */
@Composable
fun GoalSuggestionCard(s: GoalSuggestion, onAccept: () -> Unit, onLater: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Panel).border(1.dp, Ion.copy(alpha = 0.45f), shape).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("OBJETIVO DE PASOS", color = TextMute, style = mono11)
        Text(
            if (s.isRaise) "¿Subirlo a ${"%,d".format(es, s.proposed)}?" else "¿Bajarlo a ${"%,d".format(es, s.proposed)}?",
            color = TextHigh, style = MaterialTheme.typography.titleMedium,
        )
        Text("${s.reason} Ahora es ${"%,d".format(es, s.current)}.", color = TextMute, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAccept, colors = ButtonDefaults.buttonColors(containerColor = Ion, contentColor = OnAccent), shape = RoundedCornerShape(12.dp)) {
                Text(if (s.isRaise) "Subir" else "Bajar")
            }
            TextButton(onClick = onLater) { Text("Ahora no", color = TextMute) }
        }
    }
}

/** Cierre del día (por la noche): qué se ha cumplido. */
@Composable
fun DayCloseCard(checks: List<DayCheck>) {
    val withData = checks.filter { it.done != null }
    if (withData.isEmpty()) return
    val done = withData.count { it.done == true }
    val shape = RoundedCornerShape(22.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Panel).border(1.dp, Line, shape).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("CIERRE DEL DÍA", color = TextMute, style = mono11)
        Text(
            when {
                done == withData.size -> "Día completo: has cumplido todo"
                done * 2 >= withData.size -> "Buen día: $done de ${withData.size} objetivos"
                else -> "$done de ${withData.size} objetivos. Mañana, otra oportunidad"
            },
            color = TextHigh, style = MaterialTheme.typography.titleSmall,
        )
        checks.forEach { c ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (ic, col) = when (c.done) { true -> Icons.Outlined.CheckCircle to Ion; false -> Icons.Outlined.RadioButtonUnchecked to TextMute; null -> Icons.Outlined.Remove to TextDim }
                Icon(ic, contentDescription = when (c.done) { true -> "Cumplido"; false -> "Sin cumplir"; null -> "Sin datos" }, tint = col, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(c.label, color = if (c.done == null) TextDim else TextHigh, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                Text(c.detail, color = TextMute, style = TextStyle(fontFamily = MonoFamily, fontSize = 12.sp))
            }
        }
    }
}
