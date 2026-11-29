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

// Comida: análisis de foto y de texto con IA.

// ─── Análisis de Foto con Gemini AI ───────────────────────────────────────

fun NutritionViewModel.setStagedPhoto(bitmap: Bitmap, mealType: String) {
    _uiState.update {
        it.copy(
            stagedBitmap = bitmap,
            stagedDescription = "",
            activeMealType = mealType,
            aiResultItems = null,
            aiErrorMessage = null,
            aiExplanation = null
        )
    }
}

fun NutritionViewModel.onStagedDescriptionChange(desc: String) {
    _uiState.update { it.copy(stagedDescription = desc) }
}

fun NutritionViewModel.clearStagedPhoto() {
    _uiState.update {
        it.copy(
            stagedBitmap = null,
            stagedDescription = "",
            aiResultItems = null,
            aiErrorMessage = null,
            aiExplanation = null,
            isAiAnalyzing = false
        )
    }
}

fun NutritionViewModel.analyzeStagedPhoto() {
    val bitmap = _uiState.value.stagedBitmap ?: return
    val desc = _uiState.value.stagedDescription
    val targetMeal = _uiState.value.activeMealType
    val existingItemsForMeal = _uiState.value.meals
        .filter { it.mealType.equals(targetMeal, ignoreCase = true) }
        .map { "${it.name} (${it.grams.toInt()}g)" }

    _uiState.update { it.copy(isAiAnalyzing = true, aiErrorMessage = null) }

    viewModelScope.launch {
        when (val result = repository.analyzeFoodPhoto(bitmap, desc, targetMeal, existingItemsForMeal)) {
            is FoodAiResult.Success -> {
                _uiState.update {
                    it.copy(
                        isAiAnalyzing = false,
                        aiResultItems = result.items,
                        aiExplanation = result.explanation
                    )
                }
            }
            is FoodAiResult.Error -> {
                _uiState.update {
                    it.copy(
                        isAiAnalyzing = false,
                        aiErrorMessage = result.message
                    )
                }
            }
        }
    }
}

fun NutritionViewModel.updateAiResultItem(index: Int, item: DetectedFoodItem) {
    val current = _uiState.value.aiResultItems?.toMutableList() ?: return
    if (index in current.indices) {
        current[index] = item
        _uiState.update { it.copy(aiResultItems = current) }
    }
}

fun NutritionViewModel.removeAiResultItem(index: Int) {
    val current = _uiState.value.aiResultItems?.toMutableList() ?: return
    if (index in current.indices) {
        current.removeAt(index)
        _uiState.update { it.copy(aiResultItems = current) }
    }
}

/** Convierte lo detectado por la IA en elementos de la cesta para revisarlos antes de guardar. */
fun NutritionViewModel.aiItemsToBasket(items: List<DetectedFoodItem>): List<BasketItem> = items.map { item ->
    val brand = if (!item.isGeneric && item.brand.isNotBlank() && !item.brand.equals("genérico", true) && !item.brand.equals("casero", true)) item.brand else "Genérico"
    var kcal = item.calories; var p = item.protein; var c = item.carbs; var f = item.fat
    if (kcal <= 0f && (p > 0f || c > 0f || f > 0f)) kcal = p * 4f + c * 4f + f * 9f
    val grams = item.grams.takeIf { it > 0f } ?: 100f
    if (kcal <= 0f && !item.name.contains("agua", true)) {
        val factor = grams / 100f
        val inf = FoodCatalogService.inferMacrosIfZero(item.name, 0f, p, c, f)
        kcal = inf.calories * factor
        if (p <= 0f) p = inf.protein * factor
        if (c <= 0f) c = inf.carbs * factor
        if (f <= 0f) f = inf.fat * factor
    }
    val per = 100f / grams
    BasketItem(
        FoodCatalogItem(
            id = "ai_${item.name.hashCode()}_${System.nanoTime()}",
            name = item.name, brand = brand,
            caloriesPer100g = kcal * per, proteinPer100g = p * per, carbsPer100g = c * per, fatPer100g = f * per,
            servingSizeGrams = grams, servingDescription = "${grams.toInt()} g",
            imageUrl = RealFoodImageResolver.resolve(item.name, brand), isGeneric = brand == "Genérico",
        ),
        grams,
    )
}

fun NutritionViewModel.confirmAiItems(items: List<DetectedFoodItem>, mealType: String) {
    viewModelScope.launch(Dispatchers.IO) {
        val date = _uiState.value.selectedDate
        val zone = ZoneId.systemDefault()
        val dateMillis = date.atStartOfDay(zone).toInstant().toEpochMilli()

        val entities = items.map { item ->
            val finalBrand = if (!item.isGeneric && item.brand.isNotBlank() && !item.brand.equals("genérico", ignoreCase = true) && !item.brand.equals("casero", ignoreCase = true)) {
                item.brand
            } else {
                "Genérico"
            }
            var safeKcal = item.calories
            var safeP = item.protein
            var safeC = item.carbs
            var safeF = item.fat
            if (safeKcal <= 0f && (safeP > 0f || safeC > 0f || safeF > 0f)) {
                safeKcal = (safeP * 4f) + (safeC * 4f) + (safeF * 9f)
            }
            if (safeKcal <= 0f && !item.name.contains("agua", ignoreCase = true)) {
                val factor = if (item.grams > 0f) item.grams / 100f else 1f
                val inf = FoodCatalogService.inferMacrosIfZero(item.name, 0f, safeP, safeC, safeF)
                safeKcal = inf.calories * factor
                if (safeP <= 0f) safeP = inf.protein * factor
                if (safeC <= 0f) safeC = inf.carbs * factor
                if (safeF <= 0f) safeF = inf.fat * factor
            }

            MealEntryEntity(
                dateMillis = dateMillis,
                mealType = mealType,
                name = item.name,
                brand = finalBrand,
                grams = item.grams,
                calories = safeKcal,
                protein = safeP,
                carbs = safeC,
                fat = safeF,
                imageUrl = RealFoodImageResolver.resolve(item.name, finalBrand)
            )
        }
        repository.insertMeals(entities)
        clearStagedPhoto()
        delay(200)
        requestNutritionAdvice()
    }
}

