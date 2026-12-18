package com.example.core

import com.example.data.AgendaEventEntity
import com.example.data.TaskEntity

data class DeviceTelemetry(
    val batteryPercent: Int,
    val isCharging: Boolean,
    val networkStatus: String,
    val wifiConnected: Boolean,
    val deviceModel: String,
    val manufacturer: String,
    val androidVersion: String,
    val sdkInt: Int,
    val dateFormatted: String,
    val timeFormatted: String
)

data class InstalledAppInfo(
    val label: String,
    val packageName: String,
    val activityName: String = ""
)

data class ContactMatch(
    val name: String,
    val phoneNumber: String
)

data class CapturedNotification(
    val key: String,
    val appName: String,
    val packageName: String,
    val title: String,
    val text: String,
    val timestamp: Long,
    val isImportant: Boolean
)

data class PendingSensitiveAction(
    val id: String,
    val title: String,
    val description: String,
    val actionType: SensitiveActionType,
    val target: String,
    val payload: String = ""
)

enum class SensitiveActionType {
    DIAL_CALL,
    PREPARE_SMS
}

data class ActionExecutionResult(
    val success: Boolean,
    val message: String,
    val requiresPermission: String? = null
)

interface DeviceController {
    fun getTelemetry(): DeviceTelemetry
    fun listLaunchableApps(): List<InstalledAppInfo>
    fun openAppByNameOrPackage(query: String): ActionExecutionResult
    fun openSystemSettings(section: String): ActionExecutionResult
    fun openCamera(): ActionExecutionResult
    fun openGallery(): ActionExecutionResult
    fun openBrowser(url: String? = null): ActionExecutionResult
    fun openYouTube(query: String? = null): ActionExecutionResult
    fun openPhoneDialer(number: String? = null): ActionExecutionResult
    fun prepareSms(number: String, body: String): ActionExecutionResult
    fun openCalendar(): ActionExecutionResult
    fun openClockOrAlarms(): ActionExecutionResult
    fun setSystemAlarm(hour: Int, minute: Int, label: String): ActionExecutionResult
    fun setSystemTimer(seconds: Int, label: String): ActionExecutionResult
    fun openAppCategoryOrAlias(category: String, vararg aliases: String): ActionExecutionResult
    fun isIgnoringBatteryOptimizations(): Boolean
    fun openBatteryOptimizationSettings(): ActionExecutionResult
    fun searchContacts(query: String): Pair<List<ContactMatch>, ActionExecutionResult>
    fun hasPermission(permission: String): Boolean
    fun openAppPermissionSettings(): ActionExecutionResult
    fun openNotificationAccessSettings(): ActionExecutionResult
    fun openExactAlarmSettings(): ActionExecutionResult
}

interface SecretaryManager {
    suspend fun createAgendaEvent(
        title: String,
        description: String,
        location: String,
        triggerAtMillis: Long,
        notify5MinBefore: Boolean = true,
        isAlarm: Boolean = false
    ): AgendaEventEntity

    suspend fun toggleEventCompleted(event: AgendaEventEntity)
    suspend fun deleteAgendaEvent(event: AgendaEventEntity)
    suspend fun rescheduleAllUpcoming()
    suspend fun createTask(title: String, notes: String = "", priority: Int = 2, dueMillis: Long? = null): TaskEntity
    suspend fun toggleTaskCompleted(task: TaskEntity)
    suspend fun deleteTask(task: TaskEntity)
    suspend fun summarizeTodaySchedule(): String
}

interface MapsNavigator {
    fun searchPlaceOrCity(query: String): ActionExecutionResult
    fun navigateTo(destination: String): ActionExecutionResult
}

interface NotificationReader {
    fun isNotificationAccessEnabled(): Boolean
    fun getCapturedNotifications(): List<CapturedNotification>
    fun summarizeNotifications(): String
    fun clearCapturedNotifications()
}
