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

// Estado y modelos de la pantalla Comida.

enum class MealSectionType(val key: String, val title: String, val iconEmoji: String) {
    DESAYUNO("DESAYUNO", "Desayuno", "☀️"),
    COMIDA("COMIDA", "Comida", "🍲"),
    MERIENDA("MERIENDA", "Merienda", "☕"),
    CENA("CENA", "Cena", "🌙"),
    SNACK("SNACK", "Snacks / Otros", "🍎");

    companion object {
        fun labelFor(key: String): String = entries.firstOrNull { it.key == key }?.title ?: "Comida"
    }
}

data class CalculatedIntake(
    val calories: Float,
    val protein: Float,
    val carbs: Float,
    val fat: Float,
    val bmr: Float = 0f,
    val tdee: Float = 0f
)

/** Aviso que se puede deshacer; `id` distingue avisos con el mismo texto. */
data class UndoInfo(val message: String, val id: Long = System.nanoTime())

/** Resumen de un día para la vista semanal de Comida. */
data class NutritionDay(val date: LocalDate, val kcal: Float, val protein: Float)

/** Un alimento en la cesta: qué es y cuántos gramos. */
data class BasketItem(val food: FoodCatalogItem, val grams: Float) {
    val kcal: Float get() = food.caloriesPer100g * grams / 100f
}

