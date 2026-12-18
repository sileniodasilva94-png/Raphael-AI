package com.example.notifications

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.core.CapturedNotification
import com.example.core.NotificationReader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object RaphaelNotificationStore {
    private val _notifications = MutableStateFlow<List<CapturedNotification>>(emptyList())
    val notifications: StateFlow<List<CapturedNotification>> = _notifications.asStateFlow()

    fun addOrUpdate(item: CapturedNotification) {
        val current = _notifications.value.filterNot { it.key == item.key }
        _notifications.value = (listOf(item) + current).take(50)
    }

    fun removeByKey(key: String) {
        _notifications.value = _notifications.value.filterNot { it.key == key }
    }

    fun clear() {
        _notifications.value = emptyList()
    }

    fun isEnabled(context: Context): Boolean {
        val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            ?: return false
        val cn = ComponentName(context, RaphaelNotificationListenerService::class.java)
        return flat.split(":").any { it.equals(cn.flattenToString(), ignoreCase = true) }
    }
}

class RaphaelNotificationReaderImpl(private val context: Context) : NotificationReader {
    override fun isNotificationAccessEnabled(): Boolean =
        RaphaelNotificationStore.isEnabled(context)

    override fun getCapturedNotifications(): List<CapturedNotification> =
        RaphaelNotificationStore.notifications.value

    override fun summarizeNotifications(): String {
        val list = getCapturedNotifications()
        if (!isNotificationAccessEnabled()) {
            return "O acesso às notificações ainda não está ativado nas definições do Android."
        }
        if (list.isEmpty()) {
            return "Não existem novas notificações capturadas neste momento."
        }
        val important = list.filter { it.isImportant }
        val header = "Existem ${list.size} notificações recentes (${important.size} prioritárias):\n"
        val preview = list.take(5).joinToString("\n") { n ->
            val tag = if (n.isImportant) "[IMPORTANTE] " else ""
            "• $tag${n.appName}: ${n.title} — ${n.text.take(90)}"
        }
        return header + preview
    }

    override fun clearCapturedNotifications() {
        RaphaelNotificationStore.clear()
    }
}

class RaphaelNotificationListenerService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        if (sbn.packageName == packageName) return
        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val appLabel = runCatching {
            val ai = packageManager.getApplicationInfo(sbn.packageName, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(sbn.packageName)

        val lower = "$title $text ${sbn.packageName}".lowercase()
        val isImportant = sbn.notification.category in setOf(
            Notification.CATEGORY_CALL,
            Notification.CATEGORY_MESSAGE,
            Notification.CATEGORY_ALARM,
            Notification.CATEGORY_EVENT,
            Notification.CATEGORY_EMAIL
        ) || lower.contains("urgente") || lower.contains("banco") || lower.contains("reuni") || lower.contains("chamada")

        RaphaelNotificationStore.addOrUpdate(
            CapturedNotification(
                key = sbn.key,
                appName = appLabel,
                packageName = sbn.packageName,
                title = title.ifBlank { appLabel },
                text = text,
                timestamp = sbn.postTime,
                isImportant = isImportant
            )
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn ?: return
        RaphaelNotificationStore.removeByKey(sbn.key)
    }
}
