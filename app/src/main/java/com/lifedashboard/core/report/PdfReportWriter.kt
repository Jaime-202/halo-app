package com.lifedashboard.core.report

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.lifedashboard.domain.report.MonthStats
import com.lifedashboard.domain.report.ReportTargets
import java.io.File
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Informe mensual en PDF (A4, fondo blanco para imprimir) para el nutricionista o el médico.
 * Se guarda en la caché de la app y se comparte con FileProvider.
 */
object PdfReportWriter {

    private const val W = 595
    private const val H = 842
    private const val M = 40f
    private val es = Locale("es", "ES")

    private val ink = Color.rgb(20, 24, 30)
    private val mute = Color.rgb(110, 118, 128)
    private val line = Color.rgb(222, 226, 231)
    private val accent = Color.rgb(16, 150, 125)
    private val accent2 = Color.rgb(84, 110, 220)
    private val warm = Color.rgb(230, 120, 80)

    fun write(context: Context, s: MonthStats, t: ReportTargets, userName: String): File {
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, 1).create())
        draw(page.canvas, s, t, userName)
        doc.finishPage(page)
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "Halo-informe-${s.month}.pdf")
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        return file
    }

    private fun text(size: Float, color: Int = ink, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size; this.color = color
        typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun f1(v: Float) = String.format(es, "%.1f", v)
    private fun n0(v: Number) = String.format(es, "%,d", v.toLong())

    internal fun draw(c: Canvas, s: MonthStats, t: ReportTargets, userName: String) {
        c.drawColor(Color.WHITE)
        val monthName = s.month.month.getDisplayName(TextStyle.FULL_STANDALONE, es).replaceFirstChar { it.titlecase(es) }
        var y = M + 10f
        c.drawText("Informe mensual · $monthName ${s.month.year}", M, y, text(20f, bold = true))
        y += 18f
        val who = if (userName.isNotBlank()) "$userName · " else ""
        c.drawText("${who}Generado con Halo · ${s.daysWithData} días con datos", M, y, text(10f, mute))
        y += 14f
        rule(c, y); y += 22f

        // ─── Peso ───
        y = section(c, y, "Peso", accent)
        val wLines = buildList {
            if (s.weighIns == 0) add("Sin pesajes este mes.")
            else {
                add("Inicio ${s.weightStart?.let { f1(it) }} kg · final ${s.weightEnd?.let { f1(it) }} kg" +
                    (s.weightChange?.let { " · cambio ${if (it > 0) "+" else ""}${f1(it)} kg" } ?: ""))
                add("Mínimo ${s.weightMin?.let { f1(it) }} kg · máximo ${s.weightMax?.let { f1(it) }} kg · ${s.weighIns} pesajes" +
                    (if (t.targetWeightKg > 0f) " · objetivo ${f1(t.targetWeightKg)} kg" else ""))
            }
        }
        y = lines(c, y, wLines)
        if (s.weights.size >= 2) { weightChart(c, RectF(M, y + 4f, W - M, y + 100f), s); y += 132f } else y += 6f

        // ─── Comida ───
        y = section(c, y, "Alimentación", warm)
        y = lines(c, y, if (s.foodDays == 0) listOf("Sin días con la comida completa registrada.") else listOf(
            "Media de ${s.foodDays} días completos: ${s.avgKcal?.roundToInt()} kcal (objetivo ${t.kcal.roundToInt()})",
            "Proteína ${s.avgProtein?.roundToInt()} g · hidratos ${s.avgCarbs?.roundToInt()} g · grasa ${s.avgFat?.roundToInt()} g (objetivo de proteína ${t.proteinG.roundToInt()} g)",
            "Días dentro de ±10 % de las calorías: ${s.daysInKcalRange} de ${s.foodDays} · con proteína suficiente: ${s.daysProteinOk}",
        ) + listOfNotNull(s.avgBalance?.let { "Balance medio estimado: ${if (it > 0) "+" else ""}${it.roundToInt()} kcal/día frente al gasto" }))
        y += 8f

        // ─── Sueño ───
        y = section(c, y, "Sueño", accent2)
        y = lines(c, y, if (s.sleepNights == 0) listOf("Sin noches registradas.") else listOfNotNull(
            "Media ${f1(s.avgSleep ?: 0f)} h en ${s.sleepNights} noches (objetivo ${f1(t.sleepHours)} h) · noches cumplidas: ${s.nightsSleepOk}",
            if (s.avgDeep != null) "Fases: profundo ${f1(s.avgDeep)} h · REM ${f1(s.avgRem ?: 0f)} h de media" else null,
        ))
        if (s.sleepNights >= 3) { bars(c, RectF(M, y + 12f, W - M, y + 76f), s.dailySleep.map { it.second }, t.sleepHours, accent2, s.dailySleep.size, "objetivo ${f1(t.sleepHours)} h"); y += 102f } else y += 6f

        // ─── Actividad ───
        y = section(c, y, "Actividad", accent)
        y = lines(c, y, listOfNotNull(
            if (s.stepDays > 0) "Media ${n0(s.avgSteps ?: 0)} pasos/día (objetivo ${n0(t.steps)}) · días cumplidos: ${s.daysStepsOk} de ${s.stepDays}" else "Sin pasos registrados.",
            "Entrenos: ${s.trainingDays} días · ${s.workoutMinutes} min en total (objetivo ${t.workoutDays} por semana)",
            s.avgRestingHr?.let { "Pulso en reposo medio: $it ppm" },
        ))
        if (s.stepDays >= 3) { bars(c, RectF(M, y + 12f, W - M, y + 76f), s.dailySteps.map { it.second.toFloat() }, t.steps.toFloat(), accent, s.dailySteps.size, "objetivo ${n0(t.steps)} pasos"); y += 102f } else y += 6f

        // ─── General ───
        y = section(c, y, "General", mute)
        y = lines(c, y, listOfNotNull(
            s.avgScore?.let { "Halo Score medio: $it/100" },
            s.avgMood?.let { "Ánimo medio: ${f1(it)} de 5" },
        ).ifEmpty { listOf("Sin notas de ánimo ni Halo Score.") })

        // Pie
        rule(c, H - M - 14f)
        c.drawText("Datos registrados por el usuario y por Health Connect. Las calorías y el gasto son estimaciones; no es un informe médico.",
            M, H - M, text(7.5f, mute))
    }

    private fun rule(c: Canvas, y: Float) = c.drawLine(M, y, W - M, y, Paint().apply { color = line; strokeWidth = 1f })

    private fun section(c: Canvas, y: Float, title: String, color: Int): Float {
        c.drawRect(M, y - 10f, M + 3f, y + 2f, Paint().apply { this.color = color })
        c.drawText(title, M + 10f, y, text(13f, bold = true))
        return y + 16f
    }

    private fun lines(c: Canvas, y0: Float, l: List<String>): Float {
        var y = y0
        val p = text(9.5f)
        for (s in l) { c.drawText(s, M + 10f, y, p); y += 13f }
        return y
    }

    private fun weightChart(c: Canvas, r: RectF, s: MonthStats) {
        val days = s.month.lengthOfMonth().toFloat()
        val min = (s.weightMin ?: 0f) - 0.5f
        val max = (s.weightMax ?: 0f) + 0.5f
        val grid = Paint().apply { color = line; strokeWidth = 0.6f }
        val label = text(7f, mute)
        for (i in 0..2) {
            val v = min + (max - min) * i / 2f
            val yy = r.bottom - (v - min) / (max - min) * r.height()
            c.drawLine(r.left + 26f, yy, r.right, yy, grid)
            c.drawText(f1(v), r.left, yy + 3f, label)
        }
        val left = r.left + 30f
        fun px(d: Int) = left + (d - 1) / (days - 1) * (r.right - left)
        fun py(v: Float) = r.bottom - (v - min) / (max - min) * r.height()
        val path = Path()
        s.weights.forEachIndexed { i, (d, w) -> if (i == 0) path.moveTo(px(d.dayOfMonth), py(w)) else path.lineTo(px(d.dayOfMonth), py(w)) }
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent; style = Paint.Style.STROKE; strokeWidth = 1.6f })
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        s.weights.forEach { (d, w) -> c.drawCircle(px(d.dayOfMonth), py(w), 2f, dot) }
        for (d in listOf(1, 10, 20, s.month.lengthOfMonth())) c.drawText("$d", px(d) - 3f, r.bottom + 10f, label)
    }

    private fun bars(c: Canvas, r: RectF, values: List<Float>, target: Float, color: Int, count: Int, targetLabel: String) {
        if (values.isEmpty()) return
        val max = maxOf(values.maxOrNull() ?: 0f, target) * 1.08f
        if (max <= 0f) return
        val slot = r.width() / count
        val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        val faded = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; alpha = 90 }
        values.forEachIndexed { i, v ->
            if (v <= 0f) return@forEachIndexed
            val x = r.left + i * slot + slot * 0.18f
            val top = r.bottom - v / max * r.height()
            c.drawRect(x, top, x + slot * 0.64f, r.bottom, if (v >= target) bar else faded)
        }
        val ty = r.bottom - target / max * r.height()
        c.drawLine(r.left, ty, r.right, ty, Paint().apply { this.color = mute; strokeWidth = 0.7f; pathEffect = android.graphics.DashPathEffect(floatArrayOf(3f, 3f), 0f) })
        c.drawLine(r.left, r.bottom, r.right, r.bottom, Paint().apply { this.color = line; strokeWidth = 0.8f })
        val label = text(7f, mute)
        c.drawText("- - $targetLabel", r.right - label.measureText("- - $targetLabel"), r.top - 4f, label)
        for (d in listOf(1, 10, 20, count)) c.drawText("$d", r.left + (d - 1) * slot + slot * 0.3f, r.bottom + 10f, label)
    }
}