data class NutritionUiState(
    val selectedDate: LocalDate = com.lifedashboard.core.util.Today.date.value,
    val meals: List<MealEntryEntity> = emptyList(),
    val targetCalories: Float = 2200f,
    val targetProtein: Float = 140f,
    val targetCarbs: Float = 250f,
    val targetFat: Float = 70f,
    val activeBurnedCalories: Float = 0f,

    // Perfil y cálculo de ingesta
    val userWeightKg: Float = 75f,
    val userHeightCm: Int = 175,
    val userGoal: String = "PERDIDA_PESO", // "PERDIDA_PESO", "MANTENIMIENTO", "VOLUMEN"
    val showCalculatorDialog: Boolean = false,

    // Búsqueda de alimentos y supermercados
    val searchQuery: String = "",
    val selectedCategory: FoodSourceCategory = FoodSourceCategory.TODOS,
    val searchResults: List<FoodCatalogItem> = emptyList(),
    val isSearching: Boolean = false,

    // Análisis de foto con IA
    val stagedBitmap: Bitmap? = null,
    val stagedDescription: String = "",
    val activeMealType: String = "COMIDA",
    val isAiAnalyzing: Boolean = false,
    val aiResultItems: List<DetectedFoodItem>? = null,
    val aiErrorMessage: String? = null,
    val aiExplanation: String? = null,

    // Registro de comida por texto con IA (sin foto)
    val showTextAiDialog: Boolean = false,
    val textAiInput: String = "",
    val isTextAiAnalyzing: Boolean = false,
    val textAiResultItems: List<DetectedFoodItem>? = null,
    val textAiErrorMessage: String? = null,
    val textAiExplanation: String? = null,
    val textAiMealType: String = "COMIDA",

    // Coach Nutricional IA
    val nutritionAdvice: String? = null,
    val isAdviceLoading: Boolean = false,

    // Escáner de Códigos de Barras y QR
    val scannedFoodItem: FoodCatalogItem? = null,
    val scannedBarcode: String? = null,
    val isScanningBarcode: Boolean = false,
    val scannedUnknownBarcode: String? = null,

    // Estado de Clave Gemini y Prueba de Conexión
    val hasGeminiApiKey: Boolean = false,
    val geminiApiKey: String = "",
    val geminiModel: String = "gemini-3.8-flash",
    val isTestingApiKey: Boolean = false,
    val apiKeyTestMessage: String? = null,
    val apiKeyTestSuccess: Boolean? = null,

    // Biblioteca: favoritos, recientes y comidas guardadas
    val favorites: List<FoodCatalogItem> = emptyList(),
    val favoriteKeys: Set<String> = emptySet(),
    val recents: List<FoodCatalogItem> = emptyList(),
    val savedMeals: List<com.lifedashboard.data.local.entity.SavedMealEntity> = emptyList(),

    // Lectura de etiqueta nutricional
    val isReadingLabel: Boolean = false,
    val labelValues: com.lifedashboard.domain.food.LabelValues? = null,
    val labelMealType: String = "COMIDA",
    val libraryMessage: String? = null,

    // Comida (diseño nuevo)
    val recentEntries: List<MealEntryEntity> = emptyList(),
    val waterMl: Int = 0,
    val waterTargetMl: Int = 2500,
    val weekDays: List<NutritionDay> = emptyList(),
    /** Aviso con "Deshacer" tras borrar, duplicar o copiar. */
    val undo: UndoInfo? = null,
    // Recetas, alimentos propios, plan y compra
    val customFoods: List<com.lifedashboard.data.local.entity.CustomFoodEntity> = emptyList(),
    val recipes: List<com.lifedashboard.data.local.entity.RecipeEntity> = emptyList(),
    val planWeekStart: LocalDate = com.lifedashboard.core.util.Today.date.value.with(java.time.DayOfWeek.MONDAY),
    val planItems: List<com.lifedashboard.data.local.entity.PlanItemEntity> = emptyList(),
    val shopping: List<com.lifedashboard.data.local.entity.ShoppingItemEntity> = emptyList(),
    // "¿Qué como?"
    val ideasMealType: String? = null,
    val mealIdeas: List<com.lifedashboard.domain.food.MealIdea> = emptyList(),
    val aiIdeas: List<com.lifedashboard.data.remote.food.FoodAiService.AiMealIdea>? = null,
    val aiIdeasLoading: Boolean = false,
) {
    val fiberTarget: Float get() = com.lifedashboard.domain.food.Planning.fiberTarget(targetCalories)
    val sugarLimit: Float get() = com.lifedashboard.domain.food.Planning.sugarLimit(targetCalories)

    /** Lo planificado para el día elegido, por momento. */
    fun plannedFor(date: LocalDate): List<com.lifedashboard.data.local.entity.PlanItemEntity> {
        val ms = date.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        return planItems.filter { it.dateMillis == ms }
    }

    /** Lo que sueles comer en ese momento del día, por frecuencia (máx. 6). */
    fun suggestionsFor(mealType: String): List<FoodCatalogItem> = recentEntries
        .filter { it.mealType == mealType && it.grams > 0f && it.brand != "Manual" }
        .groupBy { "${it.name.trim().lowercase()}|${it.brand.trim().lowercase()}" }
        .entries.sortedByDescending { it.value.size }
        .take(6)
        .map { (_, list) ->
            val e = list.first()
            val f = 100f / e.grams
            FoodCatalogItem(
                id = "sug_${e.name}", name = e.name, brand = e.brand,
                caloriesPer100g = e.calories * f, proteinPer100g = e.protein * f,
                carbsPer100g = e.carbs * f, fatPer100g = e.fat * f,
                servingSizeGrams = e.grams, servingDescription = "${e.grams.toInt()} g",
                imageUrl = e.imageUrl, fiberPer100g = e.fiber * f, sugarPer100g = e.sugar * f, saltPer100g = e.salt * f
            )
        }

    val totalFiber: Float get() = meals.sumOf { it.fiber.toDouble() }.toFloat()
    val totalSugar: Float get() = meals.sumOf { it.sugar.toDouble() }.toFloat()
    val totalSalt: Float get() = meals.sumOf { it.salt.toDouble() }.toFloat()

    val totalCalories: Float get() = meals.sumOf { it.calories.toDouble() }.toFloat()
    val totalProtein: Float get() = meals.sumOf { it.protein.toDouble() }.toFloat()
    val totalCarbs: Float get() = meals.sumOf { it.carbs.toDouble() }.toFloat()
    val totalFat: Float get() = meals.sumOf { it.fat.toDouble() }.toFloat()

    val caloriesProgress: Float get() = if (targetCalories > 0) (totalCalories / targetCalories).coerceIn(0f, 1f) else 0f
    val proteinProgress: Float get() = if (targetProtein > 0) (totalProtein / targetProtein).coerceIn(0f, 1f) else 0f
    val carbsProgress: Float get() = if (targetCarbs > 0) (totalCarbs / targetCarbs).coerceIn(0f, 1f) else 0f
    val fatProgress: Float get() = if (targetFat > 0) (totalFat / targetFat).coerceIn(0f, 1f) else 0f

    val remainingCalories: Float get() = targetCalories - totalCalories

    fun mealsForType(type: String): List<MealEntryEntity> = meals.filter { it.mealType == type }
}
