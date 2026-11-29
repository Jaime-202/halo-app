package com.lifedashboard.domain

import com.lifedashboard.data.remote.food.FoodCatalogItem
import com.lifedashboard.domain.food.MealIdeas
import org.junit.Assert.*
import org.junit.Test

class MealIdeasTest {
    private fun f(n: String, kcal: Float, p: Float, g: Float) =
        FoodCatalogItem(id = n, name = n, brand = "", caloriesPer100g = kcal, proteinPer100g = p, carbsPer100g = 0f, fatPer100g = 0f, servingSizeGrams = g)

    private val foods = listOf(
        f("Pechuga de pollo", 165f, 31f, 150f),   // 248 kcal, 46 g
        f("Arroz", 130f, 2.5f, 200f),             // 260 kcal
        f("Pizza", 270f, 11f, 400f),              // 1080 kcal: no cabe
        f("Yogur griego", 120f, 6f, 125f),
    )

    @Test fun ideasCabenYPrimanProteina() {
        val ideas = MealIdeas.suggest(600f, 50f, foods)
        assertTrue(ideas.isNotEmpty())
        assertTrue(ideas.all { it.kcal <= 630f })
        assertTrue(ideas.none { it.title.contains("Pizza") })
        assertTrue(ideas.first().title.contains("Pechuga"))
    }

    @Test fun hayVariedad() {
        val ideas = MealIdeas.suggest(600f, 50f, foods)
        assertTrue(ideas.count { it.title.contains("Pechuga") } <= 2)
    }

    @Test fun sinMargenNoHayIdeas() {
        assertTrue(MealIdeas.suggest(50f, 10f, foods).isEmpty())
    }
}
