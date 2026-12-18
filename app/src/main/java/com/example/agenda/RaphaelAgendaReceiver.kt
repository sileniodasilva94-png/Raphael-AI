package com.example.agenda

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

class RaphaelAgendaReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        RaphaelSecretaria.ensureNotificationChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val eventId = intent.getLongExtra(RaphaelSecretaria.EXTRA_EVENT_ID, 0L)
        val title = intent.getStringExtra(RaphaelSecretaria.EXTRA_EVENT_TITLE) ?: "Agenda Raphael"
        val desc = intent.getStringExtra(RaphaelSecretaria.EXTRA_EVENT_DESC).orEmpty()
        val isAlarm = intent.getBooleanExtra(RaphaelSecretaria.EXTRA_IS_ALARM, false)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            context,
            eventId.toInt() + 2000,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val soundUri = if (isAlarm) {
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        } else {
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        }

        val notification = NotificationCompat.Builder(context, RaphaelSecretaria.CHANNEL_AGENDA_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(if (isAlarm) "Alarme Raphael: $title" else "Compromisso: $title")
            .setContentText(desc.ifBlank { "Hora programada atingida." })
            .setSound(soundUri)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentPi)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify((eventId * 10 + 1).toInt(), notification)
    }
}
