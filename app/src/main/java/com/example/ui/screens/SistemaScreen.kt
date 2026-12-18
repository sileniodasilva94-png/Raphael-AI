package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.config.AiProviderType
import com.example.config.HologramThemePalette
import com.example.config.RaphaelSettings
import com.example.config.VoiceCaptureMode
import com.example.core.ActionExecutionResult
import com.example.core.CapturedNotification
import com.example.core.DeviceTelemetry
import com.example.core.InstalledAppInfo
import com.example.data.MemoryEntity
import com.example.system.RaphaelControleAndroid
import com.example.ui.theme.AbyssalVoid
import com.example.ui.theme.DeepSpaceSurface
import com.example.ui.theme.ElevatedHoloSurface
import com.example.ui.theme.HoloAmber
import com.example.ui.theme.HoloEmerald
import com.example.ui.theme.HoloPanelBorder

enum class SistemaSection(val label: String) {
    MEMORIA("Memória"),
    CONTROLOS("Controlos"),
    DISPOSITIVO("Dispositivo"),
    PERMISSOES("Permissões"),
    CONFIGURACOES("Configurações")
}

@Composable
fun SistemaScreen(
    settings: RaphaelSettings,
    memories: List<MemoryEntity>,
    telemetry: DeviceTelemetry,
    installedApps: List<InstalledAppInfo>,
    notifications: List<CapturedNotification>,
    deviceController: RaphaelControleAndroid,
    onSaveMemory: (String, String, String, Int, MemoryEntity?) -> Unit,
    onDeleteMemory: (MemoryEntity) -> Unit,
    onExecuteDeviceAction: (() -> ActionExecutionResult) -> Unit,
    onRefreshTelemetry: () -> Unit,
    onRequestPermission: (String) -> Unit,
    onUpdateUserTitle: (String) -> Unit,
    onUpdateLanguage: (String) -> Unit,
    onUpdateProvider: (AiProviderType) -> Unit,
    onUpdatePollinations: (String, String, String) -> Unit,
    onUpdateThirdParty: (String, String, String, String) -> Unit,
    onUpdateVoiceTuning: (Float, Float, Boolean, Boolean, Boolean) -> Unit,
    onUpdateVoiceCaptureMode: (VoiceCaptureMode) -> Unit,
    onUpdatePalette: (HologramThemePalette) -> Unit,
    onUpdateConfirmSensitive: (Boolean) -> Unit,
    onUpdateShowInstallBanner: (Boolean) -> Unit
) {
    var section by remember { mutableStateOf(SistemaSection.MEMORIA) }

    BackHandler(enabled = section != SistemaSection.MEMORIA) {
        section = SistemaSection.MEMORIA
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(AbyssalVoid, DeepSpaceSurface, AbyssalVoid)))
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(
                text = "SISTEMA & NÚCLEO ANDROID",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Memória persistente, controlo do dispositivo, permissões e provedores IA",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(SistemaSection.entries) { item ->
                FilterChip(
                    selected = section == item,
                    onClick = { section = item },
                    label = { Text(item.label) },
                    modifier = Modifier.testTag("sistema_tab_${item.name.lowercase()}")
                )
            }
        }

        when (section) {
            SistemaSection.MEMORIA -> MemorySubView(
                memories = memories,
                onSave = onSaveMemory,
                onDelete = onDeleteMemory
            )

            SistemaSection.CONTROLOS -> ControlsSubView(
                installedApps = installedApps,
                notifications = notifications,
                deviceController = deviceController,
                onExecute = onExecuteDeviceAction
            )

            SistemaSection.DISPOSITIVO -> DeviceSubView(
                telemetry = telemetry,
                onRefresh = onRefreshTelemetry
            )

            SistemaSection.PERMISSOES -> PermissionsSubView(
                deviceController = deviceController,
                onRequestPermission = onRequestPermission,
                onExecute = onExecuteDeviceAction
            )

            SistemaSection.CONFIGURACOES -> SettingsSubView(
                settings = settings,
                onUpdateUserTitle = onUpdateUserTitle,
                onUpdateLanguage = onUpdateLanguage,
                onUpdateProvider = onUpdateProvider,
                onUpdatePollinations = onUpdatePollinations,
                onUpdateThirdParty = onUpdateThirdParty,
                onUpdateVoiceTuning = onUpdateVoiceTuning,
                onUpdateVoiceCaptureMode = onUpdateVoiceCaptureMode,
                onUpdatePalette = onUpdatePalette,
                onUpdateConfirmSensitive = onUpdateConfirmSensitive,
                onUpdateShowInstallBanner = onUpdateShowInstallBanner
            )
        }
    }
}

