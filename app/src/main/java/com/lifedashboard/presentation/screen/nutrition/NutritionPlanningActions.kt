package com.lifedashboard.presentation.screen.nutrition

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifedashboard.data.local.dao.HealthDao
import com.lifedashboard.data.local.dao.WeightDao
import com.lifedashboard.data.local.entity.MealEntryEntity
import com.lifedashboard.data.remote.food.DetectedFoodItem
import com.lifedashboard.data.remote.food.FoodAiResult
import com.lifedashboard.data.remote.food.FoodCatalogItem
import com.lifedashboard.data.remote.food.FoodCatalogService
import com.lifedashboard.data.remote.food.FoodSourceCategory
import com.lifedashboard.data.remote.food.RealFoodImageResolver
import com.lifedashboard.data.repository.NutritionRepository
import com.lifedashboard.data.repository.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

// Comida: ideas, recetas, alimentos propios, plan de la semana y lista de la compra.

// ─── "¿Qué como?" ────────────────────────────────────────────────────────

/** Ideas sin IA con lo que ya comes, para las calorías y proteína que te quedan. */
fun NutritionViewModel.openIdeas(mealType: String) {
    val st = _uiState.value
    val own = st.recipes.map { with(com.lifedashboard.domain.food.Planning) { it.asFood() } } +
        st.customFoods.map { with(com.lifedashboard.domain.food.Planning) { it.asFood() } }
    val candidates = st.suggestionsFor(mealType) + own + st.favorites + st.recents
    val ideas = com.lifedashboard.domain.food.MealIdeas.suggest(st.targetCalories - st.totalCalories, st.targetProtein - st.totalProtein, candidates)
    _uiState.update { it.copy(ideasMealType = mealType, mealIdeas = ideas, aiIdeas = null, aiIdeasLoading = false) }
}

fun NutritionViewModel.closeIdeas() { _uiState.update { it.copy(ideasMealType = null, aiIdeas = null, aiIdeasLoading = false) } }

fun NutritionViewModel.requestAiIdeas() {
    val st = _uiState.value
    val type = st.ideasMealType ?: return
    _uiState.update { it.copy(aiIdeasLoading = true) }
    viewModelScope.launch {
        val usual = (st.suggestionsFor(type) + st.favorites + st.recents).map { it.name }.distinct()
        val ideas = repository.suggestMealIdeas((st.targetCalories - st.totalCalories).toInt(), (st.targetProtein - st.totalProtein).toInt().coerceAtLeast(0),
            MealSectionType.labelFor(type), usual)
        _uiState.update {
            it.copy(aiIdeas = ideas ?: emptyList(), aiIdeasLoading = false,
                libraryMessage = if (ideas == null) "Gemini no ha respondido. Revisa tu clave o inténtalo luego." else it.libraryMessage)
        }
    }
}

/** Una idea de Gemini pasa a "Describir" para calcularla y revisarla en la cesta. */
fun NutritionViewModel.useAiIdea(idea: com.lifedashboard.data.remote.food.FoodAiService.AiMealIdea) {
    val type = _uiState.value.ideasMealType ?: "COMIDA"
    closeIdeas()
    openTextAiDialog(type)
    onTextAiInputChange("${idea.name}: ${idea.description}")
    analyzeTextAiMeal()
}

// ─── Recetas y alimentos propios ─────────────────────────────────────────

fun NutritionViewModel.saveRecipe(name: String, servings: Int, items: List<BasketItem>, id: Long = 0) {
    viewModelScope.launch(Dispatchers.IO) {
        planningDao.upsertRecipe(com.lifedashboard.domain.food.Planning.recipe(name, servings,
            items.map { com.lifedashboard.domain.food.Ingredient(it.food, it.grams) }, id))
        _uiState.update { it.copy(libraryMessage = "Receta \"${name.trim()}\" guardada") }
    }
}

fun NutritionViewModel.deleteRecipe(r: com.lifedashboard.data.local.entity.RecipeEntity) {
    viewModelScope.launch(Dispatchers.IO) {
        planningDao.deleteRecipe(r.id)
        offerUndo("Receta borrada") { planningDao.upsertRecipe(r) }
    }
}

/** Ingredientes de una receta como cesta (para editarla). */
fun NutritionViewModel.recipeBasket(r: com.lifedashboard.data.local.entity.RecipeEntity): List<BasketItem> =
    com.lifedashboard.domain.food.Planning.ingredientsFromJson(r.ingredientsJson).map { BasketItem(it.food, it.grams) }

