package com.lifedashboard.domain.food

import com.lifedashboard.data.remote.food.FoodCatalogItem
import kotlin.math.abs

/** Una idea: uno o dos alimentos con su ración. */
data class MealIdea(val items: List<Pair<FoodCatalogItem, Float>>) {
    val kcal: Float get() = items.sumOf { (f, g) -> (f.caloriesPer100g * g / 100f).toDouble() }.toFloat()
    val protein: Float get() = items.sumOf { (f, g) -> (f.proteinPer100g * g / 100f).toDouble() }.toFloat()
    val title: String get() = items.joinToString(" + ") { it.first.name }
}

/**
 * "¿Qué como?": ideas con lo que ya comes (tus recetas, alimentos, favoritos y lo
 * habitual a esa hora) que encajan en las calorías que te quedan y cubren proteína.
 * Funciona sin conexión y sin IA.
 */
object MealIdeas {

    fun suggest(remainingKcal: Float, remainingProtein: Float, candidates: List<FoodCatalogItem>, max: Int = 5): List<MealIdea> {
        if (remainingKcal < 80f) return emptyList()
        val pool = candidates.distinctBy { it.name.trim().lowercase() + "|" + it.brand.trim().lowercase() }
            .map { it to (it.servingSizeGrams.takeIf { g -> g > 0f } ?: 100f) }
            .filter { (f, g) -> val k = f.caloriesPer100g * g / 100f; k in 30f..remainingKcal * 1.05f }
        if (pool.isEmpty()) return emptyList()

        fun score(i: MealIdea): Float {
            val kcalFit = 1f - (abs(i.kcal - remainingKcal * 0.85f) / remainingKcal).coerceIn(0f, 1f)
            val protFit = if (remainingProtein > 5f) (i.protein / remainingProtein).coerceIn(0f, 1f) else 0.5f
            return kcalFit * 0.5f + protFit * 0.5f
        }

        val singles = pool.map { MealIdea(listOf(it)) }
        // Combinaciones: lo más proteico + algo que complete sin pasarse
        val proteinFirst = pool.sortedByDescending { (f, _) -> f.proteinPer100g / f.caloriesPer100g.coerceAtLeast(1f) }.take(6)
        val combos = proteinFirst.flatMap { a -> pool.filter { it.first !== a.first }.map { b -> MealIdea(listOf(a, b)) } }
            .filter { it.kcal <= remainingKcal * 1.05f }

        // Variedad: cada alimento sale como mucho en dos ideas
        val uses = mutableMapOf<String, Int>()
        val out = mutableListOf<MealIdea>()
        for (idea in (singles + combos).sortedByDescending(::score).distinctBy { it.items.map { p -> p.first.name }.sorted().joinToString() }) {
            val names = idea.items.map { it.first.name }
            if (names.any { (uses[it] ?: 0) >= 2 }) continue
            names.forEach { uses[it] = (uses[it] ?: 0) + 1 }
            out += idea
            if (out.size == max) break
        }
        return out
    }
}
