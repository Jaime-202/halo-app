package com.lifedashboard.domain.food

import com.lifedashboard.data.local.entity.CachedProductEntity
import com.lifedashboard.data.local.entity.CustomFoodEntity
import com.lifedashboard.data.local.entity.PlanItemEntity
import com.lifedashboard.data.local.entity.RecipeEntity
import com.lifedashboard.data.remote.food.FoodCatalogItem
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/** Ingrediente de una receta: un alimento (valores por 100 g) y sus gramos. */
data class Ingredient(val food: FoodCatalogItem, val grams: Float)

/** Recetas, alimentos propios, plan y lista de la compra: conversiones y cálculos. */
object Planning {

    const val RECIPE_PREFIX = "recipe_"
    const val CUSTOM_PREFIX = "custom_"

    // ─── Ingredientes en JSON ────────────────────────────────────────────────

    fun ingredientsToJson(list: List<Ingredient>): String = JSONArray().apply {
        list.forEach { (f, g) ->
            put(JSONObject().apply {
                put("name", f.name); put("brand", f.brand); put("grams", g.toDouble())
                put("kcal", f.caloriesPer100g.toDouble()); put("p", f.proteinPer100g.toDouble())
                put("c", f.carbsPer100g.toDouble()); put("f", f.fatPer100g.toDouble())
                put("fib", f.fiberPer100g.toDouble()); put("sug", f.sugarPer100g.toDouble()); put("salt", f.saltPer100g.toDouble())
                f.imageUrl?.let { put("img", it) }
            })
        }
    }.toString()

