package com.lifedashboard.domain

import com.lifedashboard.domain.training.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class TrainingTest {
    private val d0 = LocalDate.of(2026, 11, 2)

    @Test fun unoRmEstimado() {
        assertEquals(100f, Strength.e1rm(100f, 1), 0.01f)
        assertEquals(133.3f, Strength.e1rm(100f, 10), 0.1f)
        assertEquals(Strength.e1rm(100f, 12), Strength.e1rm(100f, 20), 0.01f)   // se limita a 12
        assertEquals(0f, Strength.e1rm(0f, 10), 0.01f)
    }

    @Test fun recordsPorEjercicio() {
        val sets = listOf(
            SetRecord(d0, "Press de pecho", 1, 10, 60f),
            SetRecord(d0.plusDays(7), "Press de pecho", 1, 10, 62.5f),
            SetRecord(d0.plusDays(14), "Press de pecho", 1, 8, 60f),
        )
        val s = Strength.stats(sets).single()
        assertEquals(listOf(false, true, false), s.sessions.map { it.isRecord })
        assertEquals(62.5f, s.bestWeight, 0.01f)
    }

    @Test fun musculosPorNombre() {
        assertEquals(Muscle.ISQUIOS, Muscles.of("Peso muerto rumano").first().first)
        assertEquals(Muscle.CUADRICEPS, Muscles.of("Sentadilla en péndulo").first().first)
        assertEquals(Muscle.ESPALDA, Muscles.of("Jalón al pecho").first().first)
        val w = Muscles.weeklySets(List(4) { SetRecord(d0, "Press de pecho", it, 10, 60f) })
        assertEquals(4f, w[Muscle.PECHO]!!, 0.01f)
        assertEquals(2f, w[Muscle.TRICEPS]!!, 0.01f)
    }

    @Test fun cansancioPorCargaYPulso() {
        val r = ActivityLoad.recovery(listOf(300f, 320f, 310f, 300f, 520f), List(27) { 55 } + listOf(59, 60, 60), List(30) { 50f }, 2f)
        assertEquals(ActivityLoad.Status.CARGADO, r.status)
        assertTrue(r.reasons.size >= 2)
        val ok = ActivityLoad.recovery(listOf(300f, 320f, 310f, 300f, 310f), List(30) { 55 }, List(30) { 50f }, 1f)
        assertEquals(ActivityLoad.Status.FRESCO, ok.status)
    }

    @Test fun minutosCaminando() {
        assertEquals(0, ActivityLoad.walkingMinutes(3000))
        assertEquals(40, ActivityLoad.walkingMinutes(8000))
    }
}
