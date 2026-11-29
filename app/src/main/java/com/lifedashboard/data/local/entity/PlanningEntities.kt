package com.lifedashboard.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Alimento creado por ti (valores por 100 g). */
@Entity(tableName = "custom_foods")
data class CustomFoodEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val brand: String = "",
    val caloriesPer100g: Float,
    val proteinPer100g: Float,
    val carbsPer100g: Float,
    val fatPer100g: Float,
    val fiberPer100g: Float = 0f,
    val sugarPer100g: Float = 0f,
    val saltPer100g: Float = 0f,
    val servingSizeGrams: Float = 100f,
    val servingDescription: String = "100 g",
    val barcode: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

/**
 * Receta: ingredientes con sus gramos (JSON) y totales de la receta entera.
 * Una ración = totalGrams / servings.
 */
@Entity(tableName = "recipes")
data class RecipeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val servings: Int,
    val ingredientsJson: String,
    val totalGrams: Float,
    val totalCalories: Float,
    val totalProtein: Float,
    val totalCarbs: Float,
    val totalFat: Float,
    val totalFiber: Float = 0f,
    val totalSugar: Float = 0f,
    val totalSalt: Float = 0f,
    val createdAt: Long = System.currentTimeMillis(),
)

/** Algo planificado para un día y momento (totales para esos gramos). */
@Entity(tableName = "plan_items", indices = [Index(value = ["dateMillis"])])
data class PlanItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateMillis: Long,
    val mealType: String,
    val name: String,
    val brand: String = "",
    val grams: Float,
    val calories: Float,
    val protein: Float,
    val carbs: Float,
    val fat: Float,
    val fiber: Float = 0f,
    val sugar: Float = 0f,
    val salt: Float = 0f,
    val imageUrl: String? = null,
    /** Si es una receta: sus ingredientes ya escalados a estos gramos (para la lista de la compra). */
    val ingredientsJson: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

/** Elemento de la lista de la compra. */
@Entity(tableName = "shopping_items")
data class ShoppingItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val detail: String = "",
    val grams: Float = 0f,
    val checked: Boolean = false,
    val manual: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

/** Producto encontrado por código de barras, para poder escanearlo sin conexión. */
@Entity(tableName = "product_cache")
data class CachedProductEntity(
    @PrimaryKey val barcode: String,
    val name: String,
    val brand: String,
    val caloriesPer100g: Float,
    val proteinPer100g: Float,
    val carbsPer100g: Float,
    val fatPer100g: Float,
    val fiberPer100g: Float = 0f,
    val sugarPer100g: Float = 0f,
    val saltPer100g: Float = 0f,
    val servingSizeGrams: Float = 100f,
    val servingDescription: String = "100 g",
    val imageUrl: String? = null,
    val nutriScore: String? = null,
    val novaGroup: Int? = null,
    val cachedAt: Long = System.currentTimeMillis(),
)
