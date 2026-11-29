package com.lifedashboard.data.remote.food

enum class FoodSourceCategory(val label: String) {
    TODOS("Todos"),
    MERCADONA("Mercadona"),
    CARREFOUR("Carrefour"),
    DIA("Día"),
    ALCAMPO("Alcampo"),
    SUPERCOR("Supercor / ECI"),
    LIDL("Lidl"),
    EROSKI("Eroski"),
    BASICOS("Básicos / Genéricos")
}

data class QuadrupleCalories(
    val calories: Float,
    val protein: Float,
    val carbs: Float,
    val fat: Float
)

data class FoodCatalogItem(
    val id: String,
    val name: String,
    val brand: String,
    val caloriesPer100g: Float,
    val proteinPer100g: Float,
    val carbsPer100g: Float,
    val fatPer100g: Float,
    val servingSizeGrams: Float = 100f,
    val servingDescription: String = "100g",
    val barcode: String? = null,
    val imageUrl: String? = null,
    val isGeneric: Boolean = false,
    val fiberPer100g: Float = 0f,
    val sugarPer100g: Float = 0f,
    val saltPer100g: Float = 0f,
    val nutriScore: String? = null,   // "a".."e" (Open Food Facts)
    val novaGroup: Int? = null        // 1..4: grado de procesado
)
