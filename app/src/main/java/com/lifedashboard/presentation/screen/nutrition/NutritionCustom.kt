package com.lifedashboard.presentation.screen.nutrition

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.lifedashboard.data.local.entity.CustomFoodEntity
import com.lifedashboard.data.local.entity.RecipeEntity
import com.lifedashboard.presentation.theme.*
import kotlin.math.roundToInt

/** Fila de receta o alimento propio en "Mis comidas", con menú para editar o borrar. */
@Composable
internal fun OwnRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    added: Boolean,
    onAdd: () -> Unit,
    onEdit: (() -> Unit)?,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val s = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().clip(s).background(if (added) PanelHigh else Panel).clickable(onClick = onAdd).padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Ion)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextHigh, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            Text(subtitle, color = TextMute, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
        if (added) Icon(Icons.Outlined.Check, contentDescription = "En la cesta", tint = Ion)
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, contentDescription = "Opciones de $title", tint = TextMute) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = Panel) {
                if (onEdit != null) DropdownMenuItem(
                    text = { Text("Editar", color = TextHigh) },
                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null, tint = Ion) },
                    onClick = { menu = false; onEdit() },
                )
                DropdownMenuItem(
                    text = { Text("Borrar", color = TextHigh) },
                    leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = Ember) },
                    onClick = { menu = false; onDelete() },
                )
            }
        }
    }
}

internal fun recipeSubtitle(r: RecipeEntity): String {
    val per = r.totalCalories / r.servings.coerceAtLeast(1)
    return "${r.servings} ${if (r.servings == 1) "ración" else "raciones"} · ${per.roundToInt()} kcal por ración"
}

internal fun customSubtitle(f: CustomFoodEntity): String =
    listOfNotNull(f.brand.takeIf { it.isNotBlank() }, "${f.caloriesPer100g.roundToInt()} kcal/100 g").joinToString(" · ")

/**
 * Diálogo dibujado dentro de la misma ventana (no una ventana nueva encima de otra),
 * para que el teclado y el foco funcionen bien dentro de Añadir comida.
 */
@Composable
internal fun InlineDialog(
    title: String,
    onDismiss: () -> Unit,
    confirm: @Composable () -> Unit,
    dismiss: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        Modifier.fillMaxSize().background(Obsidian.copy(alpha = 0.72f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
            .imePadding().padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        val shape = RoundedCornerShape(26.dp)
        Column(
            Modifier.fillMaxWidth().clip(shape).background(Panel).border(1.dp, Line, shape)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(title, color = TextHigh, style = MaterialTheme.typography.titleLarge)
            Column(Modifier.weight(1f, fill = false), content = content)
            Row(Modifier.align(Alignment.End)) { dismiss(); confirm() }
        }
    }
}

/** Guardar la cesta como receta: nombre y raciones. */
@Composable
internal fun SaveRecipeDialog(
    initialName: String,
    initialServings: Int,
    totalKcal: Float,
    onSave: (String, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var servings by remember { mutableIntStateOf(initialServings.coerceAtLeast(1)) }
    InlineDialog(
        title = "Guardar receta",
        onDismiss = onDismiss,
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, singleLine = true,
                    label = { Text("Nombre") }, modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Raciones", color = TextHigh, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = { if (servings > 1) servings-- }) { Icon(Icons.Outlined.Remove, contentDescription = "Menos raciones", tint = Ion) }
                    Text("$servings", color = TextHigh, style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = { if (servings < 20) servings++ }) { Icon(Icons.Outlined.Add, contentDescription = "Más raciones", tint = Ion) }
                }
                Text("${(totalKcal / servings).roundToInt()} kcal por ración", color = TextMute, style = MaterialTheme.typography.labelMedium)
            }
        },
        confirm = {
            TextButton(onClick = { onSave(name.trim(), servings) }, enabled = name.isNotBlank()) { Text("Guardar", color = if (name.isNotBlank()) Ion else TextDim) }
        },
        dismiss = { TextButton(onClick = onDismiss) { Text("Cancelar", color = TextMute) } },
    )
}