// ─── Registro de Comida por Texto con IA (Sin Foto) ───────────────────────

fun NutritionViewModel.openTextAiDialog(mealType: String) {
    _uiState.update {
        it.copy(
            showTextAiDialog = true,
            textAiMealType = mealType,
            textAiInput = "",
            textAiResultItems = null,
            textAiErrorMessage = null,
            textAiExplanation = null,
            isTextAiAnalyzing = false
        )
    }
}

fun NutritionViewModel.closeTextAiDialog() {
    _uiState.update { it.copy(showTextAiDialog = false) }
}

fun NutritionViewModel.onTextAiInputChange(text: String) {
    _uiState.update { it.copy(textAiInput = text, textAiResultItems = null, textAiErrorMessage = null) }
}

fun NutritionViewModel.analyzeTextAiMeal() {
    val input = _uiState.value.textAiInput.trim()
    if (input.isBlank()) return

    val targetMeal = _uiState.value.textAiMealType.ifBlank { _uiState.value.activeMealType }
    val existingItemsForMeal = _uiState.value.meals
        .filter { it.mealType.equals(targetMeal, ignoreCase = true) }
        .map { "${it.name} (${it.grams.toInt()}g)" }

    _uiState.update { it.copy(isTextAiAnalyzing = true, textAiErrorMessage = null) }
    viewModelScope.launch {
        when (val result = repository.analyzeFoodText(input, targetMeal, existingItemsForMeal)) {
            is FoodAiResult.Success -> {
                _uiState.update {
                    it.copy(
                        isTextAiAnalyzing = false,
                        textAiResultItems = result.items,
                        textAiExplanation = result.explanation
                    )
                }
            }
            is FoodAiResult.Error -> {
                _uiState.update {
                    it.copy(
                        isTextAiAnalyzing = false,
                        textAiErrorMessage = result.message
                    )
                }
            }
        }
    }
}

fun NutritionViewModel.updateTextAiResultItem(index: Int, item: DetectedFoodItem) {
    val current = _uiState.value.textAiResultItems?.toMutableList() ?: return
    if (index in current.indices) {
        current[index] = item
        _uiState.update { it.copy(textAiResultItems = current) }
    }
}

fun NutritionViewModel.removeTextAiResultItem(index: Int) {
    val current = _uiState.value.textAiResultItems?.toMutableList() ?: return
    if (index in current.indices) {
        current.removeAt(index)
        _uiState.update { it.copy(textAiResultItems = current) }
    }
}

fun NutritionViewModel.confirmTextAiItems(items: List<DetectedFoodItem>, mealType: String) {
    viewModelScope.launch(Dispatchers.IO) {
        val date = _uiState.value.selectedDate
        val zone = ZoneId.systemDefault()
        val dateMillis = date.atStartOfDay(zone).toInstant().toEpochMilli()

        val entities = items.map { item ->
            val finalBrand = if (!item.isGeneric && item.brand.isNotBlank() && !item.brand.equals("genérico", ignoreCase = true) && !item.brand.equals("casero", ignoreCase = true)) {
                item.brand
            } else {
                "Genérico"
            }
            var safeKcal = item.calories
            var safeP = item.protein
            var safeC = item.carbs
            var safeF = item.fat
            if (safeKcal <= 0f && (safeP > 0f || safeC > 0f || safeF > 0f)) {
                safeKcal = (safeP * 4f) + (safeC * 4f) + (safeF * 9f)
            }
            if (safeKcal <= 0f && !item.name.contains("agua", ignoreCase = true)) {
                val factor = if (item.grams > 0f) item.grams / 100f else 1f
                val inf = FoodCatalogService.inferMacrosIfZero(item.name, 0f, safeP, safeC, safeF)
                safeKcal = inf.calories * factor
                if (safeP <= 0f) safeP = inf.protein * factor
                if (safeC <= 0f) safeC = inf.carbs * factor
                if (safeF <= 0f) safeF = inf.fat * factor
            }

            MealEntryEntity(
                dateMillis = dateMillis,
                mealType = mealType,
                name = item.name,
                brand = finalBrand,
                grams = item.grams,
                calories = safeKcal,
                protein = safeP,
                carbs = safeC,
                fat = safeF,
                imageUrl = RealFoodImageResolver.resolve(item.name, finalBrand)
            )
        }
        repository.insertMeals(entities)
        closeTextAiDialog()
        delay(200)
        requestNutritionAdvice()
    }
}
