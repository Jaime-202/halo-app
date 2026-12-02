package com.lifedashboard.presentation.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.action.clickable
import androidx.glance.appwidget.*
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.layout.*
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.lifedashboard.data.local.dao.HealthDao
import com.lifedashboard.data.local.dao.MealDao
import com.lifedashboard.data.local.dao.WeightDao
import com.lifedashboard.data.repository.UserPreferencesRepository
import com.lifedashboard.domain.progress.WeightTrend
import com.lifedashboard.presentation.MainActivity
import com.lifedashboard.presentation.theme.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

private val es = Locale("es", "ES")
private fun cp(c: Color) = ColorProvider(c)
private val label = TextStyle(color = ColorProvider(TextMute), fontSize = 9.sp, fontFamily = FontFamily.Monospace)

@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
interface ExtraWidgetEntryPoint {
    fun healthDao(): HealthDao
    fun mealDao(): MealDao
    fun weightDao(): WeightDao
    fun userPreferences(): UserPreferencesRepository
}

/** Abre la app con un atajo (añadir comida, pesarme, progreso…). */
private fun open(context: Context, shortcut: String) = actionStartActivity(
    Intent(context, MainActivity::class.java).setAction("com.lifedashboard.SHORTCUT").putExtra("halo.shortcut", shortcut)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
)

private fun GlanceModifier.card() = this.fillMaxSize().background(cp(Obsidian)).cornerRadius(24.dp).padding(14.dp)

/** Barra horizontal dibujada como imagen (Glance no admite anchos proporcionales). */
private fun barBitmap(segments: List<Pair<Float, Color>>, total: Float, w: Int = 600, h: Int = 26): Bitmap {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.color = Line.toArgb(); c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), h / 2f, h / 2f, p)
    var x = 0f
    segments.forEach { (v, col) ->
        val ww = (v / total.coerceAtLeast(0.01f)).coerceIn(0f, 1f) * w
        if (ww > 0f) { p.color = col.toArgb(); c.drawRoundRect(RectF(x, 0f, (x + ww).coerceAtMost(w.toFloat()), h.toFloat()), h / 2f, h / 2f, p) }
        x += ww
    }
    return bmp
}

// ─── Comida: lo que te queda y los macros ────────────────────────────────────

class HaloMacrosWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val d = withContext(Dispatchers.IO) {
            try {
                val ep = EntryPointAccessors.fromApplication(context.applicationContext, ExtraWidgetEntryPoint::class.java)
                val g = ep.userPreferences().userGoals.first()
                val zone = ZoneId.systemDefault(); val today = LocalDate.now()
                val meals = ep.mealDao().getMealsForDay(today.atStartOfDay(zone).toInstant().toEpochMilli(), today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1)
                fun sum(f: (com.lifedashboard.data.local.entity.MealEntryEntity) -> Float) = meals.sumOf { f(it).toDouble() }.toFloat()
                listOf(sum { it.calories }, g.caloriesTarget, sum { it.protein }, g.proteinTargetGrams, sum { it.carbs }, g.carbsTargetGrams, sum { it.fat }, g.fatTargetGrams)
            } catch (e: Exception) { List(8) { 0f } }
        }
        val (kcal, kcalT, p, pT, c, cT) = d.take(6).let { Six(it[0], it[1], it[2], it[3], it[4], it[5]) }
        val f = d[6]; val fT = d[7]
        provideContent {
            Column(GlanceModifier.card().clickable(open(context, "add_food"))) {
                Text("TE QUEDAN", style = label)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${(kcalT - kcal).roundToInt().coerceAtLeast(0)}", style = TextStyle(color = cp(TextHigh), fontSize = 24.sp, fontWeight = FontWeight.Medium))
                    Text(" kcal", style = TextStyle(color = cp(TextMute), fontSize = 12.sp))
                }
                Spacer(GlanceModifier.height(6.dp))
                Macro("Proteína", p, pT, Ion); Macro("Hidratos", c, cT, Flux); Macro("Grasa", f, fT, Ember)
            }
        }
    }

    private data class Six(val a: Float, val b: Float, val c: Float, val d: Float, val e: Float, val f: Float)

    @Composable
    private fun Macro(name: String, v: Float, t: Float, color: Color) {
        Column(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp)) {
            Row(GlanceModifier.fillMaxWidth()) {
                Text(name, style = TextStyle(color = cp(TextMute), fontSize = 11.sp), modifier = GlanceModifier.defaultWeight())
                Text("${v.roundToInt()}/${t.roundToInt()} g", style = TextStyle(color = cp(TextHigh), fontSize = 11.sp, fontFamily = FontFamily.Monospace))
            }
            Image(ImageProvider(barBitmap(listOf(v to color), t, h = 14)), contentDescription = null, modifier = GlanceModifier.fillMaxWidth().height(5.dp))
        }
    }
}

// ─── Sueño de anoche ────────────────────────────────────────────────────────

class HaloSleepWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val h = withContext(Dispatchers.IO) {
            try {
                val ep = EntryPointAccessors.fromApplication(context.applicationContext, ExtraWidgetEntryPoint::class.java)
                val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                ep.healthDao().getHealthForDay(start) to ep.userPreferences().userGoals.first().sleepTargetHours
            } catch (e: Exception) { null to 8f }
        }
        val (day, target) = h
        val hours = day?.sleepHours ?: 0f
        val deep = day?.sleepDeepHours ?: 0f; val rem = day?.sleepRemHours ?: 0f
        val light = (hours - deep - rem).coerceAtLeast(0f)
        fun clock(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalTime().let { "%02d:%02d".format(it.hour, it.minute) }
        provideContent {
            Column(GlanceModifier.card().clickable(open(context, "progress_sleep"))) {
                Text("ANOCHE", style = label)
                Text(if (hours > 0f) "${hours.toInt()} h ${"%02d".format(((hours - hours.toInt()) * 60).roundToInt().coerceAtMost(59))}" else "—",
                    style = TextStyle(color = cp(if (hours >= target - 0.25f) Ion else TextHigh), fontSize = 24.sp, fontWeight = FontWeight.Medium))
                if (day != null && day.sleepStartMillis > 0 && day.sleepEndMillis > day.sleepStartMillis)
                    Text("${clock(day.sleepStartMillis)} – ${clock(day.sleepEndMillis)}", style = TextStyle(color = cp(TextMute), fontSize = 11.sp, fontFamily = FontFamily.Monospace))
                Spacer(GlanceModifier.height(8.dp))
                if (deep + rem > 0f) {
                    Image(ImageProvider(barBitmap(listOf(deep to Flux, rem to Color(0xFFB4C6FF), light to Flux.copy(alpha = 0.35f)), hours)), contentDescription = "Fases del sueño",
                        modifier = GlanceModifier.fillMaxWidth().height(8.dp))
                    Spacer(GlanceModifier.height(4.dp))
                    Text("Profundo ${"%.1f".format(es, deep)} · REM ${"%.1f".format(es, rem)} h", style = TextStyle(color = cp(TextMute), fontSize = 10.sp))
                } else Text("Objetivo ${"%.0f".format(es, target)} h", style = TextStyle(color = cp(TextMute), fontSize = 10.sp))
            }
        }
    }
}

// ─── Peso con tendencia ─────────────────────────────────────────────────────

class HaloWeightWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = withContext(Dispatchers.IO) {
            try {
                val ep = EntryPointAccessors.fromApplication(context.applicationContext, ExtraWidgetEntryPoint::class.java)
                val zone = ZoneId.systemDefault()
                ep.weightDao().getAllWeights().map { Instant.ofEpochMilli(it.dateMillis).atZone(zone).toLocalDate() to it.weightKg }
            } catch (e: Exception) { emptyList() }
        }
        val today = LocalDate.now()
        val trend = WeightTrend.trend(data, today)
        val outlook = WeightTrend.outlook(trend, null, today)
        val last30 = trend.filter { !it.date.isBefore(today.minusDays(30)) }
        provideContent {
            Column(GlanceModifier.card().clickable(open(context, "progress_weight"))) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Column(GlanceModifier.defaultWeight()) {
                        Text("PESO · TENDENCIA", style = label)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(outlook?.let { "%.1f".format(es, it.trendKg) } ?: "—", style = TextStyle(color = cp(TextHigh), fontSize = 24.sp, fontWeight = FontWeight.Medium))
                            Text(" kg", style = TextStyle(color = cp(TextMute), fontSize = 12.sp))
                        }
                        outlook?.weeklyRateKg?.let { r ->
                            Text("${if (r > 0) "+" else "−"}${"%.1f".format(es, kotlin.math.abs(r))} kg/sem", style = TextStyle(color = cp(Ion), fontSize = 11.sp))
                        }
                    }
                    Text("+ Pesarme", style = TextStyle(color = cp(Obsidian), fontSize = 11.sp, fontWeight = FontWeight.Medium),
                        modifier = GlanceModifier.background(cp(Ion)).cornerRadius(12.dp).padding(horizontal = 10.dp, vertical = 5.dp).clickable(open(context, "weight")))
                }
                Spacer(GlanceModifier.height(6.dp))
                if (last30.size >= 2) Image(ImageProvider(spark(last30)), contentDescription = "Peso de los últimos 30 días", modifier = GlanceModifier.fillMaxWidth().defaultWeight())
            }
        }
    }

    private fun spark(pts: List<com.lifedashboard.domain.progress.TrendPoint>, w: Int = 600, h: Int = 160): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val vals = pts.flatMap { listOfNotNull(it.raw, it.trend) }
        val lo = vals.min() - 0.2f; val hi = vals.max() + 0.2f
        val d0 = pts.first().date.toEpochDay(); val span = (pts.last().date.toEpochDay() - d0).coerceAtLeast(1)
        fun x(d: LocalDate) = (d.toEpochDay() - d0).toFloat() / span * (w - 12) + 6
        fun y(v: Float) = h - 6 - (v - lo) / (hi - lo) * (h - 12)
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TextMute.toArgb() }
        pts.forEach { p -> p.raw?.let { c.drawCircle(x(p.date), y(it), 5f, dot) } }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ion.toArgb(); style = Paint.Style.STROKE; strokeWidth = 6f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val path = Path()
        pts.filter { it.raw != null || it == pts.last() }.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(p.date), y(p.trend)) else path.lineTo(x(p.date), y(p.trend)) }
        c.drawPath(path, line)
        return bmp
    }
}

class HaloMacrosWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = HaloMacrosWidget() }
class HaloSleepWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = HaloSleepWidget() }
class HaloWeightWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = HaloWeightWidget() }