/** Crear o editar un alimento propio (valores por 100 g, como en la etiqueta). */
@Composable
internal fun CustomFoodDialog(
    initial: CustomFoodEntity?,
    onSave: (CustomFoodEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    fun f(v: Float?) = v?.let { if (it == it.roundToInt().toFloat()) it.roundToInt().toString() else "%.1f".format(it).replace(',', '.') } ?: ""
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var brand by remember { mutableStateOf(initial?.brand ?: "") }
    var serving by remember { mutableStateOf(f(initial?.servingSizeGrams ?: 100f)) }
    var kcal by remember { mutableStateOf(f(initial?.caloriesPer100g)) }
    var p by remember { mutableStateOf(f(initial?.proteinPer100g)) }
    var c by remember { mutableStateOf(f(initial?.carbsPer100g)) }
    var fat by remember { mutableStateOf(f(initial?.fatPer100g)) }
    var fib by remember { mutableStateOf(f(initial?.fiberPer100g)) }
    var sug by remember { mutableStateOf(f(initial?.sugarPer100g)) }
    var salt by remember { mutableStateOf(f(initial?.saltPer100g)) }
    fun num(s: String) = s.replace(',', '.').toFloatOrNull()
    val valid = name.isNotBlank() && (num(kcal) ?: -1f) >= 0f
    InlineDialog(
        title = if (initial == null) "Nuevo alimento" else "Editar alimento",
        onDismiss = onDismiss,
        content = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(brand, { brand = it }, label = { Text("Marca (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                NumberField("Ración habitual (g)", serving) { serving = it }
                Text("POR 100 G", color = TextMute, style = MaterialTheme.typography.labelMedium)
                NumberField("Calorías (kcal)", kcal) { kcal = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("Proteína", p, Modifier.weight(1f)) { p = it }
                    NumberField("Hidratos", c, Modifier.weight(1f)) { c = it }
                    NumberField("Grasa", fat, Modifier.weight(1f)) { fat = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("Fibra", fib, Modifier.weight(1f)) { fib = it }
                    NumberField("Azúcares", sug, Modifier.weight(1f)) { sug = it }
                    NumberField("Sal", salt, Modifier.weight(1f)) { salt = it }
                }
            }
        },
        confirm = {
            TextButton(enabled = valid, onClick = {
                val g = num(serving)?.takeIf { it > 0f } ?: 100f
                onSave(
                    CustomFoodEntity(
                        id = initial?.id ?: 0, name = name.trim(), brand = brand.trim(),
                        caloriesPer100g = num(kcal) ?: 0f, proteinPer100g = num(p) ?: 0f, carbsPer100g = num(c) ?: 0f, fatPer100g = num(fat) ?: 0f,
                        fiberPer100g = num(fib) ?: 0f, sugarPer100g = num(sug) ?: 0f, saltPer100g = num(salt) ?: 0f,
                        servingSizeGrams = g, servingDescription = "${g.roundToInt()} g", barcode = initial?.barcode,
                        createdAt = initial?.createdAt ?: System.currentTimeMillis(),
                    )
                )
            }) { Text("Guardar", color = if (valid) Ion else TextDim) }
        },
        dismiss = { TextButton(onClick = onDismiss) { Text("Cancelar", color = TextMute) } },
    )
}

@Composable
private fun NumberField(label: String, value: String, modifier: Modifier = Modifier.fillMaxWidth(), onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() || it == ',' || it == '.' }) },
        label = { Text(label, maxLines = 1) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}


/** Copiar lo apuntado en cualquier día (entero o un momento) al día que estás viendo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CopyFromDayDialog(target: java.time.LocalDate, onCopy: (java.time.LocalDate, String?) -> Unit, onDismiss: () -> Unit) {
    val zone = java.time.ZoneOffset.UTC
    val picker = rememberDatePickerState(
        initialSelectedDateMillis = target.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) =
                java.time.Instant.ofEpochMilli(utcTimeMillis).atZone(zone).toLocalDate().let { it != target && !it.isAfter(java.time.LocalDate.now()) }
        },
    )
    var meal by remember { mutableStateOf<String?>(null) }
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(enabled = picker.selectedDateMillis != null, onClick = {
                picker.selectedDateMillis?.let { onCopy(java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate(), meal) }
            }) { Text("Copiar", color = Ion) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = TextMute) } },
        colors = DatePickerDefaults.colors(containerColor = Panel),
    ) {
        Column {
            DatePicker(state = picker, showModeToggle = false, title = { Text("Copiar de…", color = TextMute, modifier = Modifier.padding(start = 24.dp, top = 16.dp)) },
                colors = DatePickerDefaults.colors(containerColor = Panel, selectedDayContainerColor = Ion, selectedDayContentColor = OnAccent, todayDateBorderColor = Ion))
            Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (listOf<String?>(null) + MealSectionType.entries.map { it.key }).forEach { k ->
                    FilterChip(selected = meal == k, onClick = { meal = k }, label = { Text(k?.let { MealSectionType.labelFor(it) } ?: "Todo el día") })
                }
            }
        }
    }
}
