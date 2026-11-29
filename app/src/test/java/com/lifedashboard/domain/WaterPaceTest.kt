package com.lifedashboard.domain

import com.lifedashboard.core.worker.HydrationReminderWorker
import org.junit.Assert.assertEquals
import org.junit.Test

class WaterPaceTest {
    @Test fun ritmoEsperadoALoLargoDelDia() {
        assertEquals(0, HydrationReminderWorker.expected(2400, 9 * 60))
        assertEquals(1200, HydrationReminderWorker.expected(2400, 15 * 60))   // a mitad de la franja, la mitad
        assertEquals(2400, HydrationReminderWorker.expected(2400, 22 * 60))   // pasada la franja, todo
    }
}
