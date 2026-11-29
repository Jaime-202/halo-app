package com.lifedashboard.data.repository

import android.graphics.Bitmap
import com.lifedashboard.data.local.dao.MealDao
import com.lifedashboard.data.local.entity.MealEntryEntity
import com.lifedashboard.data.remote.food.DetectedFoodItem
import com.lifedashboard.data.remote.food.FoodAiResult
import com.lifedashboard.data.remote.food.FoodAiService
import com.lifedashboard.data.remote.food.FoodCatalogItem
import com.lifedashboard.data.remote.food.FoodCatalogService
import com.lifedashboard.data.remote.food.FoodSourceCategory
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NutritionRepository @Inject constructor(
    private val mealDao: MealDao,
    private val catalogService: FoodCatalogService,
    private val aiService: FoodAiService,
    private val planningDao: com.lifedashboard.data.local.dao.PlanningDao,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context
) {

    fun observeMealsForDate(date: LocalDate): Flow<List<MealEntryEntity>> {
        val zone = ZoneId.systemDefault()
        val startMillis = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val endMillis = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
        return mealDao.observeMealsForDay(startMillis, endMillis)
    }

    suspend fun insertMeal(meal: MealEntryEntity): Long {
        val id = mealDao.insertMeal(meal)
        com.lifedashboard.core.worker.WidgetUpdateWorker.updateAllWidgets(context)
        com.lifedashboard.core.health.HealthConnectWriter.writeMeals(context, listOf(meal.copy(id = id)))
        return id
    }

    suspend fun insertMeals(meals: List<MealEntryEntity>): List<Long> {
        val ids = mealDao.insertMeals(meals)
        com.lifedashboard.core.worker.WidgetUpdateWorker.updateAllWidgets(context)
        com.lifedashboard.core.health.HealthConnectWriter.writeMeals(context, meals.zip(ids) { m, id -> m.copy(id = id) })
        return ids
    }

    suspend fun mealsBetween(startMillis: Long, endMillis: Long): List<MealEntryEntity> =
        mealDao.getMealsBetween(startMillis, endMillis)

    suspend fun deleteMeal(mealId: Long) {
        mealDao.deleteMealById(mealId)
        com.lifedashboard.core.worker.WidgetUpdateWorker.updateAllWidgets(context)
        com.lifedashboard.core.health.HealthConnectWriter.deleteMeal(context, mealId)
    }

    suspend fun searchFoods(query: String, category: FoodSourceCategory, includeRemote: Boolean = true): List<FoodCatalogItem> {
        return catalogService.searchFoods(query, category, includeRemote)
    }

    /**
     * Código de barras: primero tus alimentos y los productos ya escaneados (funciona sin
     * conexión), luego catálogos y Open Food Facts. Lo encontrado se guarda para la próxima vez.
     */
    suspend fun findFoodByBarcode(barcode: String): FoodCatalogItem? {
        val code = Regex("""\b(\d{8,14})\b""").find(barcode.trim())?.value ?: barcode.trim()
        planningDao.customFoodByBarcode(code)?.let { return with(com.lifedashboard.domain.food.Planning) { it.asFood() } }
        planningDao.cachedProduct(code)?.let { return with(com.lifedashboard.domain.food.Planning) { it.asFood() } }
        val found = try { catalogService.findFoodByBarcode(barcode) } catch (e: Exception) { null }
        if (found != null && code.all { it.isDigit() }) {
            try { planningDao.cacheProduct(com.lifedashboard.domain.food.Planning.toCache(code, found)) } catch (_: Exception) { }
        }
        return found
    }

    suspend fun analyzeFoodPhoto(
        bitmap: Bitmap,
        userDescription: String,
        mealType: String = "",
        existingItems: List<String> = emptyList()
    ): FoodAiResult {
        return aiService.analyzeFoodImage(bitmap, userDescription, mealType, existingItems)
    }

    suspend fun analyzeFoodText(
        userDescription: String,
        mealType: String = "",
        existingItems: List<String> = emptyList()
    ): FoodAiResult {
        return aiService.analyzeFoodText(userDescription, mealType, existingItems)
    }

    suspend fun suggestMealIdeas(remainingKcal: Int, remainingProtein: Int, mealType: String, usual: List<String>) =
        aiService.suggestMealIdeas(remainingKcal, remainingProtein, mealType, usual)

    suspend fun getNutritionAdvice(
        consumedCalories: Float,
        targetCalories: Float,
        burnedCalories: Float,
        protein: Float,
        targetProtein: Float,
        carbs: Float,
        targetCarbs: Float,
        fat: Float,
        targetFat: Float,
        goal: String
    ): String {
        return aiService.generateNutritionAdvice(
            consumedCalories = consumedCalories,
            targetCalories = targetCalories,
            burnedCalories = burnedCalories,
            protein = protein,
            targetProtein = targetProtein,
            carbs = carbs,
            targetCarbs = targetCarbs,
            fat = fat,
            targetFat = targetFat,
            goal = goal
        )
    }

    suspend fun testApiKeyConnection(key: String, preferredModel: String? = null): Result<String> {
        return aiService.testApiKeyConnection(key, preferredModel)
    }
}
