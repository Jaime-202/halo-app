package com.lifedashboard.presentation.tile

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.lifedashboard.core.water.WaterLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** Botón "Agua" en los ajustes rápidos: cada toque suma 250 ml. */
class WaterTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onStartListening() {
        super.onStartListening()
        scope.launch { refresh() }
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            withContext(Dispatchers.IO) { WaterLogger.add(applicationContext, 250) }
            refresh()
        }
    }

    private suspend fun refresh() {
        val ml = withContext(Dispatchers.IO) { try { WaterLogger.todayMl(applicationContext) } catch (e: Exception) { 0 } }
        val tile = qsTile ?: return
        tile.label = "+250 ml de agua"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = "Hoy %.1f L".format(Locale("es", "ES"), ml / 1000f)
        tile.state = Tile.STATE_ACTIVE
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