fun NutritionViewModel.saveCustomFood(food: com.lifedashboard.data.local.entity.CustomFoodEntity) {
    viewModelScope.launch(Dispatchers.IO) {
        planningDao.upsertCustomFood(food)
        _uiState.update { it.copy(libraryMessage = "\"${food.name}\" guardado en tus alimentos") }
    }
}

fun NutritionViewModel.deleteCustomFood(f: com.lifedashboard.data.local.entity.CustomFoodEntity) {
    viewModelScope.launch(Dispatchers.IO) {
        planningDao.deleteCustomFood(f.id)
        offerUndo("Alimento borrado") { planningDao.upsertCustomFood(f) }
    }
}

// ─── Plan de la semana ───────────────────────────────────────────────────


fun NutritionViewModel.setPlanWeek(monday: LocalDate) {
    _uiState.update { it.copy(planWeekStart = monday) }
    val zone = ZoneId.systemDefault()
    val start = monday.atStartOfDay(zone).toInstant().toEpochMilli()
    val end = monday.plusDays(7).atStartOfDay(zone).toInstant().toEpochMilli() - 1
    planJob?.cancel()
    planJob = planningDao.observePlan(start, end).onEach { l -> _uiState.update { it.copy(planItems = l) } }.launchIn(viewModelScope)
}

fun NutritionViewModel.addToPlan(items: List<BasketItem>, mealType: String, date: LocalDate) {
    viewModelScope.launch(Dispatchers.IO) {
        val ms = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val list = items.map { b ->
            val recipe = com.lifedashboard.domain.food.Planning.recipeId(b.food)?.let { planningDao.recipe(it) }
            com.lifedashboard.domain.food.Planning.planItem(b.food, b.grams, ms, mealType, recipe)
        }
        planningDao.insertPlanItems(list)
        _uiState.update { it.copy(libraryMessage = "Añadido al plan del ${date.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d", java.util.Locale("es", "ES")))}") }
    }
}

fun NutritionViewModel.deletePlanItem(item: com.lifedashboard.data.local.entity.PlanItemEntity) {
    viewModelScope.launch(Dispatchers.IO) {
        planningDao.deletePlanItem(item.id)
        offerUndo("${item.name} quitado del plan") { planningDao.insertPlanItems(listOf(item.copy(id = 0))) }
    }
}

/** Pasa lo planificado al diario de ese día y lo quita del plan. */
fun NutritionViewModel.logPlanned(items: List<com.lifedashboard.data.local.entity.PlanItemEntity>) {
    if (items.isEmpty()) return
    viewModelScope.launch(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val ids = repository.insertMeals(items.map { p ->
            MealEntryEntity(dateMillis = p.dateMillis, mealType = p.mealType, name = p.name, brand = p.brand, grams = p.grams,
                calories = p.calories, protein = p.protein, carbs = p.carbs, fat = p.fat, imageUrl = p.imageUrl,
                fiber = p.fiber, sugar = p.sugar, salt = p.salt, createdAt = now)
        })
        planningDao.deletePlanItems(items.map { it.id })
        offerUndo(if (items.size == 1) "${items[0].name} registrado" else "${items.size} alimentos registrados") {
            ids.forEach { repository.deleteMeal(it) }
            planningDao.insertPlanItems(items.map { it.copy(id = 0) })
        }
    }
}

/** Copia el plan de esta semana a la siguiente. */
fun NutritionViewModel.copyPlanToNextWeek() {
    viewModelScope.launch(Dispatchers.IO) {
        val src = _uiState.value.planItems
        if (src.isEmpty()) return@launch
        // Se recalcula cada fecha (los cambios de hora no descuadran el día)
        val zone = ZoneId.systemDefault()
        planningDao.insertPlanItems(src.map {
            val d = java.time.Instant.ofEpochMilli(it.dateMillis).atZone(zone).toLocalDate().plusWeeks(1)
            it.copy(id = 0, dateMillis = d.atStartOfDay(zone).toInstant().toEpochMilli(), createdAt = System.currentTimeMillis())
        })
        _uiState.update { it.copy(libraryMessage = "Plan copiado a la semana siguiente") }
    }
}

// ─── Lista de la compra ──────────────────────────────────────────────────

