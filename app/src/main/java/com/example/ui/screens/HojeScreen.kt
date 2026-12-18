package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.data.AgendaEventEntity
import com.example.data.TaskEntity
import com.example.ui.theme.AbyssalVoid
import com.example.ui.theme.DeepSpaceSurface
import com.example.ui.theme.ElevatedHoloSurface
import com.example.ui.theme.HoloAmber
import com.example.ui.theme.HoloEmerald
import com.example.ui.theme.HoloPanelBorder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HojeScreen(
    events: List<AgendaEventEntity>,
    tasks: List<TaskEntity>,
    onCreateEvent: (title: String, desc: String, location: String, delayMin: Int, notify5Min: Boolean, isAlarm: Boolean) -> Unit,
    onToggleEvent: (AgendaEventEntity) -> Unit,
    onDeleteEvent: (AgendaEventEntity) -> Unit,
    onCreateTask: (title: String, notes: String, priority: Int) -> Unit,
    onToggleTask: (TaskEntity) -> Unit,
    onDeleteTask: (TaskEntity) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = AbyssalVoid,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = AbyssalVoid,
                modifier = Modifier.testTag("add_agenda_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Adicionar compromisso, alarme ou tarefa")
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(AbyssalVoid, DeepSpaceSurface, AbyssalVoid)))
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "HOJE • SECRETÁRIA PESSOAL",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "${events.count { !it.completed }} compromissos/alarmes ativos • ${tasks.count { !it.completed }} tarefas pendentes",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "AGENDA, LEMBRETES & ALARMES",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            if (events.isEmpty()) {
                item {
                    EmptyHoloPlaceholder(
                        icon = Icons.Default.Event,
                        message = "Sem compromissos ou alarmes agendados. Toque no botão + ou peça por voz: \"Lembra-me de reunir em 20 minutos\"."
                    )
                }
            } else {
                items(events, key = { "ev_${it.id}" }) { ev ->
                    AgendaEventCard(
                        event = ev,
                        onToggle = { onToggleEvent(ev) },
                        onDelete = { onDeleteEvent(ev) }
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "TAREFAS",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            if (tasks.isEmpty()) {
                item {
                    EmptyHoloPlaceholder(
                        icon = Icons.Default.TaskAlt,
                        message = "Nenhuma tarefa pendente. Adicione tarefas no botão + ou por comando de voz."
                    )
                }
            } else {
                items(tasks, key = { "task_${it.id}" }) { task ->
                    TaskCard(
                        task = task,
                        onToggle = { onToggleTask(task) },
                        onDelete = { onDeleteTask(task) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }

    if (showCreateDialog) {
        CreateAgendaOrTaskDialog(
            onDismiss = { showCreateDialog = false },
            onConfirmEvent = { title, desc, loc, delayMin, notify5, isAlarm ->
                onCreateEvent(title, desc, loc, delayMin, notify5, isAlarm)
                showCreateDialog = false
            },
            onConfirmTask = { title, notes, priority ->
                onCreateTask(title, notes, priority)
                showCreateDialog = false
            }
        )
    }
}

@Composable
private fun AgendaEventCard(
    event: AgendaEventEntity,
    onToggle: () -> Unit,
    onDelete: () -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("dd MMM • HH:mm", Locale("pt", "PT")) }
    Card(
        colors = CardDefaults.cardColors(containerColor = ElevatedHoloSurface),
        border = BorderStroke(
            1.dp,
            if (event.isAlarm) HoloAmber.copy(alpha = 0.5f) else HoloPanelBorder
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onToggle) {
                Icon(
                    imageVector = if (event.completed) Icons.Default.CheckCircle else if (event.isAlarm) Icons.Default.Alarm else Icons.Default.Event,
                    contentDescription = "Alternar conclusão do evento",
                    tint = if (event.completed) HoloEmerald else if (event.isAlarm) HoloAmber else MaterialTheme.colorScheme.primary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = event.title,
                    style = MaterialTheme.typography.titleMedium,
                    textDecoration = if (event.completed) TextDecoration.LineThrough else TextDecoration.None
                )
                Text(
                    text = dateFmt.format(Date(event.triggerAtMillis)) +
                        if (event.location.isNotBlank()) " • ${event.location}" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                if (event.notify5MinBefore && !event.isAlarm) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.NotificationsActive,
                            contentDescription = null,
                            tint = HoloEmerald,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Aviso 5 min antes ativo",
                            style = MaterialTheme.typography.labelSmall,
                            color = HoloEmerald
                        )
                    }
                }
                if (event.description.isNotBlank()) {
                    Text(
                        text = event.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Eliminar evento",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TaskCard(
    task: TaskEntity,
    onToggle: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = ElevatedHoloSurface),
        border = BorderStroke(1.dp, HoloPanelBorder),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onToggle) {
                Icon(
                    imageVector = if (task.completed) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                    contentDescription = "Marcar tarefa como concluída",
                    tint = if (task.completed) HoloEmerald else MaterialTheme.colorScheme.primary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleMedium,
                    textDecoration = if (task.completed) TextDecoration.LineThrough else TextDecoration.None
                )
                val priorityLabel = when (task.priority) {
                    3 -> "ALTA PRIORIDADE"
                    1 -> "BAIXA PRIORIDADE"
                    else -> "NORMAL"
                }
                Text(
                    text = priorityLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (task.priority == 3) HoloAmber else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (task.notes.isNotBlank()) {
                    Text(
                        text = task.notes,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Eliminar tarefa",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CreateAgendaOrTaskDialog(
    onDismiss: () -> Unit,
    onConfirmEvent: (String, String, String, Int, Boolean, Boolean) -> Unit,
    onConfirmTask: (String, String, Int) -> Unit
) {
    var mode by remember { mutableIntStateOf(0) } // 0=Compromisso, 1=Alarme, 2=Tarefa
    var title by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var minutesStr by remember { mutableStateOf("15") }
    var notify5Min by remember { mutableStateOf(true) }
    var priority by remember { mutableIntStateOf(2) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ElevatedHoloSurface,
        title = { Text("Novo Registo", color = MaterialTheme.colorScheme.primary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = mode == 0, onClick = { mode = 0 }, label = { Text("Evento") })
                    FilterChip(selected = mode == 1, onClick = { mode = 1 }, label = { Text("Alarme") })
                    FilterChip(selected = mode == 2, onClick = { mode = 2 }, label = { Text("Tarefa") })
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Detalhes / Notas") },
                    modifier = Modifier.fillMaxWidth()
                )
                if (mode != 2) {
                    OutlinedTextField(
                        value = minutesStr,
                        onValueChange = { minutesStr = it.filter(Char::isDigit) },
                        label = { Text("Daqui a quantos minutos?") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (mode == 0) {
                        OutlinedTextField(
                            value = location,
                            onValueChange = { location = it },
                            label = { Text("Local (opcional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = notify5Min, onCheckedChange = { notify5Min = it })
                            Text("Avisar 5 minutos antes", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = priority == 1, onClick = { priority = 1 }, label = { Text("Baixa") })
                        FilterChip(selected = priority == 2, onClick = { priority = 2 }, label = { Text("Normal") })
                        FilterChip(selected = priority == 3, onClick = { priority = 3 }, label = { Text("Alta") })
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanTitle = title.trim()
                    if (cleanTitle.isNotBlank()) {
                        if (mode == 2) {
                            onConfirmTask(cleanTitle, notes, priority)
                        } else {
                            onConfirmEvent(
                                cleanTitle,
                                notes,
                                location,
                                minutesStr.toIntOrNull()?.coerceAtLeast(1) ?: 15,
                                notify5Min && mode == 0,
                                mode == 1
                            )
                        }
                    }
                },
                enabled = title.isNotBlank()
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
fun EmptyHoloPlaceholder(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    message: String
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DeepSpaceSurface),
        border = BorderStroke(1.dp, HoloPanelBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                modifier = Modifier.size(32.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
