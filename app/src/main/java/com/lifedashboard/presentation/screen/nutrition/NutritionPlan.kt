package com.lifedashboard.presentation.screen.nutrition

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifedashboard.data.local.entity.PlanItemEntity
import com.lifedashboard.data.local.entity.ShoppingItemEntity
import com.lifedashboard.presentation.theme.*
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val es = Locale("es", "ES")
private val mono11 = TextStyle(fontFamily = MonoFamily, fontSize = 11.sp, letterSpacing = 1.2.sp)

/** Las tres partes de Comida. */
internal enum class NutritionSection(val label: String) { DIARIO("Diario"), PLAN("Plan"), COMPRA("Compra") }

@Composable
internal fun SectionTabs(selected: NutritionSection, onSelect: (NutritionSection) -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(Modifier.fillMaxWidth().clip(shape).border(1.dp, LineStrong, shape).padding(3.dp)) {
        NutritionSection.entries.forEach { s ->
            val on = s == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(if (on) PanelHigh else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(s) }.padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) { Text(s.label, color = if (on) TextHigh else TextMute, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

private fun dayMillis(d: LocalDate) = d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

// ─── Plan de la semana ───────────────────────────────────────────────────────

internal class PlanActions(
    val setWeek: (LocalDate) -> Unit,
    val add: (LocalDate, String) -> Unit,
    val remove: (PlanItemEntity) -> Unit,
    val log: (List<PlanItemEntity>) -> Unit,
    val copyNextWeek: () -> Unit,
    val makeShopping: () -> Unit,
)

@Composable
internal fun MealPlanScreen(state: NutritionUiState, tabs: @Composable () -> Unit, a: PlanActions) {
    val monday = state.planWeekStart
    val today = com.lifedashboard.core.util.Today.date.value
    val days = (0..6).map { monday.plusDays(it.toLong()) }
    val fmt = DateTimeFormatter.ofPattern("d MMM", es)
    var menu by remember { mutableStateOf(false) }
    LazyColumn(
        Modifier.fillMaxSize().background(Obsidian),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 52.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("SEMANA DEL ${monday.format(fmt).uppercase()} AL ${monday.plusDays(6).format(fmt).uppercase()}", color = TextMute, style = mono11)
                    Text("Plan", color = TextHigh, style = MaterialTheme.typography.headlineMedium)
                }
                IconButton(onClick = { a.setWeek(monday.minusWeeks(1)) }) { Icon(Icons.Outlined.ChevronLeft, contentDescription = "Semana anterior", tint = TextHigh) }
                IconButton(onClick = { a.setWeek(monday.plusWeeks(1)) }) { Icon(Icons.Outlined.ChevronRight, contentDescription = "Semana siguiente", tint = TextHigh) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, contentDescription = "Más opciones", tint = TextHigh) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = Panel) {
                        DropdownMenuItem(text = { Text("Copiar a la semana siguiente", color = TextHigh) }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, tint = Ion) },
                            onClick = { menu = false; a.copyNextWeek() }, enabled = state.planItems.isNotEmpty())
                        DropdownMenuItem(text = { Text("Crear lista de la compra", color = TextHigh) }, leadingIcon = { Icon(Icons.Outlined.ShoppingCart, null, tint = Ion) },
                            onClick = { menu = false; a.makeShopping() }, enabled = state.planItems.isNotEmpty())
                        if (monday != today.with(java.time.DayOfWeek.MONDAY)) DropdownMenuItem(
                            text = { Text("Ir a esta semana", color = TextHigh) }, leadingIcon = { Icon(Icons.Outlined.Today, null, tint = Ion) },
                            onClick = { menu = false; a.setWeek(today.with(java.time.DayOfWeek.MONDAY)) })
                    }
                }
            }
        }
        item { tabs() }
        item {
            val planned = days.map { d -> state.planItems.filter { it.dateMillis == dayMillis(d) }.sumOf { it.calories.toDouble() } }.filter { it > 0 }
            val avg = if (planned.isEmpty()) 0 else (planned.sum() / planned.size).roundToInt()
            Text(
                if (planned.isEmpty()) "Planifica tus comidas: toca + en cada día. Luego regístralas con un toque y crea la lista de la compra."
                else "${planned.size} ${if (planned.size == 1) "día planificado" else "días planificados"} · media de $avg kcal (objetivo ${state.targetCalories.roundToInt()})",
                color = TextMute, style = MaterialTheme.typography.bodySmall,
            )
        }
        items(days, key = { "plan_$it" }) { d ->
            DayPlanCard(
                date = d, isToday = d == today, canLog = !d.isAfter(today),
                items = state.planItems.filter { it.dateMillis == dayMillis(d) },
                target = state.targetCalories,
                onAdd = { a.add(d, it) }, onRemove = a.remove, onLog = a.log,
            )
        }
    }
}

