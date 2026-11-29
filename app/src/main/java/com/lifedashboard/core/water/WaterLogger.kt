package com.lifedashboard.core.water

import android.content.Context
import com.lifedashboard.core.health.HealthConnectWriter
import com.lifedashboard.data.local.dao.WaterIntakeDao
import com.lifedashboard.data.local.entity.WaterIntakeEntity
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.ZoneId

/** Un único sitio para apuntar agua: app, widget, notificación y ajustes rápidos. */
object WaterLogger {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps { fun waterIntakeDao(): WaterIntakeDao }

    private fun dao(context: Context) = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java).waterIntakeDao()

    /** Apunta [ml] en el día indicado (hoy por defecto) y actualiza widgets y Health Connect. */
    suspend fun add(context: Context, ml: Int, day: LocalDate = com.lifedashboard.core.util.Today.date.value) {
        val dayMillis = day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val now = System.currentTimeMillis()
        dao(context).insert(WaterIntakeEntity(dateMillis = dayMillis, timestampMillis = now, amountMl = ml))
        com.lifedashboard.core.worker.WidgetUpdateWorker.updateAllWidgets(context)
        HealthConnectWriter.writeWater(context, ml, dayMillis, now)
    }

    suspend fun todayMl(context: Context): Int {
        val dayMillis = com.lifedashboard.core.util.Today.date.value.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return dao(context).getTotalForDay(dayMillis).first() ?: 0
    }
}
