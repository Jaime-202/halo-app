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
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

@HiltViewModel
class NutritionViewModel @Inject constructor(
    internal val repository: NutritionRepository,
    internal val userPreferences: UserPreferencesRepository,
    internal val weightDao: WeightDao,
    internal val healthDao: HealthDao,
    internal val foodLibraryDao: com.lifedashboard.data.local.dao.FoodLibraryDao,
    internal val waterIntakeDao: com.lifedashboard.data.local.dao.WaterIntakeDao,
    internal val mealDao: com.lifedashboard.data.local.dao.MealDao,
    internal val planningDao: com.lifedashboard.data.local.dao.PlanningDao,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context
) : ViewModel() {

    internal val _uiState = MutableStateFlow(NutritionUiState())
    val uiState: StateFlow<NutritionUiState> = _uiState.asStateFlow()

    internal var mealsJob: Job? = null
    internal var searchJob: Job? = null

    init {
        // Observar objetivos del usuario y perfil antropométrico
        userPreferences.userGoals
            .onEach { goals ->
                val normalizedGoal = when (goals.primaryGoal) {
                    "GRASA" -> "PERDIDA_PESO"
                    "MUSCULO" -> "VOLUMEN"
                    else -> "MANTENIMIENTO"
                }

                // Si las calorías objetivo están desactualizadas o por debajo de un mínimo realista (< 1200 kcal),
                // calcular automáticamente los valores óptimos basados en peso, altura y objetivo.
                if (goals.caloriesTarget < 1200f) {
                    val intake = calculateIntake(goals.weightKg, goals.heightCm, normalizedGoal)
                    userPreferences.updateCalorieAndMacroTargets(
                        calories = intake.calories,
                        protein = intake.protein,
                        carbs = intake.carbs,
                        fat = intake.fat
                    )
                }

                _uiState.update {
                    it.copy(
                        targetCalories = if (goals.caloriesTarget < 1200f) 1850f else goals.caloriesTarget,
                        targetProtein  = goals.proteinTargetGrams,
                        targetCarbs    = goals.carbsTargetGrams,
                        targetFat      = goals.fatTargetGrams,
                        userWeightKg   = goals.weightKg,
                        userHeightCm   = goals.heightCm,
                        userGoal       = normalizedGoal,
                        hasGeminiApiKey = goals.geminiApiKey.isNotBlank(),
                        geminiApiKey   = goals.geminiApiKey,
                        geminiModel    = goals.geminiModel
                    )
                }
            }
            .launchIn(viewModelScope)

        // Cargar peso más reciente registrado si existe
        viewModelScope.launch(Dispatchers.IO) {
            val latest = weightDao.getLatestWeight()
            if (latest != null && latest.weightKg > 0) {
                _uiState.update { it.copy(userWeightKg = latest.weightKg) }
            }
        }

        planningDao.observeCustomFoods().onEach { l -> _uiState.update { it.copy(customFoods = l) } }.launchIn(viewModelScope)
        planningDao.observeRecipes().onEach { l -> _uiState.update { it.copy(recipes = l) } }.launchIn(viewModelScope)
        planningDao.observeShopping().onEach { l -> _uiState.update { it.copy(shopping = l) } }.launchIn(viewModelScope)
        setPlanWeek(_uiState.value.planWeekStart)

        // Cargar comidas y gasto calórico de hoy
        observeMealsForDate(com.lifedashboard.core.util.Today.date.value)
        loadHealthDataForDate(com.lifedashboard.core.util.Today.date.value)
        // A medianoche, si estabas viendo "hoy", pasa al nuevo día (las comidas no van al anterior)
        viewModelScope.launch {
            var previous = com.lifedashboard.core.util.Today.date.value
            com.lifedashboard.core.util.Today.date.collect { day ->
                if (day != previous && _uiState.value.selectedDate == previous) selectDate(day)
                previous = day
            }
        }

        // Cargar catálogo inicial
        viewModelScope.launch {
            executeSearch("", FoodSourceCategory.TODOS)
        }

        // Solicitar consejo inicial del coach
        viewModelScope.launch {
            delay(400)
            requestNutritionAdvice()
        }
    }

    fun selectDate(date: LocalDate) {
        _uiState.update { it.copy(selectedDate = date) }
        observeDayExtras(date)
        observeMealsForDate(date)
        loadHealthDataForDate(date)
        viewModelScope.launch {
            delay(300)
            requestNutritionAdvice()
        }
    }

    internal fun observeMealsForDate(date: LocalDate) {
        mealsJob?.cancel()
        mealsJob = repository.observeMealsForDate(date)
            .onEach { list ->
                _uiState.update { it.copy(meals = list) }
            }
            .flowOn(Dispatchers.IO)
            .launchIn(viewModelScope)
    }

    internal fun loadHealthDataForDate(date: LocalDate) {
        viewModelScope.launch(Dispatchers.IO) {
            val zone = ZoneId.systemDefault()
            val millis = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val health = healthDao.getHealthForDay(millis)
            val burned = health?.activeCalories ?: 0f
            _uiState.update { it.copy(activeBurnedCalories = burned) }
        }
    }

    // ─── Búsqueda de Alimentos y Supermercados ────────────────────────────────

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(250) // debounce
            executeSearch(query, _uiState.value.selectedCategory)
        }
    }

    fun onCategorySelect(category: FoodSourceCategory) {
        _uiState.update { it.copy(selectedCategory = category) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            executeSearch(_uiState.value.searchQuery, category)
        }
    }

    internal suspend fun executeSearch(query: String, category: FoodSourceCategory) {
        _uiState.update { it.copy(isSearching = true) }
        // 1) Al instante: lo que ya está en el móvil (genéricos y catálogos)
        val own = ownMatches(query)
        val local = own + repository.searchFoods(query, category, includeRemote = false)
        _uiState.update { it.copy(searchResults = local, isSearching = query.trim().length >= 2 && local.size < 12) }
        // 2) Después: productos de supermercado de Open Food Facts
        if (query.trim().length >= 2 && local.size < 12) {
            val full = own + repository.searchFoods(query, category)
            _uiState.update { it.copy(searchResults = full, isSearching = false) }
        }
    }


    /** Tus recetas y alimentos propios que coinciden con la búsqueda (van primero). */
    internal fun ownMatches(query: String): List<FoodCatalogItem> {
        val q = query.trim().lowercase()
        if (q.length < 2) return emptyList()
        val st = _uiState.value
        return (st.recipes.map { with(com.lifedashboard.domain.food.Planning) { it.asFood() } } +
            st.customFoods.map { with(com.lifedashboard.domain.food.Planning) { it.asFood() } })
            .filter { it.name.lowercase().contains(q) }
    }

    internal var planJob: Job? = null
    // ─── Biblioteca: favoritos, recientes, comidas guardadas ──────────────────

    init {
        foodLibraryDao.observeFavorites()
            .onEach { list ->
                _uiState.update { st ->
                    st.copy(
                        favorites = list.map { it.toCatalogItem() },
                        favoriteKeys = list.map { it.key }.toSet()
                    )
                }
            }
            .launchIn(viewModelScope)

        foodLibraryDao.observeSavedMeals()
            .onEach { list -> _uiState.update { it.copy(savedMeals = list) } }
            .launchIn(viewModelScope)

        foodLibraryDao.observeRecentEntries()
            .onEach { entries ->
                val recents = entries
                    .filter { it.grams > 0f && it.brand != "Manual" }
                    .distinctBy { foodKey(it.name, it.brand) }
                    .take(15)
                    .map { it.toPer100CatalogItem() }
                _uiState.update { it.copy(recents = recents, recentEntries = entries) }
            }
            .launchIn(viewModelScope)
    }

    fun isFavorite(item: FoodCatalogItem): Boolean = foodKey(item.name, item.brand) in _uiState.value.favoriteKeys

    fun toggleFavorite(item: FoodCatalogItem) {
        viewModelScope.launch(Dispatchers.IO) {
            val key = foodKey(item.name, item.brand)
            if (key in _uiState.value.favoriteKeys) {
                foodLibraryDao.deleteFavorite(key)
            } else {
                foodLibraryDao.upsertFavorite(
                    com.lifedashboard.data.local.entity.FavoriteFoodEntity(
                        key = key,
                        name = item.name,
                        brand = item.brand,
                        caloriesPer100g = item.caloriesPer100g,
                        proteinPer100g = item.proteinPer100g,
                        carbsPer100g = item.carbsPer100g,
                        fatPer100g = item.fatPer100g,
                        fiberPer100g = item.fiberPer100g,
                        sugarPer100g = item.sugarPer100g,
                        saltPer100g = item.saltPer100g,
                        servingSizeGrams = item.servingSizeGrams,
                        servingDescription = item.servingDescription,
                        imageUrl = item.imageUrl,
                        barcode = item.barcode
                    )
                )
            }
        }
    }

    /** Guarda los alimentos de un momento del día como comida reutilizable. */
    fun saveMealGroup(mealType: String, name: String) {
        val items = _uiState.value.mealsForType(mealType)
        if (items.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val array = org.json.JSONArray()
            items.forEach { m ->
                array.put(
                    org.json.JSONObject()
                        .put("name", m.name).put("brand", m.brand).put("grams", m.grams.toDouble())
                        .put("calories", m.calories.toDouble()).put("protein", m.protein.toDouble())
                        .put("carbs", m.carbs.toDouble()).put("fat", m.fat.toDouble())
                        .put("fiber", m.fiber.toDouble()).put("sugar", m.sugar.toDouble())
                        .put("salt", m.salt.toDouble()).put("imageUrl", m.imageUrl ?: "")
                )
            }
            foodLibraryDao.insertSavedMeal(
                com.lifedashboard.data.local.entity.SavedMealEntity(
                    name = name.ifBlank { MealSectionType.labelFor(mealType) },
                    itemsJson = array.toString(),
                    totalCalories = items.sumOf { it.calories.toDouble() }.toFloat()
                )
            )
            _uiState.update { it.copy(libraryMessage = "Comida guardada") }
        }
    }

    /** Añade todos los alimentos de una comida guardada al día seleccionado. */
    /** Una comida guardada como cesta (totales pasados a valores por 100 g). */
    fun savedMealBasket(saved: com.lifedashboard.data.local.entity.SavedMealEntity): List<BasketItem> = try {
        val array = org.json.JSONArray(saved.itemsJson)
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            val g = o.optDouble("grams", 100.0).toFloat().coerceAtLeast(1f)
            val k = 100f / g
            BasketItem(FoodCatalogItem(
                id = "saved_${saved.id}_$i", name = o.optString("name"), brand = o.optString("brand"),
                caloriesPer100g = o.optDouble("calories", 0.0).toFloat() * k, proteinPer100g = o.optDouble("protein", 0.0).toFloat() * k,
                carbsPer100g = o.optDouble("carbs", 0.0).toFloat() * k, fatPer100g = o.optDouble("fat", 0.0).toFloat() * k,
                fiberPer100g = o.optDouble("fiber", 0.0).toFloat() * k, sugarPer100g = o.optDouble("sugar", 0.0).toFloat() * k,
                saltPer100g = o.optDouble("salt", 0.0).toFloat() * k, servingSizeGrams = g,
                imageUrl = o.optString("imageUrl").takeIf { it.isNotBlank() },
            ), g)
        }
    } catch (e: Exception) { emptyList() }

    fun addSavedMeal(saved: com.lifedashboard.data.local.entity.SavedMealEntity, mealType: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val dateMillis = _uiState.value.selectedDate.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val array = org.json.JSONArray(saved.itemsJson)
            val entries = (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                MealEntryEntity(
                    dateMillis = dateMillis,
                    mealType = mealType,
                    name = o.optString("name"),
                    brand = o.optString("brand"),
                    grams = o.optDouble("grams", 100.0).toFloat(),
                    calories = o.optDouble("calories", 0.0).toFloat(),
                    protein = o.optDouble("protein", 0.0).toFloat(),
                    carbs = o.optDouble("carbs", 0.0).toFloat(),
                    fat = o.optDouble("fat", 0.0).toFloat(),
                    fiber = o.optDouble("fiber", 0.0).toFloat(),
                    sugar = o.optDouble("sugar", 0.0).toFloat(),
                    salt = o.optDouble("salt", 0.0).toFloat(),
                    imageUrl = o.optString("imageUrl").takeIf { it.isNotBlank() }
                )
            }
            repository.insertMeals(entries)
            _uiState.update { it.copy(libraryMessage = "${saved.name} añadida") }
        }
    }

    fun deleteSavedMeal(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { foodLibraryDao.deleteSavedMeal(id) }
    }

    /** Copia todas las comidas del día anterior al día seleccionado. */
    fun copyPreviousDay() {
        viewModelScope.launch(Dispatchers.IO) {
            val zone = ZoneId.systemDefault()
            val target = _uiState.value.selectedDate
            val prev = target.minusDays(1)
            val prevStart = prev.atStartOfDay(zone).toInstant().toEpochMilli()
            val prevEnd = target.atStartOfDay(zone).toInstant().toEpochMilli() - 1
            val targetMillis = target.atStartOfDay(zone).toInstant().toEpochMilli()
            val source = foodLibraryDaoMealsBetween(prevStart, prevEnd)
            if (source.isEmpty()) {
                _uiState.update { it.copy(libraryMessage = "Ayer no hay comidas registradas") }
                return@launch
            }
            val now = System.currentTimeMillis()
            val ids = repository.insertMeals(source.map { it.copy(id = 0, dateMillis = targetMillis, createdAt = now) })
            offerUndo("${source.size} alimentos copiados de ayer") { ids.forEach { repository.deleteMeal(it) } }
        }
    }

    internal suspend fun foodLibraryDaoMealsBetween(start: Long, end: Long) =
        repository.mealsBetween(start, end)

    internal var undoAction: (suspend () -> Unit)? = null

    internal fun offerUndo(message: String, action: suspend () -> Unit) {
        undoAction = action
        _uiState.update { it.copy(undo = UndoInfo(message)) }
    }

    /** Deshace la última acción (borrar, duplicar, copiar o repetir). */
    fun undo() {
        val action = undoAction ?: return
        undoAction = null
        viewModelScope.launch(Dispatchers.IO) { action() }
        _uiState.update { it.copy(undo = null) }
    }

    fun consumeUndo() = _uiState.update { it.copy(undo = null) }

    fun consumeLibraryMessage() = _uiState.update { it.copy(libraryMessage = null) }

    // ─── Lectura de etiqueta nutricional ──────────────────────────────────────

    fun readNutritionLabel(bitmap: Bitmap, mealType: String) {
        _uiState.update { it.copy(isReadingLabel = true, labelMealType = mealType, labelValues = null) }
        val recognizer = com.google.mlkit.vision.text.TextRecognition.getClient(
            com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS
        )
        recognizer.process(com.google.mlkit.vision.common.InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { result ->
                val values = com.lifedashboard.domain.food.NutritionLabelParser.parse(result.text)
                _uiState.update {
                    it.copy(
                        isReadingLabel = false,
                        labelValues = values,
                        libraryMessage = if (values.foundCount == 0) "No se ha podido leer la etiqueta. Escribe los valores a mano." else null
                    )
                }
                recognizer.close()
            }
            .addOnFailureListener {
                _uiState.update {
                    it.copy(
                        isReadingLabel = false,
                        labelValues = com.lifedashboard.domain.food.LabelValues(),
                        libraryMessage = "No se ha podido leer la etiqueta. Escribe los valores a mano."
                    )
                }
                recognizer.close()
            }
    }

    fun dismissLabel() = _uiState.update { it.copy(labelValues = null, isReadingLabel = false) }

    /** Registra un producto leído de su etiqueta (valores por 100 g) y lo guarda en favoritos. */
    fun addFromLabel(item: FoodCatalogItem, grams: Float, saveAsFavorite: Boolean) {
        val mealType = _uiState.value.labelMealType
        addFoodFromCatalog(item, grams, mealType)
        if (saveAsFavorite && foodKey(item.name, item.brand) !in _uiState.value.favoriteKeys) toggleFavorite(item)
        dismissLabel()
    }

    internal fun com.lifedashboard.data.local.entity.FavoriteFoodEntity.toCatalogItem() = FoodCatalogItem(
        id = "fav_$key",
        name = name,
        brand = brand,
        caloriesPer100g = caloriesPer100g,
        proteinPer100g = proteinPer100g,
        carbsPer100g = carbsPer100g,
        fatPer100g = fatPer100g,
        servingSizeGrams = servingSizeGrams,
        servingDescription = servingDescription,
        barcode = barcode,
        imageUrl = imageUrl,
        fiberPer100g = fiberPer100g,
        sugarPer100g = sugarPer100g,
        saltPer100g = saltPer100g
    )

    internal fun MealEntryEntity.toPer100CatalogItem(): FoodCatalogItem {
        val f = if (grams > 0f) 100f / grams else 1f
        return FoodCatalogItem(
            id = "rec_${foodKey(name, brand)}",
            name = name,
            brand = brand,
            caloriesPer100g = calories * f,
            proteinPer100g = protein * f,
            carbsPer100g = carbs * f,
            fatPer100g = fat * f,
            servingSizeGrams = grams,
            servingDescription = "Última vez: ${grams.toInt()} g",
            imageUrl = imageUrl,
            fiberPer100g = fiber * f,
            sugarPer100g = sugar * f,
            saltPer100g = salt * f
        )
    }

    companion object {
        fun foodKey(name: String, brand: String): String =
            "${name.trim().lowercase()}|${brand.trim().lowercase()}"
    }

    // ─── Comida: cesta, duplicar, repetir, agua y semana ──────────────────────

    /** Añade varios alimentos de golpe al momento indicado. */
    fun addBasket(items: List<BasketItem>, mealType: String) {
        items.forEach { addFoodFromCatalog(it.food, it.grams, mealType) }
        if (items.isNotEmpty()) _uiState.update { it.copy(libraryMessage = if (items.size == 1) "Añadido" else "${items.size} alimentos añadidos") }
    }

    fun duplicateMeal(meal: MealEntryEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val id = repository.insertMeal(meal.copy(id = 0, createdAt = System.currentTimeMillis()))
            offerUndo("${meal.name} duplicado") { repository.deleteMeal(id) }
        }
    }

    /** Repite lo que comiste ayer en ese mismo momento del día. */
    /** Busca un producto por código (catálogo, productos guardados u Open Food Facts). */
    suspend fun findByBarcode(code: String): FoodCatalogItem? = withContext(Dispatchers.IO) { repository.findFoodByBarcode(code) }

    /** Copia lo apuntado en [from] (todo el día o un momento) al día que estás viendo. */
    fun copyFromDate(from: LocalDate, mealType: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            val zone = ZoneId.systemDefault()
            val start = from.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = from.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
            val src = repository.mealsBetween(start, end).filter { mealType == null || it.mealType == mealType }
            val fmt = java.time.format.DateTimeFormatter.ofPattern("EEEE d", java.util.Locale("es", "ES"))
            if (src.isEmpty()) {
                _uiState.update { it.copy(libraryMessage = "El ${from.format(fmt)} no hay nada apuntado" + (mealType?.let { t -> " en ${MealSectionType.labelFor(t).lowercase()}" } ?: "")) }
                return@launch
            }
            val day = _uiState.value.selectedDate.atStartOfDay(zone).toInstant().toEpochMilli()
            val now = System.currentTimeMillis()
            val ids = repository.insertMeals(src.map { it.copy(id = 0, dateMillis = day, createdAt = now) })
            offerUndo("${src.size} ${if (src.size == 1) "alimento copiado" else "alimentos copiados"} del ${from.format(fmt)}") { ids.forEach { repository.deleteMeal(it) } }
        }
    }

    /**
     * Guarda la foto del plato (reducida) en la app y devuelve su dirección, para que las
     * comidas registradas por foto la muestren en el historial.
     */
    fun saveMealPhoto(bitmap: android.graphics.Bitmap): String? = try {
        val dir = java.io.File(context.filesDir, "meal_photos").apply { mkdirs() }
        val scale = 900f / maxOf(bitmap.width, bitmap.height)
        val bmp = if (scale < 1f) android.graphics.Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true) else bitmap
        val f = java.io.File(dir, "plato-${System.currentTimeMillis()}.jpg")
        f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
        android.net.Uri.fromFile(f).toString()
    } catch (e: Exception) { null }

    fun repeatYesterday(mealType: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val zone = ZoneId.systemDefault()
            val target = _uiState.value.selectedDate
            val start = target.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val end = target.atStartOfDay(zone).toInstant().toEpochMilli() - 1
            val src = repository.mealsBetween(start, end).filter { it.mealType == mealType }
            if (src.isEmpty()) {
                _uiState.update { it.copy(libraryMessage = "Ayer no apuntaste ${MealSectionType.labelFor(mealType).lowercase()}") }
                return@launch
            }
            val day = target.atStartOfDay(zone).toInstant().toEpochMilli()
            val now = System.currentTimeMillis()
            val ids = repository.insertMeals(src.map { it.copy(id = 0, dateMillis = day, createdAt = now) })
            offerUndo("${MealSectionType.labelFor(mealType)} de ayer repetido") { ids.forEach { repository.deleteMeal(it) } }
        }
    }

    fun addWater(ml: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            com.lifedashboard.core.water.WaterLogger.add(context, ml, _uiState.value.selectedDate)
        }
    }

    internal var waterJob: kotlinx.coroutines.Job? = null
    internal var weekJob: kotlinx.coroutines.Job? = null

    /** Agua del día y resumen de los 7 días que terminan en el día elegido. */
    internal fun observeDayExtras(date: LocalDate) {
        val zone = ZoneId.systemDefault()
        val day = date.atStartOfDay(zone).toInstant().toEpochMilli()
        waterJob?.cancel()
        waterJob = waterIntakeDao.getTotalForDay(day)
            .onEach { ml -> _uiState.update { it.copy(waterMl = ml ?: 0) } }
            .launchIn(viewModelScope)
        weekJob?.cancel()
        val from = date.minusDays(6)
        weekJob = mealDao.observeMealsForDay(from.atStartOfDay(zone).toInstant().toEpochMilli(), date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1)
            .onEach { meals ->
                val byDay = meals.groupBy { java.time.Instant.ofEpochMilli(it.dateMillis).atZone(zone).toLocalDate() }
                val days = (0..6).map { i ->
                    val d = from.plusDays(i.toLong())
                    val l = byDay[d].orEmpty()
                    NutritionDay(d, l.sumOf { it.calories.toDouble() }.toFloat(), l.sumOf { it.protein.toDouble() }.toFloat())
                }
                _uiState.update { it.copy(weekDays = days) }
            }
            .launchIn(viewModelScope)
    }

    init {
        viewModelScope.launch {
            userPreferences.userGoals.collect { g -> _uiState.update { it.copy(waterTargetMl = g.waterTargetMl) } }
        }
        observeDayExtras(com.lifedashboard.core.util.Today.date.value)
    }

    fun deleteMeal(mealId: Long) {
        val removed = _uiState.value.meals.firstOrNull { it.id == mealId }
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteMeal(mealId)
            if (removed != null) offerUndo("${removed.name} borrado") { repository.insertMeal(removed) }
            delay(200)
            requestNutritionAdvice()
        }
    }

    fun updateMealGrams(meal: MealEntryEntity, newGrams: Float) {
        if (meal.grams <= 0f || newGrams <= 0f) return
        val ratio = newGrams / meal.grams
        val updated = meal.copy(
            grams = newGrams,
            calories = (meal.calories * ratio).coerceAtLeast(0f),
            protein = (meal.protein * ratio).coerceAtLeast(0f),
            carbs = (meal.carbs * ratio).coerceAtLeast(0f),
            fat = (meal.fat * ratio).coerceAtLeast(0f),
            fiber = (meal.fiber * ratio).coerceAtLeast(0f),
            sugar = (meal.sugar * ratio).coerceAtLeast(0f),
            salt = (meal.salt * ratio).coerceAtLeast(0f)
        )
        viewModelScope.launch(Dispatchers.IO) {
            repository.insertMeal(updated)
            delay(200)
            requestNutritionAdvice()
        }
    }

    fun addQuickMeal(
        name: String,
        calories: Float,
        protein: Float,
        carbs: Float,
        fat: Float,
        mealType: String
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val date = _uiState.value.selectedDate
            val zone = ZoneId.systemDefault()
            val dateMillis = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val cleanName = name.ifBlank { "Comida rápida" }

            var safeCalories = calories.coerceAtLeast(0f)
            var safeP = protein.coerceAtLeast(0f)
            var safeC = carbs.coerceAtLeast(0f)
            var safeF = fat.coerceAtLeast(0f)

            if (safeCalories <= 0f && (safeP > 0f || safeC > 0f || safeF > 0f)) {
                safeCalories = (safeP * 4f) + (safeC * 4f) + (safeF * 9f)
            }
            if (safeCalories <= 0f && !cleanName.contains("agua", ignoreCase = true)) {
                val inf = FoodCatalogService.inferMacrosIfZero(cleanName, 0f, safeP, safeC, safeF)
                safeCalories = inf.calories
                if (safeP <= 0f) safeP = inf.protein
                if (safeC <= 0f) safeC = inf.carbs
                if (safeF <= 0f) safeF = inf.fat
            }

            val entry = MealEntryEntity(
                dateMillis = dateMillis,
                mealType = mealType,
                name = cleanName,
                brand = "Manual",
                grams = 100f,
                calories = safeCalories,
                protein = safeP,
                carbs = safeC,
                fat = safeF,
                imageUrl = RealFoodImageResolver.resolve(cleanName, "Manual")
            )
            repository.insertMeal(entry)
            delay(200)
            requestNutritionAdvice()
        }
    }

    fun updateCustomTargets(calories: Float, protein: Float, carbs: Float, fat: Float) {
        viewModelScope.launch {
            userPreferences.updateCalorieAndMacroTargets(
                calories = calories.coerceAtLeast(500f),
                protein = protein.coerceAtLeast(0f),
                carbs = carbs.coerceAtLeast(0f),
                fat = fat.coerceAtLeast(0f)
            )
            com.lifedashboard.core.worker.WidgetUpdateWorker.updateAllWidgets(context)
            _uiState.update {
                it.copy(
                    targetCalories = calories.coerceAtLeast(500f),
                    targetProtein = protein.coerceAtLeast(0f),
                    targetCarbs = carbs.coerceAtLeast(0f),
                    targetFat = fat.coerceAtLeast(0f)
                )
            }
            delay(200)
            requestNutritionAdvice()
        }
    }

    // ─── Cálculo y Ajuste de Ingesta Calórica Basada en Peso y Altura ─────────

    fun setCalculatorDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showCalculatorDialog = visible) }
    }

    /** Últimos datos de perfil (sexo, edad, actividad) para la calculadora. */
    internal var energyGoals = com.lifedashboard.data.repository.UserGoals()

    init {
        viewModelScope.launch { userPreferences.userGoals.collect { energyGoals = it } }
    }

    fun calculateIntake(weightKg: Float, heightCm: Int, goal: String): CalculatedIntake {
        val weightGoal = when (goal) {
            "PERDIDA_PESO", "GRASA" -> com.lifedashboard.domain.energy.WeightGoal.PERDER_RAPIDO
            "VOLUMEN", "MUSCULO" -> com.lifedashboard.domain.energy.WeightGoal.GANAR
            else -> com.lifedashboard.domain.energy.WeightGoal.MANTENER
        }
        val profile = com.lifedashboard.domain.energy.EnergyProfile(
            sex = com.lifedashboard.domain.energy.Sex.from(energyGoals.sex),
            ageYears = energyGoals.ageYears,
            heightCm = heightCm,
            weightKg = weightKg,
            activity = com.lifedashboard.domain.energy.ActivityLevel.from(energyGoals.activityLevel),
            goal = weightGoal,
        )
        val t = com.lifedashboard.domain.energy.EnergyCalculator.targets(
            profile, energyGoals.adaptiveTdeeKcal.takeIf { it > 0f }
        )
        val targetCalories = t.caloriesKcal
        val protein = t.proteinG
        val fat = t.fatG
        val carbs = t.carbsG
        val bmr = t.bmrKcal
        val tdee = t.tdeeKcal

        return CalculatedIntake(
            calories = targetCalories,
            protein = protein,
            carbs = carbs,
            fat = fat,
            bmr = bmr,
            tdee = tdee
        )
    }

    fun recalculateFromProfile() {
        viewModelScope.launch {
            val goals = userPreferences.userGoals.first()
            val normalizedGoal = when (goals.primaryGoal) {
                "GRASA" -> "PERDIDA_PESO"
                "MUSCULO" -> "VOLUMEN"
                else -> "MANTENIMIENTO"
            }
            val intake = calculateIntake(goals.weightKg, goals.heightCm, normalizedGoal)
            applyCalculatedIntake(intake, goals.weightKg, goals.heightCm, normalizedGoal)
        }
    }

    fun applyCalculatedIntake(intake: CalculatedIntake, weightKg: Float, heightCm: Int, goal: String) {
        viewModelScope.launch {
            userPreferences.updateCalorieAndMacroTargets(
                calories = intake.calories,
                protein = intake.protein,
                carbs = intake.carbs,
                fat = intake.fat
            )
            val currentFitnessLevel = userPreferences.userGoals.first().fitnessLevel
            userPreferences.updateFitnessProfile(
                level = currentFitnessLevel,
                goal = goal,
                weight = weightKg,
                height = heightCm
            )
            com.lifedashboard.core.worker.WidgetUpdateWorker.updateAllWidgets(context)
            _uiState.update {
                it.copy(
                    targetCalories = intake.calories,
                    targetProtein = intake.protein,
                    targetCarbs = intake.carbs,
                    targetFat = intake.fat,
                    userWeightKg = weightKg,
                    userHeightCm = heightCm,
                    userGoal = goal,
                    showCalculatorDialog = false
                )
            }
            delay(200)
            requestNutritionAdvice()
        }
    }

    // ─── Asesor / Coach Nutricional ──────────────────────────────────────────

    internal var adviceJob: kotlinx.coroutines.Job? = null

    fun requestNutritionAdvice(force: Boolean = false) {
        adviceJob?.cancel()
        adviceJob = viewModelScope.launch {
            try {
                val state = _uiState.value
                val advice = repository.getNutritionAdvice(
                    consumedCalories = state.totalCalories,
                    targetCalories = state.targetCalories,
                    burnedCalories = state.activeBurnedCalories,
                    protein = state.totalProtein,
                    targetProtein = state.targetProtein,
                    carbs = state.totalCarbs,
                    targetCarbs = state.targetCarbs,
                    fat = state.totalFat,
                    targetFat = state.targetFat,
                    goal = state.userGoal
                )
                _uiState.update { it.copy(nutritionAdvice = advice, isAdviceLoading = false) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isAdviceLoading = false) }
            }
        }
    }

    // ─── Gestión de Clave Gemini y Prueba de Conexión ─────────────────────────

    fun updateGeminiApiKey(apiKey: String) {
        viewModelScope.launch {
            userPreferences.updateGeminiApiKey(apiKey.trim())
            delay(200)
            requestNutritionAdvice()
        }
    }

    fun updateGeminiModel(model: String) {
        viewModelScope.launch {
            userPreferences.updateGeminiModel(model.trim())
        }
    }

    suspend fun testApiKey(key: String, preferredModel: String? = null): Result<String> {
        return repository.testApiKeyConnection(key, preferredModel ?: _uiState.value.geminiModel)
    }

    fun testApiKeyConnection(key: String, onComplete: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingApiKey = true, apiKeyTestMessage = null, apiKeyTestSuccess = null) }
            val result = repository.testApiKeyConnection(key, _uiState.value.geminiModel)
            if (result.isSuccess) {
                val msg = result.getOrNull() ?: "Conexión exitosa"
                _uiState.update { it.copy(isTestingApiKey = false, apiKeyTestMessage = msg, apiKeyTestSuccess = true) }
                onComplete(true, msg)
            } else {
                val err = result.exceptionOrNull()?.message ?: "Error al conectar con Gemini"
                _uiState.update { it.copy(isTestingApiKey = false, apiKeyTestMessage = err, apiKeyTestSuccess = false) }
                onComplete(false, err)
            }
        }
    }
}
