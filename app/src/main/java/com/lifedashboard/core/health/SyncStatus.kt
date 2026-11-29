package com.lifedashboard.core.health

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Resultado de la última sincronización con Health Connect, para avisar dentro de la app
 * si deja de funcionar (por ejemplo, si se retira un permiso). Solo avisa si antes funcionaba.
 */
object SyncStatus {
    enum class Problem(val message: String) {
        PERMISO("Halo ya no tiene permiso para leer Health Connect. Vuelve a dar acceso en Ajustes → Conexiones."),
        NO_DISPONIBLE("Health Connect no está disponible en este momento. Comprueba que está instalado y actualizado."),
        ERROR("La última sincronización con Health Connect ha fallado. Tira hacia abajo para reintentar."),
    }

    data class State(val lastOkMillis: Long, val problem: Problem?, val problemAtMillis: Long) {
        /** Hay que avisar: falló después del último acierto y alguna vez funcionó. */
        val shouldWarn: Boolean get() = problem != null && lastOkMillis > 0 && problemAtMillis > lastOkMillis
    }

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("sync_status", Context.MODE_PRIVATE)

    fun recordSuccess(c: Context) = prefs(c).edit().putLong("ok", System.currentTimeMillis()).remove("problem").apply()

    fun recordProblem(c: Context, p: Problem) = prefs(c).edit().putString("problem", p.name).putLong("problem_at", System.currentTimeMillis()).apply()

    fun read(c: Context): State {
        val p = prefs(c)
        return State(p.getLong("ok", 0L), p.getString("problem", null)?.let { runCatching { Problem.valueOf(it) }.getOrNull() }, p.getLong("problem_at", 0L))
    }

    fun observe(c: Context): Flow<State> = callbackFlow {
        val p = prefs(c)
        val l = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(read(c)) }
        trySend(read(c))
        p.registerOnSharedPreferenceChangeListener(l)
        awaitClose { p.unregisterOnSharedPreferenceChangeListener(l) }
    }
}