@Composable
private fun MemorySubView(
    memories: List<MemoryEntity>,
    onSave: (String, String, String, Int, MemoryEntity?) -> Unit,
    onDelete: (MemoryEntity) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var editingMemory by remember { mutableStateOf<MemoryEntity?>(null) }
    var showDialog by remember { mutableStateOf(false) }

    val filtered = remember(memories, query) {
        if (query.isBlank()) memories
        else memories.filter {
            it.title.contains(query, ignoreCase = true) ||
                it.content.contains(query, ignoreCase = true) ||
                it.category.contains(query, ignoreCase = true)
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Pesquisar memória persistente...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        editingMemory = null
                        showDialog = true
                    },
                    modifier = Modifier
                        .height(54.dp)
                        .testTag("add_memory_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Nova memória")
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                EmptyHoloPlaceholder(
                    icon = Icons.Default.Memory,
                    message = "Nenhuma memória encontrada. Limpar o chat nunca apaga a memória persistente."
                )
            }
        } else {
            items(filtered, key = { it.id }) { mem ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = ElevatedHoloSurface),
                    border = BorderStroke(1.dp, HoloPanelBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${mem.category} • IMPORTÂNCIA ${mem.importance}/5",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(text = mem.title, style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = mem.content,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = {
                            editingMemory = mem
                            showDialog = true
                        }) {
                            Icon(Icons.Default.Edit, contentDescription = "Editar memória")
                        }
                        IconButton(onClick = { onDelete(mem) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Eliminar memória")
                        }
                    }
                }
            }
        }
    }

    if (showDialog) {
        MemoryEditorDialog(
            existing = editingMemory,
            onDismiss = { showDialog = false },
            onConfirm = { cat, title, content, imp ->
                onSave(cat, title, content, imp, editingMemory)
                showDialog = false
            }
        )
    }
}

@Composable
private fun MemoryEditorDialog(
    existing: MemoryEntity?,
    onDismiss: () -> Unit,
    onConfirm: (String, String, String, Int) -> Unit
) {
    var category by remember { mutableStateOf(existing?.category ?: "PREFERENCIA") }
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var content by remember { mutableStateOf(existing?.content ?: "") }
    var importance by remember { mutableIntStateOf(existing?.importance ?: 4) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ElevatedHoloSurface,
        title = { Text(if (existing == null) "Nova Memória" else "Editar Memória") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("PREFERENCIA", "INSTRUCAO", "PROJETO", "FATO")) { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat) }
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Informação a reter") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..5).forEach { level ->
                        FilterChip(
                            selected = importance == level,
                            onClick = { importance = level },
                            label = { Text("$level") }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(category, title, content, importance) },
                enabled = title.isNotBlank() && content.isNotBlank()
            ) { Text("Guardar") }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
