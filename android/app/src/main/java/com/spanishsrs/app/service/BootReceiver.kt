package com.spanishsrs.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.spanishsrs.app.SpanishSrsApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? SpanishSrsApp ?: return@launch
                val snap = app.preferences.getSnapshot()
                if (snap.config.gateEnabled) {
                    UnlockMonitorService.start(context)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
