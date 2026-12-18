package com.example.agenda

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.R
import com.example.core.SecretaryManager
import com.example.data.AgendaEventEntity
import com.example.data.MemoryRepository
import com.example.data.TaskEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class RaphaelSecretaria(
    private val context: Context,
    private val repository: MemoryRepository
) : SecretaryManager {

    companion object {
        const val CHANNEL_AGENDA_ID = "raphael_agenda_channel"
        const val EXTRA_EVENT_ID = "extra_event_id"
        const val EXTRA_EVENT_TITLE = "extra_event_title"
        const val EXTRA_EVENT_DESC = "extra_event_desc"
        const val EXTRA_IS_ALARM = "extra_is_alarm"
        const val EXTRA_IS_PRE_ALERT = "extra_is_pre_alert"

        fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (nm.getNotificationChannel(CHANNEL_AGENDA_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_AGENDA_ID,
                        context.getString(R.string.agenda_channel_name),
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = context.getString(R.string.agenda_channel_desc)
                        enableVibration(true)
                    }
                    nm.createNotificationChannel(channel)
                }
            }
        }
    }

    init {
        ensureNotificationChannel(context)
    }

    override suspend fun createAgendaEvent(
        title: String,
        description: String,
        location: String,
        triggerAtMillis: Long,
        notify5MinBefore: Boolean,
        isAlarm: Boolean
    ): AgendaEventEntity {
        val entity = AgendaEventEntity(
            title = title.trim(),
            description = description.trim(),
            location = location.trim(),
            triggerAtMillis = triggerAtMillis,
            notify5MinBefore = notify5MinBefore,
            isAlarm = isAlarm,
            completed = false
        )
        val id = repository.upsertAgendaEvent(entity)
        val saved = entity.copy(id = id)
        scheduleEventAlarms(saved)
        return saved
    }

    override suspend fun toggleEventCompleted(event: AgendaEventEntity) {
        val updated = event.copy(completed = !event.completed)
        repository.updateAgendaEvent(updated)
        if (updated.completed) {
            cancelEventAlarms(updated.id)
        } else if (updated.triggerAtMillis > System.currentTimeMillis()) {
            scheduleEventAlarms(updated)
        }
    }

    override suspend fun deleteAgendaEvent(event: AgendaEventEntity) {
        cancelEventAlarms(event.id)
        repository.deleteAgendaEvent(event)
    }

    override suspend fun rescheduleAllUpcoming() {
        val now = System.currentTimeMillis()
        val upcoming = repository.getUpcomingEventsSnapshot(now)
        upcoming.forEach { scheduleEventAlarms(it) }
    }

    override suspend fun createTask(
        title: String,
        notes: String,
        priority: Int,
        dueMillis: Long?
    ): TaskEntity {
        val task = TaskEntity(
            title = title.trim(),
            notes = notes.trim(),
            priority = priority.coerceIn(1, 3),
            dueDateMillis = dueMillis
        )
        val id = repository.upsertTask(task)
        return task.copy(id = id)
    }

    override suspend fun toggleTaskCompleted(task: TaskEntity) {
        repository.updateTask(task.copy(completed = !task.completed))
    }

    override suspend fun deleteTask(task: TaskEntity) {
        repository.deleteTask(task)
    }

    override suspend fun summarizeTodaySchedule(): String {
        val events = repository.getUpcomingEventsSnapshot()
        val tasks = repository.getOpenTasksSnapshot()
        val calToday = Calendar.getInstance()
        val todayDay = calToday.get(Calendar.DAY_OF_YEAR)
        val todayYear = calToday.get(Calendar.YEAR)

        val todayEvents = events.filter { ev ->
            val c = Calendar.getInstance().apply { timeInMillis = ev.triggerAtMillis }
            c.get(Calendar.DAY_OF_YEAR) == todayDay && c.get(Calendar.YEAR) == todayYear
        }

        val timeFmt = SimpleDateFormat("HH:mm", Locale("pt", "PT"))
        return buildString {
            if (todayEvents.isEmpty()) {
                append("Não há compromissos pendentes agendados para hoje.")
            } else {
                append("Compromissos de hoje (${todayEvents.size}): ")
                append(todayEvents.joinToString("; ") { "${it.title} às ${timeFmt.format(Date(it.triggerAtMillis))}" })
                append(".")
            }
            if (tasks.isNotEmpty()) {
                append(" Tarefas pendentes (${tasks.size}): ")
                append(tasks.take(5).joinToString(", ") { it.title })
                append(".")
            } else {
                append(" Nenhuma tarefa pendente.")
            }
        }
    }

    fun scheduleEventAlarms(event: AgendaEventEntity) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val now = System.currentTimeMillis()

        if (event.triggerAtMillis > now) {
            val mainIntent = Intent(context, RaphaelAgendaReceiver::class.java).apply {
                putExtra(EXTRA_EVENT_ID, event.id)
                putExtra(EXTRA_EVENT_TITLE, event.title)
                putExtra(EXTRA_EVENT_DESC, event.description)
                putExtra(EXTRA_IS_ALARM, event.isAlarm)
            }
            val mainPi = PendingIntent.getBroadcast(
                context,
                (event.id * 10 + 1).toInt(),
                mainIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            setAlarmCompat(am, event.triggerAtMillis, mainPi)
        }

        val preTrigger = event.triggerAtMillis - 5 * 60_000L
        if (event.notify5MinBefore && preTrigger > now) {
            val preIntent = Intent(context, RaphaelLembreteReceiver::class.java).apply {
                putExtra(EXTRA_EVENT_ID, event.id)
                putExtra(EXTRA_EVENT_TITLE, event.title)
                putExtra(EXTRA_EVENT_DESC, "Começa dentro de 5 minutos.")
                putExtra(EXTRA_IS_PRE_ALERT, true)
            }
            val prePi = PendingIntent.getBroadcast(
                context,
                (event.id * 10 + 2).toInt(),
                preIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            setAlarmCompat(am, preTrigger, prePi)
        }
    }

    private fun cancelEventAlarms(eventId: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val mainPi = PendingIntent.getBroadcast(
            context,
            (eventId * 10 + 1).toInt(),
            Intent(context, RaphaelAgendaReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val prePi = PendingIntent.getBroadcast(
            context,
            (eventId * 10 + 2).toInt(),
            Intent(context, RaphaelLembreteReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        am.cancel(mainPi)
        am.cancel(prePi)
    }

    private fun setAlarmCompat(am: AlarmManager, triggerAtMillis: Long, pendingIntent: PendingIntent) {
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            am.canScheduleExactAlarms()
        } else {
            true
        }
        if (canExact) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        }
    }
}
