package com.lifedashboard.core.perf

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window
import java.time.LocalDate

/**
 * Mide en tu propio móvil cómo va Halo, sin enviar nada fuera:
 *  - Arranque: desde que Android lanza la app hasta que Hoy está lista.
 *  - Fluidez: porcentaje de fotogramas que tardan más de lo que permite la pantalla.
 * Se ve en Ajustes → Datos → Rendimiento.
 */
object PerfMonitor {
    private const val PREFS = "perf"
    private var listener: Window.OnFrameMetricsAvailableListener? = null
    private var thread: HandlerThread? = null
    @Volatile private var frames = 0
    @Volatile private var slow = 0

    data class Summary(val startupMedianMs: Long?, val startups: Int, val slowFramePct: Float?, val frames: Int)

    /** Llamar cuando la primera pantalla ya se ha dibujado. */
    fun recordStartup(context: Context) {
        val ms = SystemClock.uptimeMillis() - Process.getStartUptimeMillis()
        if (ms <= 0 || ms > 60_000) return
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val list = (p.getString("startups", "") ?: "").split(',').mapNotNull { it.toLongOrNull() }.takeLast(9) + ms
        p.edit().putString("startups", list.joinToString(",")).apply()
    }

    /** Empieza a contar fotogramas lentos de la ventana (al volver a la app). */
    fun start(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || listener != null) return
        val refreshHz = try {
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) activity.display?.refreshRate else
                @Suppress("DEPRECATION") activity.windowManager.defaultDisplay.refreshRate)?.takeIf { it > 0f } ?: 60f
        } catch (e: Exception) { 60f }
        val budgetNs = (1_000_000_000.0 / refreshHz * 1.5).toLong()   // lento = más de 1,5 fotogramas
        val t = HandlerThread("halo-frames").apply { start() }
        thread = t
        val l = Window.OnFrameMetricsAvailableListener { _, m, _ ->
            if (m.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return@OnFrameMetricsAvailableListener
            frames++
            if (m.getMetric(FrameMetrics.TOTAL_DURATION) > budgetNs) slow++
        }
        listener = l
        try { activity.window.addOnFrameMetricsAvailableListener(l, Handler(t.looper)) } catch (_: Exception) { listener = null }
    }

    /** Deja de contar y guarda el recuento del día (al salir de la app). */
    fun stop(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        listener?.let { try { activity.window.removeOnFrameMetricsAvailableListener(it) } catch (_: Exception) { } }
        listener = null
        thread?.quitSafely(); thread = null
        val f = frames; val s = slow
        frames = 0; slow = 0
        if (f == 0) return
        val p = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = LocalDate.now().toString()
        val days = (p.getString("frames", "") ?: "").split(';').filter { it.isNotBlank() }
            .associate { e -> e.split('=').let { it[0] to it[1] } }.toMutableMap()
        val (pf, ps) = days[key]?.split('/')?.map { it.toInt() } ?: listOf(0, 0)
        days[key] = "${pf + f}/${ps + s}"
        val keep = days.keys.sorted().takeLast(7)
        p.edit().putString("frames", keep.joinToString(";") { "$it=${days[it]}" }).apply()
    }

    fun summary(context: Context): Summary {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val st = (p.getString("startups", "") ?: "").split(',').mapNotNull { it.toLongOrNull() }.sorted()
        val fr = (p.getString("frames", "") ?: "").split(';').filter { it.isNotBlank() }.map { it.substringAfter('=').split('/').map(String::toInt) }
        val total = fr.sumOf { it[0] }; val slow = fr.sumOf { it[1] }
        return Summary(st.getOrNull(st.size / 2), st.size, if (total > 0) slow * 100f / total else null, total)
    }
}