private fun ControlsSubView(
    installedApps: List<InstalledAppInfo>,
    notifications: List<CapturedNotification>,
    deviceController: RaphaelControleAndroid,
    onExecute: (() -> ActionExecutionResult) -> Unit
) {
    var appFilter by remember { mutableStateOf("") }
    val filteredApps = remember(installedApps, appFilter) {
        if (appFilter.isBlank()) installedApps.take(16)
        else installedApps.filter { it.label.contains(appFilter, ignoreCase = true) }.take(20)
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Text(
                text = "ATALHOS AUTORIZADOS ANDROID",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(6.dp))
            val actions = listOf(
                Triple("Câmara", Icons.Default.CameraAlt) { deviceController.openCamera() },
                Triple("Galeria", Icons.Default.PhotoLibrary) { deviceController.openGallery() },
                Triple("Navegador", Icons.Default.Language) { deviceController.openBrowser() },
                Triple("YouTube", Icons.Default.PlayCircle) { deviceController.openYouTube() },
                Triple("Telefone", Icons.Default.Phone) { deviceController.openPhoneDialer() },
                Triple("Calendário", Icons.Default.CalendarMonth) { deviceController.openCalendar() },
                Triple("Wi-Fi", Icons.Default.Wifi) { deviceController.openSystemSettings("wifi") },
                Triple("Bluetooth", Icons.Default.Bluetooth) { deviceController.openSystemSettings("bluetooth") },
                Triple("Definições", Icons.Default.Settings) { deviceController.openSystemSettings("main") }
            )
            actions.chunked(3).forEach { rowItems ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEach { (label, icon, act) ->
                        OutlinedButton(
                            onClick = { onExecute(act) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(icon, contentDescription = label, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(label, maxLines = 1)
                        }
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "NOTIFICAÇÕES AUTORIZADAS (${notifications.size})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }

        if (!deviceController.isNotificationListenerEnabled()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ElevatedHoloSurface),
                    border = BorderStroke(1.dp, HoloAmber.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Ative o acesso às notificações para o RAPHAEL ler e resumir alertas importantes.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(onClick = { onExecute { deviceController.openNotificationAccessSettings() } }) {
                            Text("Autorizar")
                        }
                    }
                }
            }
        } else if (notifications.isEmpty()) {
            item {
                EmptyHoloPlaceholder(
                    icon = Icons.Default.Notifications,
                    message = "Leitor autorizado e ativo. Novas notificações aparecerão aqui."
                )
            }
        } else {
            items(notifications.take(6), key = { it.key }) { n ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = ElevatedHoloSurface),
                    border = BorderStroke(1.dp, if (n.isImportant) HoloAmber else HoloPanelBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "${n.appName} ${if (n.isImportant) "• PRIORITÁRIA" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (n.isImportant) HoloAmber else MaterialTheme.colorScheme.primary
                        )
                        Text(text = n.title, style = MaterialTheme.typography.titleMedium)
                        Text(text = n.text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "APLICAÇÕES INSTALADAS (${installedApps.size})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            OutlinedTextField(
                value = appFilter,
                onValueChange = { appFilter = it },
                label = { Text("Filtrar aplicação...") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            )
        }

        items(filteredApps, key = { it.packageName }) { app ->
            Card(
                onClick = { onExecute { deviceController.openAppByNameOrPackage(app.packageName) } },
                colors = CardDefaults.cardColors(containerColor = ElevatedHoloSurface),
                border = BorderStroke(1.dp, HoloPanelBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = app.label, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = app.packageName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text("Abrir", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun DeviceSubView(
    telemetry: DeviceTelemetry,
    onRefresh: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "TELEMETRIA EM TEMPO REAL",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                OutlinedButton(onClick = onRefresh) {
                    Icon(Icons.Default.Refresh, contentDescription = "Atualizar telemetria", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Atualizar")
                }
            }
        }

        item {
            val rows = listOf(
                Triple("Dispositivo", "${telemetry.manufacturer} ${telemetry.deviceModel}", Icons.Default.PhoneAndroid),
                Triple("Sistema", "Android ${telemetry.androidVersion} (API ${telemetry.sdkInt})", Icons.Default.Settings),
                Triple("Bateria", "${telemetry.batteryPercent}% (${if (telemetry.isCharging) "A carregar" else "Em uso"})", Icons.Default.BatteryChargingFull),
                Triple("Conectividade", telemetry.networkStatus, Icons.Default.Wifi),
                Triple("Data e Hora", "${telemetry.dateFormatted} • ${telemetry.timeFormatted}", Icons.Default.CalendarMonth)
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { (label, value, icon) ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ElevatedHoloSurface),
                        border = BorderStroke(1.dp, HoloPanelBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(value, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionsSubView(
    deviceController: RaphaelControleAndroid,
    onRequestPermission: (String) -> Unit,
    onExecute: (() -> ActionExecutionResult) -> Unit
) {
    val permissionRows = buildList {
        add(Triple("Microfone (Escuta Contínua)", deviceController.hasPermission(Manifest.permission.RECORD_AUDIO)) {
            onRequestPermission(Manifest.permission.RECORD_AUDIO)
        })
        add(Triple("Execução Contínua (Ecrã Bloqueado / Sem Otimização de Bateria)", deviceController.isIgnoringBatteryOptimizations()) {
            onExecute { deviceController.openBatteryOptimizationSettings() }
        })
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Triple("Notificações e Alertas", deviceController.hasPermission(Manifest.permission.POST_NOTIFICATIONS)) {
                onRequestPermission(Manifest.permission.POST_NOTIFICATIONS)
            })
        }
        add(Triple("Alarmes Exatos (Agenda)", deviceController.canScheduleExactAlarms()) {
            onExecute { deviceController.openExactAlarmSettings() }
        })
        add(Triple("Leitura de Notificações", deviceController.isNotificationListenerEnabled()) {
            onExecute { deviceController.openNotificationAccessSettings() }
        })
        add(Triple("Contactos (Chamadas / SMS)", deviceController.hasPermission(Manifest.permission.READ_CONTACTS)) {
            onRequestPermission(Manifest.permission.READ_CONTACTS)
        })
        add(Triple("Localização Aproximada", deviceController.hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            onRequestPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
        })
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Text(
                text = "GESTÃO TRANSPARENTE DE AUTORIZAÇÕES",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        items(permissionRows) { (name, granted, action) ->
            Card(
                colors = CardDefaults.cardColors(containerColor = ElevatedHoloSurface),
                border = BorderStroke(1.dp, if (granted) HoloEmerald.copy(alpha = 0.5f) else HoloAmber.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = if (granted) HoloEmerald else HoloAmber
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (granted) "Autorizada" else "Pendente",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (granted) HoloEmerald else HoloAmber
                        )
                    }
                    if (!granted) {
                        Button(onClick = action) { Text("Configurar") }
                    }
                }
            }
        }
        item {
            OutlinedButton(
                onClick = { onExecute { deviceController.openAppPermissionSettings() } },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Abrir Definições Completas da Aplicação")
            }
        }
    }
}
