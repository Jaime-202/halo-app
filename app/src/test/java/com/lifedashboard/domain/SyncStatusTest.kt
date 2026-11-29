package com.lifedashboard.domain

import com.lifedashboard.core.health.SyncStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncStatusTest {
    @Test fun avisaSoloSiFallaDespuesDeHaberFuncionado() {
        assertTrue(SyncStatus.State(lastOkMillis = 100, problem = SyncStatus.Problem.PERMISO, problemAtMillis = 200).shouldWarn)
        assertFalse(SyncStatus.State(lastOkMillis = 300, problem = SyncStatus.Problem.ERROR, problemAtMillis = 200).shouldWarn)
        // Nunca conectado: no molestar
        assertFalse(SyncStatus.State(lastOkMillis = 0, problem = SyncStatus.Problem.NO_DISPONIBLE, problemAtMillis = 200).shouldWarn)
        assertFalse(SyncStatus.State(lastOkMillis = 100, problem = null, problemAtMillis = 0).shouldWarn)
    }
}