@Composable
private fun DayPlanCard(
    date: LocalDate, isToday: Boolean, canLog: Boolean, items: List<PlanItemEntity>, target: Float,
    onAdd: (String) -> Unit, onRemove: (PlanItemEntity) -> Unit, onLog: (List<PlanItemEntity>) -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    val kcal = items.sumOf { it.calories.toDouble() }.toFloat()
    var pick by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Panel).border(1.dp, if (isToday) Ion.copy(alpha = 0.6f) else Line, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    date.format(DateTimeFormatter.ofPattern("EEEE d", es)).replaceFirstChar { it.uppercase() } + if (isToday) " · hoy" else "",
                    color = TextHigh, style = MaterialTheme.typography.titleMedium,
                )
                if (items.isNotEmpty()) Text("${kcal.roundToInt()} kcal · ${items.sumOf { it.protein.toDouble() }.roundToInt()} g de proteína", color = TextMute, style = MaterialTheme.typography.labelMedium)
            }
            if (canLog && items.isNotEmpty()) TextButton(onClick = { onLog(items) }) { Text("Registrar", color = Ion) }
            Box {
                IconButton(onClick = { pick = true }, modifier = Modifier.semantics { contentDescription = "Añadir al plan del ${date.dayOfMonth}" }) {
                    Icon(Icons.Outlined.Add, contentDescription = null, tint = Ion)
                }
                DropdownMenu(expanded = pick, onDismissRequest = { pick = false }, containerColor = Panel) {
                    MealSectionType.entries.forEach { m ->
                        DropdownMenuItem(text = { Text(m.title, color = TextHigh) }, leadingIcon = { Icon(mealIcon(m.key), null, tint = Ion) },
                            onClick = { pick = false; onAdd(m.key) })
                    }
                }
            }
        }
        if (items.isNotEmpty()) {
            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Line)) {
                Box(Modifier.fillMaxWidth((kcal / target.coerceAtLeast(1f)).coerceIn(0f, 1f)).fillMaxHeight().background(if (kcal > target * 1.05f) Ember else Ion))
            }
            items.groupBy { it.mealType }.entries.sortedBy { (t, _) -> MealSectionType.entries.indexOfFirst { it.key == t } }.forEach { (type, list) ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Icon(mealIcon(type), contentDescription = null, tint = mealColor(type), modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(MealSectionType.labelFor(type).uppercase(), color = TextMute, style = mono11, modifier = Modifier.weight(1f))
                    if (canLog) Text("Registrar", color = Ion, style = MaterialTheme.typography.labelMedium, modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onLog(list) }.padding(4.dp))
                }
                list.forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.name, color = TextHigh, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("${p.grams.roundToInt()} g · ${p.calories.roundToInt()}", color = TextMute, style = MaterialTheme.typography.labelSmall)
                        IconButton(onClick = { onRemove(p) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Outlined.Close, contentDescription = "Quitar ${p.name} del plan", tint = TextMute, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

/** En el diario: lo planificado para ese día, listo para registrar. */
@Composable
internal fun PlannedTodayCard(items: List<PlanItemEntity>, onLog: (List<PlanItemEntity>) -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Panel).border(1.dp, Flux.copy(alpha = 0.5f), shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("PLANIFICADO", color = TextMute, style = mono11)
                Text("${items.size} ${if (items.size == 1) "alimento" else "alimentos"} · ${items.sumOf { it.calories.toDouble() }.roundToInt()} kcal", color = TextHigh, style = MaterialTheme.typography.titleSmall)
            }
            TextButton(onClick = { onLog(items) }) { Text("Registrar todo", color = Ion) }
        }
        items.groupBy { it.mealType }.entries.sortedBy { (t, _) -> MealSectionType.entries.indexOfFirst { it.key == t } }.forEach { (type, list) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onLog(list) }.padding(vertical = 4.dp)) {
                Icon(mealIcon(type), contentDescription = null, tint = mealColor(type), modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("${MealSectionType.labelFor(type)}: ${list.joinToString { it.name }}", color = TextMute, style = MaterialTheme.typography.bodySmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Icon(Icons.Outlined.AddTask, contentDescription = "Registrar ${MealSectionType.labelFor(type).lowercase()}", tint = Ion, modifier = Modifier.size(18.dp))
            }
        }
    }
}