    fun ingredientsFromJson(json: String?): List<Ingredient> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Ingredient(
                    FoodCatalogItem(
                        id = "ing_$i", name = o.getString("name"), brand = o.optString("brand"),
                        caloriesPer100g = o.optDouble("kcal").toFloat(), proteinPer100g = o.optDouble("p").toFloat(),
                        carbsPer100g = o.optDouble("c").toFloat(), fatPer100g = o.optDouble("f").toFloat(),
                        fiberPer100g = o.optDouble("fib", 0.0).toFloat(), sugarPer100g = o.optDouble("sug", 0.0).toFloat(),
                        saltPer100g = o.optDouble("salt", 0.0).toFloat(),
                        imageUrl = o.optString("img").takeIf { it.isNotBlank() },
                    ),
                    o.optDouble("grams").toFloat(),
                )
            }
        } catch (e: Exception) { emptyList() }
    }

    // ─── Recetas ─────────────────────────────────────────────────────────────

    fun recipe(name: String, servings: Int, ingredients: List<Ingredient>, id: Long = 0): RecipeEntity {
        fun sum(sel: (FoodCatalogItem) -> Float) = ingredients.sumOf { (sel(it.food) * it.grams / 100f).toDouble() }.toFloat()
        return RecipeEntity(
            id = id, name = name.trim(), servings = servings.coerceAtLeast(1),
            ingredientsJson = ingredientsToJson(ingredients),
            totalGrams = ingredients.sumOf { it.grams.toDouble() }.toFloat(),
            totalCalories = sum { it.caloriesPer100g }, totalProtein = sum { it.proteinPer100g },
            totalCarbs = sum { it.carbsPer100g }, totalFat = sum { it.fatPer100g },
            totalFiber = sum { it.fiberPer100g }, totalSugar = sum { it.sugarPer100g }, totalSalt = sum { it.saltPer100g },
        )
    }

    /** La receta como alimento: valores por 100 g y "1 ración" como porción. */
    fun RecipeEntity.asFood(): FoodCatalogItem {
        val g = totalGrams.coerceAtLeast(1f)
        val per = 100f / g
        val serving = g / servings.coerceAtLeast(1)
        return FoodCatalogItem(
            id = "$RECIPE_PREFIX$id", name = name, brand = "Receta",
            caloriesPer100g = totalCalories * per, proteinPer100g = totalProtein * per,
            carbsPer100g = totalCarbs * per, fatPer100g = totalFat * per,
            fiberPer100g = totalFiber * per, sugarPer100g = totalSugar * per, saltPer100g = totalSalt * per,
            servingSizeGrams = serving, servingDescription = "1 ración (${serving.roundToInt()} g)",
            imageUrl = ingredientsFromJson(ingredientsJson).firstNotNullOfOrNull { it.food.imageUrl },
        )
    }

    fun recipeId(food: FoodCatalogItem): Long? = food.id.takeIf { it.startsWith(RECIPE_PREFIX) }?.removePrefix(RECIPE_PREFIX)?.toLongOrNull()

    // ─── Alimentos propios y caché ───────────────────────────────────────────

    fun CustomFoodEntity.asFood() = FoodCatalogItem(
        id = "$CUSTOM_PREFIX$id", name = name, brand = brand.ifBlank { "Mío" },
        caloriesPer100g = caloriesPer100g, proteinPer100g = proteinPer100g, carbsPer100g = carbsPer100g, fatPer100g = fatPer100g,
        fiberPer100g = fiberPer100g, sugarPer100g = sugarPer100g, saltPer100g = saltPer100g,
        servingSizeGrams = servingSizeGrams, servingDescription = servingDescription, barcode = barcode, isGeneric = true,
    )

    fun CachedProductEntity.asFood() = FoodCatalogItem(
        id = "cache_$barcode", name = name, brand = brand,
        caloriesPer100g = caloriesPer100g, proteinPer100g = proteinPer100g, carbsPer100g = carbsPer100g, fatPer100g = fatPer100g,
        fiberPer100g = fiberPer100g, sugarPer100g = sugarPer100g, saltPer100g = saltPer100g,
        servingSizeGrams = servingSizeGrams, servingDescription = servingDescription, barcode = barcode,
        imageUrl = imageUrl, nutriScore = nutriScore, novaGroup = novaGroup,
    )

    fun toCache(barcode: String, f: FoodCatalogItem) = CachedProductEntity(
        barcode = barcode, name = f.name, brand = f.brand,
        caloriesPer100g = f.caloriesPer100g, proteinPer100g = f.proteinPer100g, carbsPer100g = f.carbsPer100g, fatPer100g = f.fatPer100g,
        fiberPer100g = f.fiberPer100g, sugarPer100g = f.sugarPer100g, saltPer100g = f.saltPer100g,
        servingSizeGrams = f.servingSizeGrams, servingDescription = f.servingDescription,
        imageUrl = f.imageUrl, nutriScore = f.nutriScore, novaGroup = f.novaGroup,
    )

    // ─── Plan ────────────────────────────────────────────────────────────────

    /** Un alimento (o receta, con sus ingredientes) planificado para un día. */
    fun planItem(food: FoodCatalogItem, grams: Float, dateMillis: Long, mealType: String, recipe: RecipeEntity?): PlanItemEntity {
        val k = grams / 100f
        val scaledIngredients = recipe?.let { r ->
            val factor = grams / r.totalGrams.coerceAtLeast(1f)
            ingredientsToJson(ingredientsFromJson(r.ingredientsJson).map { it.copy(grams = it.grams * factor) })
        }
        return PlanItemEntity(
            dateMillis = dateMillis, mealType = mealType, name = food.name, brand = food.brand, grams = grams,
            calories = food.caloriesPer100g * k, protein = food.proteinPer100g * k, carbs = food.carbsPer100g * k, fat = food.fatPer100g * k,
            fiber = food.fiberPer100g * k, sugar = food.sugarPer100g * k, salt = food.saltPer100g * k,
            imageUrl = food.imageUrl, ingredientsJson = scaledIngredients,
        )
    }

    // ─── Lista de la compra ──────────────────────────────────────────────────

    data class ShoppingLine(val name: String, val detail: String, val grams: Float)

    /** Suma lo planificado por alimento (las recetas se desglosan en ingredientes). */
    fun shoppingFrom(plan: List<PlanItemEntity>): List<ShoppingLine> {
        val lines = plan.flatMap { p ->
            val ing = ingredientsFromJson(p.ingredientsJson)
            if (ing.isNotEmpty()) ing.map { Triple(it.food.name, it.food.brand, it.grams) } else listOf(Triple(p.name, p.brand, p.grams))
        }
        return lines.groupBy { (n, b, _) -> n.trim().lowercase() + "|" + b.trim().lowercase() }
            .map { (_, l) ->
                val (n, b, _) = l.first()
                val grams = l.sumOf { it.third.toDouble() }.toFloat()
                val brand = b.takeIf { it.isNotBlank() && !it.equals("Genérico", true) && !it.equals("Básico", true) && !it.equals("Mío", true) && !it.equals("Receta", true) }
                ShoppingLine(n.trim(), listOfNotNull(brand, formatGrams(grams)).joinToString(" · "), grams)
            }
            .sortedBy { it.name.lowercase() }
    }

    fun formatGrams(g: Float): String = if (g >= 1000f) "%.1f kg".format(java.util.Locale("es", "ES"), g / 1000f) else "${g.roundToInt()} g"

    // ─── Fibra, azúcar y sal ─────────────────────────────────────────────────

    /** Fibra mínima: 14 g por cada 1.000 kcal (como mínimo 25 g, referencia EFSA). */
    fun fiberTarget(kcal: Float) = maxOf(25f, kcal / 1000f * 14f)
    /** Azúcares: como máximo el 10 % de las calorías (OMS). Orientativo: la etiqueta da azúcares totales. */
    fun sugarLimit(kcal: Float) = kcal * 0.10f / 4f
    /** Sal: como máximo 5 g al día (OMS). */
    const val SALT_LIMIT = 5f
}
