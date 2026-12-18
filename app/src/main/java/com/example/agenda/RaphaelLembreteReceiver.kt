package com.example.agenda

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

class RaphaelLembreteReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        RaphaelSecretaria.ensureNotificationChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val eventId = intent.getLongExtra(RaphaelSecretaria.EXTRA_EVENT_ID, 0L)
        val title = intent.getStringExtra(RaphaelSecretaria.EXTRA_EVENT_TITLE) ?: "Lembrete Raphael"
        val desc = intent.getStringExtra(RaphaelSecretaria.EXTRA_EVENT_DESC) ?: "Compromisso dentro de 5 minutos."

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            context,
            eventId.toInt() + 1000,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, RaphaelSecretaria.CHANNEL_AGENDA_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Aviso Prévio (5 min): $title")
            .setContentText(desc)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentPi)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify((eventId * 10 + 2).toInt(), notification)
    }
}
