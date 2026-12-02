package com.lifedashboard.domain

import com.lifedashboard.domain.score.*
import org.junit.Assert.*
import org.junit.Test

class DayCoachTest {
    private val inputs = DayInputs(steps = 5000, stepsTarget = 10000, sleepHours = 8f, sleepTarget = 8f,
        intakeKcal = 1800f, intakeTargetKcal = 2000f, remindersDone = 1, remindersTotal = 2)

    @Test fun desgloseCoincideConElScoreYOrdenaPorGanancia() {
        val parts = DayCoach.breakdown(inputs)
        val score = HaloScores.dayScore(inputs)!!
        assertTrue(kotlin.math.abs(score - (parts.map { it.value }.average() * 100).toInt()) <= 1)
        assertEquals("PASOS", parts.first().key)               // lo que más subiría
        assertEquals(13, parts.first().gainPoints)               // (1 − 0,5) / 4 × 100 ≈ 13
        assertNull(parts.first { it.key == "SUENO" }.action)     // cumplido
    }

    @Test fun recomendacionPorPrioridad() {
        assertEquals(Advice.Kind.DESCANSO, DayCoach.advice(10, 40, 7f, 8f, 3000, 10000, 20f, 140f, 500f, 2000f).kind)
        assertEquals(Advice.Kind.SUENO, DayCoach.advice(10, 70, 5.5f, 8f, 3000, 10000, 20f, 140f, 500f, 2000f).kind)
        assertEquals(Advice.Kind.PROTEINA, DayCoach.advice(15, 70, 8f, 8f, 3000, 10000, 40f, 140f, 900f, 2000f).kind)
        assertEquals(Advice.Kind.MOVERSE, DayCoach.advice(18, 70, 8f, 8f, 8000, 10000, 130f, 140f, 1800f, 2000f).kind)
    }

    @Test fun objetivoDePasosSubeYBaja() {
        val up = DayCoach.stepsSuggestion(List(14) { 11800 }, 10000)!!
        assertTrue(up.isRaise); assertEquals(11500, up.proposed)
        val down = DayCoach.stepsSuggestion(List(14) { 6000 }, 10000)!!
        assertFalse(down.isRaise); assertEquals(8500, down.proposed)
        assertNull(DayCoach.stepsSuggestion(List(14) { if (it % 2 == 0) 11000 else 9000 }, 10000))
        assertNull(DayCoach.stepsSuggestion(List(5) { 12000 }, 10000))   // pocos datos
    }

    @Test fun hoyNoRestaComerMenosDeLaCuenta() {
        val mid = inputs.copy(intakeKcal = 900f, dayInProgress = true)
        assertNull(DayCoach.breakdown(mid).first { it.key == "COMIDA" }.action)
        assertTrue(HaloScores.dayScore(mid)!! > HaloScores.dayScore(mid.copy(dayInProgress = false))!!)
        // Pasarse sí resta aunque el día siga
        assertNotNull(DayCoach.breakdown(inputs.copy(intakeKcal = 2800f, dayInProgress = true)).first { it.key == "COMIDA" }.action)
    }
}
