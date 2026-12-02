package com.lifedashboard.domain

import com.lifedashboard.core.security.AppLock
import com.lifedashboard.domain.history.DaySummary
import com.lifedashboard.domain.report.DataDigest
import com.lifedashboard.domain.report.MonthReport
import com.lifedashboard.domain.report.ReportTargets
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class MonthReportTest {

    private val t = ReportTargets(steps = 8000, sleepHours = 8f, kcal = 2000f, proteinG = 120f, workoutDays = 3)
    private val nov = YearMonth.of(2026, 11)

    private fun day(d: Int, block: DaySummary.() -> DaySummary = { this }) =
        DaySummary(date = nov.atDay(d)).block()

    @Test fun `solo cuenta el mes pedido y comida de días completos`() {
        val days = listOf(
            day(1) { copy(weightKg = 80f, steps = 9000, sleepHours = 8f, intakeKcal = 2100f, proteinG = 130f, intakeComplete = true) },
            day(15) { copy(weightKg = 79f, steps = 5000, sleepHours = 6f, intakeKcal = 1500f, proteinG = 90f, intakeComplete = true) },
            day(30) { copy(weightKg = 78.5f, intakeKcal = 600f, intakeComplete = false, trained = true, workoutMinutes = 50) },
            DaySummary(date = LocalDate.of(2026, 12, 1), weightKg = 70f, steps = 20000),
        )
        val s = MonthReport.build(nov, days, t)
        assertEquals(3, s.weighIns)
        assertEquals(-1.5f, s.weightChange!!, 0.001f)
        assertEquals(2, s.foodDays)
        assertEquals(1800f, s.avgKcal!!, 0.1f)
        assertEquals(1, s.daysInKcalRange)    // 2100 está dentro de ±10 %, 1500 no
        assertEquals(1, s.daysProteinOk)
        assertEquals(1, s.daysStepsOk)
        assertEquals(7000, s.avgSteps)
        assertEquals(1, s.nightsSleepOk)
        assertEquals(1, s.trainingDays)
        assertEquals(50, s.workoutMinutes)
    }

    @Test fun `mes vacío no inventa medias`() {
        val s = MonthReport.build(nov, emptyList(), t)
        assertEquals(0, s.daysWithData)
        assertNull(s.avgKcal); assertNull(s.avgSleep); assertNull(s.weightChange)
    }

    @Test fun `el resumen para Gemini no lleva notas y trae medias por día de la semana`() {
        val days = listOf(
            day(1) { copy(steps = 9000, sleepHours = 7.5f, moodNote = "nota privada", mood = 4) },
            day(8) { copy(steps = 3000, sleepHours = 6.5f) },   // los dos son domingo
        )
        val text = DataDigest.build(days, t, "GRASA", today = LocalDate.of(2026, 11, 30))
        assertFalse(text.contains("nota privada"))
        assertTrue(text.contains("2026-11-01;"))
        assertTrue(text.lines().any { it.startsWith("domingo: 7.0; 6000") })
        assertTrue(DataDigest.prompt(text, "¿Por qué?").contains("PREGUNTA: ¿Por qué?"))
    }

    @Test fun `el bloqueo vuelve solo tras un minuto fuera`() {
        assertFalse(AppLock.shouldRelock(true, 1_000, 30_000))
        assertTrue(AppLock.shouldRelock(true, 1_000, 61_000))
        assertFalse(AppLock.shouldRelock(false, 1_000, 999_000))
        assertFalse(AppLock.shouldRelock(true, 0, 999_000))
    }
}
