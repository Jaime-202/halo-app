package com.lifedashboard.domain

import com.lifedashboard.domain.progress.SleepStats
import com.lifedashboard.domain.progress.WeightTrend
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class ProgressTest {
    private val today = LocalDate.of(2026, 11, 29)

    @Test fun tendenciaSuavizaUnDiaRaro() {
        val entries = (30 downTo 0).map { today.minusDays(it.toLong()) to 80f }.toMutableList()
        entries[entries.lastIndex] = today to 82f            // +2 kg de golpe hoy
        val t = WeightTrend.trend(entries, today)
        assertTrue("tendencia ${t.last().trend}", t.last().trend < 80.6f)   // un pesaje raro apenas la mueve
    }

    @Test fun pesarseCadaPocosDiasNoRetrasaLaTendencia() {
        val entries = (40 downTo 0 step 4).map { d -> today.minusDays(d.toLong()) to (82f - (40 - d) * 0.1f) }
        val t = WeightTrend.trend(entries, today)
        assertEquals(78f, entries.last().second, 0.01f)
        assertEquals(78f, t.last().trend, 0.2f)              // pasa por los pesajes, sin retraso
    }

    @Test fun ritmoYFechaEstimada() {
        // Bajando 0,5 kg por semana desde 85 kg, objetivo 80
        val entries = (60 downTo 0 step 2).map { d -> today.minusDays(d.toLong()) to (85f - (60 - d) * 0.5f / 7f) }
        val t = WeightTrend.trend(entries, today)
        val o = WeightTrend.outlook(t, 80f, today)!!
        assertEquals(-0.5f, o.weeklyRateKg!!, 0.1f)
        assertNotNull(o.etaDate)
        assertTrue(o.etaDate!!.isAfter(today.plusWeeks(1)) && o.etaDate!!.isBefore(today.plusWeeks(8)))
    }

    @Test fun sinFechaSiVasEnDireccionContraria() {
        val entries = (30 downTo 0).map { d -> today.minusDays(d.toLong()) to (78f + (30 - d) * 0.05f) }
        val o = WeightTrend.outlook(WeightTrend.trend(entries, today), 75f, today)!!
        assertNull(o.etaDate)
    }

    @Test fun horarioMedioCruzaMedianoche() {
        fun at(day: Int, h: Int, m: Int) = LocalDate.of(2026, 11, day).atTime(h, m).toInstant(ZoneOffset.UTC).toEpochMilli()
        val nights = listOf(
            at(1, 23, 30) to at(2, 7, 30),
            at(2, 0, 30) to at(3, 8, 30),
            at(3, 0, 0) to at(4, 8, 0),
        )
        val r = SleepStats.regularity(nights, ZoneOffset.UTC)!!
        assertEquals("00:00", SleepStats.clock(r.avgBedMinutes))
        assertEquals("08:00", SleepStats.clock(r.avgWakeMinutes))
        assertTrue(r.bedSpreadMin in 20..30)
    }

    @Test fun deudaDeSueno() {
        assertEquals(2.5f, SleepStats.debtHours(listOf(7f, 6.5f, 8.5f, 0f, 8f), 8f), 0.01f)
    }
}
