package com.lifedashboard.core.health

import android.content.Context
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.MealType
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Volume
import com.lifedashboard.data.local.entity.MealEntryEntity
import com.lifedashboard.data.repository.UserPreferencesRepository
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlin.reflect.KClass

/**
 * Guarda en Health Connect lo que apuntas en Halo (comidas, peso y agua), si lo activas en
 * Ajustes. Cada registro lleva un identificador de Halo, así editar o borrar en Halo también
 * lo cambia en Health Connect y nunca se duplica. Si falla (sin permiso, sin Health Connect),
 * no pasa nada: Halo sigue funcionando igual.
 */
object HealthConnectWriter {
    private const val TAG = "HCWriter"

    val WRITE_PERMISSIONS = setOf(
        HealthPermission.getWritePermission(NutritionRecord::class),
        HealthPermission.getWritePermission(WeightRecord::class),
        HealthPermission.getWritePermission(HydrationRecord::class),
    )

    private suspend fun client(context: Context, type: KClass<out Record>): HealthConnectClient? {
        return try {
            if (!UserPreferencesRepository(context.applicationContext).userGoals.first().writeHealthConnect) return null
            if (HealthConnectClient.getSdkStatus(context) != HealthConnectClient.SDK_AVAILABLE) return null
            val c = HealthConnectClient.getOrCreate(context)
            if (HealthPermission.getWritePermission(type) !in c.permissionController.getGrantedPermissions()) null else c
        } catch (e: Exception) { null }
    }

    private fun meta(id: String) = Metadata(
        clientRecordId = id,
        clientRecordVersion = System.currentTimeMillis(),
        recordingMethod = Metadata.RECORDING_METHOD_MANUAL_ENTRY,
    )

    private val zone get() = ZoneId.systemDefault()
    private fun offset(t: Instant) = zone.rules.getOffset(t)

    /** Hora de la comida: la del registro si fue ese día; si no, la típica del momento. */
    private fun mealInstant(m: MealEntryEntity): Instant {
        val day = Instant.ofEpochMilli(m.dateMillis).atZone(zone).toLocalDate()
        val created = Instant.ofEpochMilli(m.createdAt).atZone(zone)
        if (created.toLocalDate() == day) return created.toInstant()
        val t = when (m.mealType) {
            "DESAYUNO" -> LocalTime.of(8, 30); "COMIDA" -> LocalTime.of(14, 30); "MERIENDA" -> LocalTime.of(18, 0)
            "CENA" -> LocalTime.of(21, 0); else -> LocalTime.of(12, 0)
        }
        return day.atTime(t).atZone(zone).toInstant()
    }

    private fun mealType(t: String) = when (t) {
        "DESAYUNO" -> MealType.MEAL_TYPE_BREAKFAST
        "COMIDA" -> MealType.MEAL_TYPE_LUNCH
        "CENA" -> MealType.MEAL_TYPE_DINNER
        "MERIENDA", "SNACK" -> MealType.MEAL_TYPE_SNACK
        else -> MealType.MEAL_TYPE_UNKNOWN
    }

    fun mealRecord(m: MealEntryEntity): NutritionRecord {
        val start = mealInstant(m)
        val end = start.plusSeconds(60)
        return NutritionRecord(
            startTime = start, startZoneOffset = offset(start), endTime = end, endZoneOffset = offset(end),
            name = m.name.take(100),
            mealType = mealType(m.mealType),
            energy = Energy.kilocalories(m.calories.toDouble().coerceAtLeast(0.0)),
            protein = Mass.grams(m.protein.toDouble().coerceAtLeast(0.0)),
            totalCarbohydrate = Mass.grams(m.carbs.toDouble().coerceAtLeast(0.0)),
            totalFat = Mass.grams(m.fat.toDouble().coerceAtLeast(0.0)),
            dietaryFiber = m.fiber.takeIf { it > 0f }?.let { Mass.grams(it.toDouble()) },
            sugar = m.sugar.takeIf { it > 0f }?.let { Mass.grams(it.toDouble()) },
            // Sal = sodio × 2,5
            sodium = m.salt.takeIf { it > 0f }?.let { Mass.grams(it / 2.5) },
            metadata = meta("halo-meal-${m.id}"),
        )
    }

    suspend fun writeMeals(context: Context, meals: List<MealEntryEntity>) {
        if (meals.isEmpty()) return
        val c = client(context, NutritionRecord::class) ?: return
        try { c.insertRecords(meals.filter { it.id > 0 }.map(::mealRecord)) } catch (e: Exception) { Log.w(TAG, "Comidas: ${e.message}") }
    }

    suspend fun deleteMeal(context: Context, id: Long) {
        val c = client(context, NutritionRecord::class) ?: return
        try { c.deleteRecords(NutritionRecord::class, emptyList(), listOf("halo-meal-$id")) } catch (e: Exception) { Log.w(TAG, "Borrar comida: ${e.message}") }
    }

    suspend fun writeWeight(context: Context, id: Long, kg: Float, timeMillis: Long) {
        val c = client(context, WeightRecord::class) ?: return
        val t = Instant.ofEpochMilli(timeMillis)
        try {
            c.insertRecords(listOf(WeightRecord(time = t, zoneOffset = offset(t), weight = Mass.kilograms(kg.toDouble()), metadata = meta("halo-weight-$id"))))
        } catch (e: Exception) { Log.w(TAG, "Peso: ${e.message}") }
    }

    suspend fun deleteWeight(context: Context, id: Long) {
        val c = client(context, WeightRecord::class) ?: return
        try { c.deleteRecords(WeightRecord::class, emptyList(), listOf("halo-weight-$id")) } catch (e: Exception) { Log.w(TAG, "Borrar peso: ${e.message}") }
    }

    /** Agua: un registro de 1 minuto con la cantidad bebida. */
    suspend fun writeWater(context: Context, ml: Int, dayMillis: Long, timestampMillis: Long) {
        val c = client(context, HydrationRecord::class) ?: return
        val day = Instant.ofEpochMilli(dayMillis).atZone(zone).toLocalDate()
        val ts = Instant.ofEpochMilli(timestampMillis)
        val start = if (ts.atZone(zone).toLocalDate() == day) ts else day.atTime(12, 0).atZone(zone).toInstant()
        val end = start.plusSeconds(60)
        try {
            c.insertRecords(listOf(HydrationRecord(startTime = start, startZoneOffset = offset(start), endTime = end, endZoneOffset = offset(end),
                volume = Volume.milliliters(ml.toDouble()), metadata = meta("halo-water-$timestampMillis"))))
        } catch (e: Exception) { Log.w(TAG, "Agua: ${e.message}") }
    }
}
