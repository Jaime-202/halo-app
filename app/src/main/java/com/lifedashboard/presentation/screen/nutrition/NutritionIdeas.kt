package com.lifedashboard.presentation.screen.nutrition

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifedashboard.data.remote.food.FoodAiService
import com.lifedashboard.domain.food.MealIdea
import com.lifedashboard.presentation.theme.*
import kotlin.math.roundToInt

private val mono11 = TextStyle(fontFamily = MonoFamily, fontSize = 11.sp, letterSpacing = 1.2.sp)

/** Acceso a "¿Qué como?" en el diario. */
@Composable
internal fun IdeasRow(remainingKcal: Float, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Panel).border(1.dp, Line, shape).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Lightbulb, contentDescription = null, tint = Ion)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("¿Qué como?", color = TextHigh, style = MaterialTheme.typography.bodyMedium)
            Text("Ideas para tus ${remainingKcal.roundToInt()} kcal con lo que sueles comer", color = TextMute, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MealIdeasSheet(
    state: NutritionUiState,
    onAddIdea: (MealIdea) -> Unit,
    onAskGemini: () -> Unit,
    onUseAiIdea: (FoodAiService.AiMealIdea) -> Unit,
    onDismiss: () -> Unit,
) {
    val type = state.ideasMealType ?: return
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Obsidian) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("IDEAS PARA ${MealSectionType.labelFor(type).uppercase()}", color = TextMute, style = mono11)
            Text(
                "Te quedan ${(state.targetCalories - state.totalCalories).roundToInt()} kcal y ${(state.targetProtein - state.totalProtein).coerceAtLeast(0f).roundToInt()} g de proteína",
                color = TextHigh, style = MaterialTheme.typography.titleMedium,
            )
            if (state.mealIdeas.isEmpty()) {
                Text("Aún no hay suficientes comidas tuyas para proponer algo. Apunta unos días o pide ideas a Gemini.", color = TextMute, style = MaterialTheme.typography.bodySmall)
            }
            state.mealIdeas.forEach { idea ->
                IdeaCard(
                    title = idea.title,
                    detail = idea.items.joinToString(" · ") { (f, g) -> "${g.roundToInt()} g" } + "  ·  ${idea.kcal.roundToInt()} kcal · ${idea.protein.roundToInt()} g proteína",
                    onAdd = { onAddIdea(idea) },
                )
            }
            HorizontalDivider(color = Line)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = Flux, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("CON GEMINI", color = TextMute, style = mono11)
            }
            when {
                !state.hasGeminiApiKey -> Text("Activa Gemini en el menú de Comida para pedir ideas nuevas con IA.", color = TextMute, style = MaterialTheme.typography.bodySmall)
                state.aiIdeasLoading -> LinearProgressIndicator(color = Flux, trackColor = Line, modifier = Modifier.fillMaxWidth())
                state.aiIdeas == null -> OutlinedButton(onClick = onAskGemini, border = androidx.compose.foundation.BorderStroke(1.dp, Flux)) { Text("Pedir ideas nuevas", color = Flux) }
                else -> state.aiIdeas.forEach { idea ->
                    IdeaCard(title = idea.name, detail = "${idea.description}\n${idea.kcal} kcal · ${idea.protein} g proteína", onAdd = { onUseAiIdea(idea) })
                }
            }
        }
    }
}

@Composable
private fun IdeaCard(title: String, detail: String, onAdd: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(Panel).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = TextHigh, style = MaterialTheme.typography.bodyMedium)
            Text(detail, color = TextMute, style = MaterialTheme.typography.labelSmall)
        }
        TextButton(onClick = onAdd) { Text("Añadir", color = Ion) }
    }
}
