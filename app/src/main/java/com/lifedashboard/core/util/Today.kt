package com.lifedashboard.core.util

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

/**
 * El "hoy" de toda la app. Cambia solo a medianoche (y al cambiar la hora o la zona),
 * aunque la app lleve días abierta en segundo plano.
 */
object Today {
    private val _date = MutableStateFlow(LocalDate.now())
    val date: StateFlow<LocalDate> = _date.asStateFlow()

    /** Vuelve a mirar el reloj; solo emite si el día ha cambiado. */
    fun refresh() { _date.value = LocalDate.now() }
}
