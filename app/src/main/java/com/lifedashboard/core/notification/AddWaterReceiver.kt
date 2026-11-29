package com.lifedashboard.core.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.lifedashboard.core.water.WaterLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Botones "+250 ml" y "+500 ml" del aviso de agua: suman sin abrir la app. */
class AddWaterReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ml = intent.getIntExtra(EXTRA_ML, 250)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                WaterLogger.add(context, ml)
                NotificationManagerCompat.from(context).cancel(NotificationHelper.NOTIFICATION_WATER_ID)
            } finally { pending.finish() }
        }
    }

    companion object { const val EXTRA_ML = "ml" }
}
