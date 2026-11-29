package com.lifedashboard.domain

import com.lifedashboard.data.remote.food.FoodCatalogItem
import com.lifedashboard.domain.food.Ingredient
import com.lifedashboard.domain.food.Planning
import com.lifedashboard.domain.food.Planning.asFood
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlanningTest {
    private fun food(name: String, kcal: Float, p: Float) =
        FoodCatalogItem(id = name, name = name, brand = "Genérico", caloriesPer100g = kcal, proteinPer100g = p, carbsPer100g = 0f, fatPer100g = 0f)

    private val arroz = food("Arroz", 130f, 2.5f)
    private val pollo = food("Pollo", 165f, 31f)

    @Test fun recetaCalculaTotalesYRacion() {
        val r = Planning.recipe("Arroz con pollo", 2, listOf(Ingredient(arroz, 300f), Ingredient(pollo, 200f)))
        assertEquals(500f, r.totalGrams, 0.01f)
        assertEquals(390f + 330f, r.totalCalories, 0.1f)
        val f = r.copy(id = 7).asFood()
        assertEquals(250f, f.servingSizeGrams, 0.01f)
        assertEquals(720f / 5f, f.caloriesPer100g, 0.1f)
        assertEquals(7L, Planning.recipeId(f))
    }

    @Test fun listaDesglosaRecetasYSuma() {
        val r = Planning.recipe("Arroz con pollo", 2, listOf(Ingredient(arroz, 300f), Ingredient(pollo, 200f))).copy(id = 1)
        val racion = Planning.planItem(r.asFood(), 250f, 0, "COMIDA", r)       // media receta
        val solo = Planning.planItem(arroz, 100f, 0, "CENA", null)
        val lista = Planning.shoppingFrom(listOf(racion, racion, solo))
        assertEquals(2, lista.size)
        assertEquals(400f, lista.first { it.name == "Arroz" }.grams, 0.1f)  // 150+150+100
        assertEquals(200f, lista.first { it.name == "Pollo" }.grams, 0.1f)
    }

    @Test fun ingredientesIdaYVuelta() {
        val json = Planning.ingredientsToJson(listOf(Ingredient(pollo, 120f)))
        val back = Planning.ingredientsFromJson(json).single()
        assertEquals("Pollo", back.food.name); assertEquals(120f, back.grams, 0.01f); assertEquals(31f, back.food.proteinPer100g, 0.01f)
    }
}
