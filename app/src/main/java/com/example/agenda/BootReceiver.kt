package com.example.agenda

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.MemoryRepository
import com.example.data.RaphaelDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == "android.intent.action.QUICKBOOT_POWERON") {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val db = RaphaelDatabase.getInstance(context)
                    val repo = MemoryRepository(db.memoryDao())
                    val secretaria = RaphaelSecretaria(context, repo)
                    secretaria.rescheduleAllUpcoming()
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