// ─── Lista de la compra ──────────────────────────────────────────────────────

internal class ShoppingActions(
    val generate: () -> Unit,
    val add: (String) -> Unit,
    val toggle: (ShoppingItemEntity) -> Unit,
    val delete: (ShoppingItemEntity) -> Unit,
    val clearChecked: () -> Unit,
    val share: (String) -> Unit,
)

@Composable
internal fun ShoppingScreen(state: NutritionUiState, tabs: @Composable () -> Unit, a: ShoppingActions) {
    val pending = state.shopping.count { !it.checked }
    var text by remember { mutableStateOf("") }
    val fmt = DateTimeFormatter.ofPattern("d MMM", es)
    LazyColumn(
        Modifier.fillMaxSize().background(Obsidian),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 52.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (state.shopping.isEmpty()) "LISTA VACÍA" else "$pending POR COMPRAR", color = TextMute, style = mono11)
                    Text("Compra", color = TextHigh, style = MaterialTheme.typography.headlineMedium)
                }
                if (state.shopping.isNotEmpty()) IconButton(onClick = {
                    a.share(state.shopping.filter { !it.checked }.joinToString("\n") { "• ${it.name}" + if (it.detail.isNotBlank()) " (${it.detail})" else "" })
                }) { Icon(Icons.Outlined.Share, contentDescription = "Compartir la lista", tint = TextHigh) }
            }
        }
        item { tabs() }
        item {
            val shape = RoundedCornerShape(18.dp)
            Row(
                Modifier.fillMaxWidth().clip(shape).background(Panel).border(1.dp, Line, shape).clickable(onClick = a.generate).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.EventNote, contentDescription = null, tint = Ion)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Crear desde el plan", color = TextHigh, style = MaterialTheme.typography.bodyMedium)
                    Text("Semana del ${state.planWeekStart.format(fmt)} · las recetas se desglosan en ingredientes", color = TextMute, style = MaterialTheme.typography.labelSmall)
                }
                Icon(Icons.Outlined.Refresh, contentDescription = null, tint = TextMute)
            }
        }
        item {
            val shape = RoundedCornerShape(50)
            Row(
                Modifier.fillMaxWidth().clip(shape).background(Panel).border(1.dp, LineStrong, shape).padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    if (text.isEmpty()) Text("Añadir algo a la lista", color = TextDim, style = MaterialTheme.typography.bodyMedium)
                    BasicTextField(
                        value = text, onValueChange = { text = it }, singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextHigh), cursorBrush = SolidColor(Ion),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { a.add(text); text = "" }),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Añadir a la lista de la compra" },
                    )
                }
                IconButton(onClick = { a.add(text); text = "" }, enabled = text.isNotBlank()) {
                    Icon(Icons.Outlined.Add, contentDescription = "Añadir", tint = if (text.isNotBlank()) Ion else TextDim)
                }
            }
        }
        if (state.shopping.isEmpty()) item {
            Text("Crea la lista desde tu plan de la semana o añade cosas a mano.", color = TextMute, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 16.dp))
        }
        items(state.shopping, key = { "shop_${it.id}" }) { item -> ShoppingRow(item, a) }
        if (state.shopping.any { it.checked }) item {
            TextButton(onClick = a.clearChecked) { Text("Quitar lo tachado", color = TextMute) }
        }
    }
}

@Composable
private fun ShoppingRow(item: ShoppingItemEntity, a: ShoppingActions) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(if (item.checked) Color.Transparent else Panel).clickable(role = Role.Checkbox) { a.toggle(item) }
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(if (item.checked) Ion else Color.Transparent).border(1.5.dp, if (item.checked) Ion else LineStrong, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (item.checked) Icon(Icons.Outlined.Check, contentDescription = null, tint = OnAccent, modifier = Modifier.size(16.dp)) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, color = if (item.checked) TextDim else TextHigh, style = MaterialTheme.typography.bodyMedium,
                textDecoration = if (item.checked) TextDecoration.LineThrough else null, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (item.detail.isNotBlank()) Text(item.detail, color = TextMute, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
        IconButton(onClick = { a.delete(item) }, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Outlined.Close, contentDescription = "Borrar ${item.name}", tint = TextMute, modifier = Modifier.size(16.dp))
        }
    }
}