/** Rehace la lista con lo planificado de la semana visible; conserva lo añadido a mano y lo ya tachado. */
fun NutritionViewModel.generateShopping() {
    viewModelScope.launch(Dispatchers.IO) {
        val checked = planningDao.shoppingItems().filter { it.checked && !it.manual }.map { it.name.lowercase() }.toSet()
        planningDao.deleteGeneratedShopping()
        val lines = com.lifedashboard.domain.food.Planning.shoppingFrom(_uiState.value.planItems)
        planningDao.insertShopping(lines.map {
            com.lifedashboard.data.local.entity.ShoppingItemEntity(name = it.name, detail = it.detail, grams = it.grams, checked = it.name.lowercase() in checked)
        })
        _uiState.update { it.copy(libraryMessage = if (lines.isEmpty()) "No hay nada planificado esta semana" else "Lista creada con ${lines.size} productos") }
    }
}

fun NutritionViewModel.addShoppingItem(name: String) {
    if (name.isBlank()) return
    viewModelScope.launch(Dispatchers.IO) {
        planningDao.insertShopping(listOf(com.lifedashboard.data.local.entity.ShoppingItemEntity(name = name.trim(), manual = true)))
    }
}

fun NutritionViewModel.toggleShopping(item: com.lifedashboard.data.local.entity.ShoppingItemEntity) {
    viewModelScope.launch(Dispatchers.IO) { planningDao.setChecked(item.id, !item.checked) }
}

fun NutritionViewModel.deleteShopping(item: com.lifedashboard.data.local.entity.ShoppingItemEntity) {
    viewModelScope.launch(Dispatchers.IO) { planningDao.deleteShopping(item.id) }
}

fun NutritionViewModel.clearCheckedShopping() {
    viewModelScope.launch(Dispatchers.IO) { planningDao.deleteCheckedShopping() }
}

fun NutritionViewModel.onBarcodeDetected(rawCode: String, mealType: String) {
    viewModelScope.launch {
        _uiState.update { it.copy(isScanningBarcode = true, activeMealType = mealType) }
        val item = repository.findFoodByBarcode(rawCode)
        if (item != null) {
            _uiState.update {
                it.copy(
                    isScanningBarcode = false,
                    scannedFoodItem = item,
                    scannedBarcode = rawCode,
                    scannedUnknownBarcode = null
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    isScanningBarcode = false,
                    scannedFoodItem = null,
                    scannedBarcode = rawCode,
                    scannedUnknownBarcode = rawCode
                )
            }
        }
    }
}

fun NutritionViewModel.dismissScannedItem() {
    _uiState.update { it.copy(scannedFoodItem = null, scannedUnknownBarcode = null, isScanningBarcode = false) }
}

fun NutritionViewModel.addFoodFromCatalog(
    item: FoodCatalogItem,
    grams: Float,
    mealType: String
) {
    viewModelScope.launch(Dispatchers.IO) {
        val factor = grams / 100f
        val date = _uiState.value.selectedDate
        val zone = ZoneId.systemDefault()
        val dateMillis = date.atStartOfDay(zone).toInstant().toEpochMilli()

        var calories = item.caloriesPer100g * factor
        var protein = item.proteinPer100g * factor
        var carbs = item.carbsPer100g * factor
        var fat = item.fatPer100g * factor

        if (calories <= 0f && (protein > 0f || carbs > 0f || fat > 0f)) {
            calories = (protein * 4f) + (carbs * 4f) + (fat * 9f)
        }
        if (calories <= 0f && !item.name.contains("agua", ignoreCase = true)) {
            val inf = FoodCatalogService.inferMacrosIfZero(item.name, 0f, protein, carbs, fat)
            calories = inf.calories * factor
            if (protein <= 0f) protein = inf.protein * factor
            if (carbs <= 0f) carbs = inf.carbs * factor
            if (fat <= 0f) fat = inf.fat * factor
        }

        val entry = MealEntryEntity(
            dateMillis = dateMillis,
            mealType = mealType,
            name = item.name,
            brand = item.brand,
            grams = grams,
            calories = calories,
            protein = protein,
            carbs = carbs,
            fat = fat,
            imageUrl = RealFoodImageResolver.resolve(item.name, item.brand, item.imageUrl),
            fiber = item.fiberPer100g * factor,
            sugar = item.sugarPer100g * factor,
            salt = item.saltPer100g * factor
        )
        repository.insertMeal(entry)
        delay(200)
        requestNutritionAdvice()
    }
}
