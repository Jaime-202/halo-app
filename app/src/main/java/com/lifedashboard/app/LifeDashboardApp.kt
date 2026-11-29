package com.lifedashboard.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.WorkManager
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.launch

/**
 * Application class.
 *
 * Implementa [Configuration.Provider] para que WorkManager use
 * HiltWorkerFactory — esto es OBLIGATORIO para inyectar dependencias
 * en Workers con @HiltWorker.
 */
@HiltAndroidApp
class LifeDashboardApp : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var foodCatalog: dagger.Lazy<com.lifedashboard.data.remote.food.FoodCatalogService>

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .setMinimumLoggingLevel(android.util.Log.DEBUG)
            .build()

    override fun onCreate() {
        super.onCreate()
        com.lifedashboard.core.crash.CrashReporter.install(this)
        // Precargar catálogos de comida cuando la app ya se ha mostrado
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            kotlinx.coroutines.delay(2_000)
            try { foodCatalog.get().warmUp() } catch (_: Exception) { }
        }
        watchDayChange()
        try {
            WorkManager.initialize(this, workManagerConfiguration)
        } catch (e: Exception) {
            // Continuar si ya está inicializado por otra vía
        }
    }

    /** Mantiene [com.lifedashboard.core.util.Today] al día: medianoche, cambio de hora y de zona. */
    private fun watchDayChange() {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context?, i: android.content.Intent?) = com.lifedashboard.core.util.Today.refresh()
        }
        val filter = android.content.IntentFilter().apply {
            addAction(android.content.Intent.ACTION_DATE_CHANGED)
            addAction(android.content.Intent.ACTION_TIME_CHANGED)
            addAction(android.content.Intent.ACTION_TIMEZONE_CHANGED)
        }
        androidx.core.content.ContextCompat.registerReceiver(this, receiver, filter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        // Respaldo: algunos fabricantes retrasan el aviso de cambio de fecha
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
            while (true) {
                val now = java.time.LocalDateTime.now()
                val next = now.toLocalDate().plusDays(1).atStartOfDay().plusSeconds(1)
                kotlinx.coroutines.delay(java.time.Duration.between(now, next).toMillis().coerceAtLeast(1_000))
                com.lifedashboard.core.util.Today.refresh()
            }
        }
    }
}
