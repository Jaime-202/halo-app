package com.lifedashboard.domain

import com.lifedashboard.core.worker.ProteinReminderWorker
import com.lifedashboard.domain.food.HouseholdPortions
import org.junit.Assert.*
import org.junit.Test

class FoodExtrasTest {
    @Test fun racionesCaseras() {
        assertEquals("1 cucharada" to 10f, HouseholdPortions.forFood("Aceite de oliva virgen extra").first())
        assertEquals(30f, HouseholdPortions.forFood("Almendras crudas").first().second, 0.01f)
        assertEquals("1 vaso", HouseholdPortions.forFood("Leche semidesnatada").first().first)
        assertTrue(HouseholdPortions.forFood("Leche en polvo").none { it.first == "1 vaso" })   // excluida
        assertEquals("1 huevo", HouseholdPortions.forFood("Huevo cocido").first().first)
        assertTrue(HouseholdPortions.forFood("Producto desconocido xyz").isEmpty())
    }

    @Test fun avisoDeProteina() {
        assertTrue(ProteinReminderWorker.shouldRemind(40f, 150f))
        assertFalse(ProteinReminderWorker.shouldRemind(90f, 150f))
    }
}
