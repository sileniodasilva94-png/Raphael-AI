package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.example.R
import com.example.ai.MissionStep
import com.example.config.RaphaelSettings
import com.example.core.PendingSensitiveAction
import com.example.data.ChatMessageEntity
import com.example.ui.components.HologramView
import com.example.ui.theme.AbyssalVoid
import com.example.ui.theme.DeepSpaceSurface
import com.example.ui.theme.ElevatedHoloSurface
import com.example.ui.theme.HoloAmber
import com.example.ui.theme.HoloCrimson
import com.example.ui.theme.HoloEmerald
import com.example.ui.theme.HoloPanelBorder
import com.example.voice.HologramPhase
import com.example.voice.VoiceEngineState

@Composable
fun RaphaelHubScreen(
    settings: RaphaelSettings,
    voiceState: VoiceEngineState,
    messages: List<ChatMessageEntity>,
    missionSteps: List<MissionStep>,
    pendingAction: PendingSensitiveAction?,
    isBusy: Boolean,
    hasMicPermission: Boolean,
    geminiDemoNoticeVisible: Boolean,
    onRequestMicPermission: () -> Unit,
    onTapHologram: () -> Unit,
    onToggleContinuous: (Boolean) -> Unit,
    onSendCommand: (String) -> Unit,
    onAnalyzePhoto: (android.net.Uri, String) -> Unit,
    onResolveSensitiveAction: (Boolean) -> Unit,
    onClearVisualChat: () -> Unit,
    onDismissDemoNotice: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenAppPermissions: () -> Unit,
    onDismissInstallSetup: () -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    var pendingPhotoQuestion by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onAnalyzePhoto(uri, pendingPhotoQuestion.ifBlank { inputText.ifBlank { "Analisa esta imagem em detalhe." } })
            pendingPhotoQuestion = ""
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(AbyssalVoid, DeepSpaceSurface, AbyssalVoid)
                )
            )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Minimalist HUD Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "RAPHAEL AI 1988004",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${settings.userTitle} • ${settings.activeProvider.displayName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Continuous Mic Indicator Toggle
                    Surface(
                        onClick = {
                            if (!hasMicPermission) {
                                onRequestMicPermission()
                            } else {
                                onToggleContinuous(!settings.continuousListening)
                            }
                        },
                        shape = RoundedCornerShape(50),
                        color = if (voiceState.isMicrophoneActive) {
                            HoloEmerald.copy(alpha = 0.16f)
                        } else {
                            ElevatedHoloSurface
                        },
                        border = BorderStroke(
                            1.dp,
                            if (voiceState.isMicrophoneActive) HoloEmerald else HoloPanelBorder
                        ),
                        modifier = Modifier.testTag("continuous_mic_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (voiceState.isMicrophoneActive) Icons.Default.Mic else Icons.Default.MicOff,
                                contentDescription = "Estado do microfone contínuo",
                                tint = if (voiceState.isMicrophoneActive) HoloEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (voiceState.isMicrophoneActive) "MIC ON" else "MIC OFF",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (voiceState.isMicrophoneActive) HoloEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(
                        onClick = onClearVisualChat,
                        modifier = Modifier.testTag("clear_chat_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = "Limpar conversa visual",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Dismissible In-App Installation & Phone Activation Setup Card (disappears when dismissed/installed)
            AnimatedVisibility(visible = !settings.hideInstallSetupBanner) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ElevatedHoloSurface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("install_setup_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "INSTALAÇÃO & ATIVAÇÃO NO TELEMÓVEL",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Para instalar no telemóvel, gere o APK pelo menu do AI Studio (em \"Site para computador\"). Depois de instalado, ative as permissões abaixo e oculte este painel.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!hasMicPermission) {
                                OutlinedButton(
                                    onClick = onRequestMicPermission,
                                    modifier = Modifier.weight(1f).testTag("setup_mic_button")
                                ) {
                                    Text("Microfone", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            OutlinedButton(
                                onClick = onOpenBatterySettings,
                                modifier = Modifier.weight(1f).testTag("setup_battery_button")
                            ) {
                                Text("Ecrã Bloqueado", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = onOpenAppPermissions,
                                modifier = Modifier.weight(1f).testTag("setup_perms_button")
                            ) {
                                Text("Permissões", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Button(
                            onClick = onDismissInstallSetup,
                            modifier = Modifier.fillMaxWidth().testTag("dismiss_install_setup_button")
                        ) {
                            Text("Já instalei • Ocultar esta configuração")
                        }
                    }
                }
            }

            // Optional Firebase/Gemini Demo Notice
            AnimatedVisibility(visible = geminiDemoNoticeVisible) {
                Surface(
                    color = HoloAmber.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, HoloAmber.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.gemini_firebase_notice),
                            style = MaterialTheme.typography.bodyMedium,
                            color = HoloAmber,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismissDemoNotice) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Fechar aviso",
                                tint = HoloAmber
                            )
                        }
                    }
                }
            }

            // Central Holographic Core (adaptive height using BoxWithConstraints)
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                val coreHeight = if (maxWidth > 520.dp) 220.dp else 190.dp
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(coreHeight)
                            .testTag("hologram_core"),
                        contentAlignment = Alignment.Center
                    ) {
                        HologramView(
                            phase = if (isBusy) HologramPhase.PROCESSING else voiceState.phase,
                            audioLevel = voiceState.audioLevel,
                            modifier = Modifier.fillMaxSize(),
                            onTapCore = onTapHologram
                        )
                    }

                    // Live Phase + Partial Transcript HUD
                    val phaseLabel = when {
                        isBusy -> "A PROCESSAR"
                        voiceState.phase == HologramPhase.LISTENING -> "A ESCUTAR"
                        voiceState.phase == HologramPhase.SPEAKING -> "A FALAR"
                        voiceState.phase == HologramPhase.SUSPENDED -> "SUSPENSO"
                        else -> "EM ESPERA"
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = when {
                                isBusy -> Icons.Default.GraphicEq
                                voiceState.phase == HologramPhase.LISTENING -> Icons.Default.RadioButtonChecked
                                voiceState.phase == HologramPhase.SPEAKING -> Icons.Default.GraphicEq
                                else -> Icons.Default.Mic
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = phaseLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = voiceState.partialTranscript.ifBlank { voiceState.statusExplanation },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                    )
                }
            }

            // Active Multi-Step Mission Progress
            AnimatedVisibility(visible = missionSteps.isNotEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ElevatedHoloSurface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "EXECUÇÃO AUTÓNOMA DE MISSÃO",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        missionSteps.forEach { step ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(vertical = 2.dp)
                            ) {
                                if (step.completed) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = "Etapa concluída",
                                        tint = HoloEmerald,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${step.number}. ${step.agent.title}: ${step.description}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // Modern Holographic Chat Stream
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("chat_message_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    HoloChatBubble(message = msg)
                }
            }

            // Voice-First + Secondary Text Bar
            Surface(
                color = DeepSpaceSurface.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, HoloPanelBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Primary Mic / Interrupt Control
                    Surface(
                        onClick = onTapHologram,
                        shape = CircleShape,
                        color = when (voiceState.phase) {
                            HologramPhase.LISTENING -> HoloEmerald.copy(alpha = 0.22f)
                            HologramPhase.SPEAKING -> HoloCrimson.copy(alpha = 0.22f)
                            else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                        },
                        border = BorderStroke(
                            1.5.dp,
                            when (voiceState.phase) {
                                HologramPhase.LISTENING -> HoloEmerald
                                HologramPhase.SPEAKING -> HoloCrimson
                                else -> MaterialTheme.colorScheme.primary
                            }
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("voice_action_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = when (voiceState.phase) {
                                    HologramPhase.SPEAKING -> Icons.Default.VolumeOff
                                    HologramPhase.LISTENING -> Icons.Default.StopCircle
                                    else -> Icons.Default.Mic
                                },
                                contentDescription = when (voiceState.phase) {
                                    HologramPhase.SPEAKING -> "Interromper fala"
                                    HologramPhase.LISTENING -> "Parar escuta"
                                    else -> "Falar com Raphael"
                                },
                                tint = when (voiceState.phase) {
                                    HologramPhase.LISTENING -> HoloEmerald
                                    HologramPhase.SPEAKING -> HoloCrimson
                                    else -> MaterialTheme.colorScheme.primary
                                }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    IconButton(
                        onClick = {
                            pendingPhotoQuestion = inputText
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.testTag("analyze_photo_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ImageSearch,
                            contentDescription = "Selecionar imagem para análise",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Text(
                                text = "Instrução por texto ou toque no núcleo...",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = HoloPanelBorder,
                            focusedContainerColor = ElevatedHoloSurface,
                            unfocusedContainerColor = ElevatedHoloSurface
                        ),
                        shape = RoundedCornerShape(24.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (inputText.isNotBlank()) {
                                    onSendCommand(inputText)
                                    inputText = ""
                                }
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("command_text_input")
                    )

                    Spacer(modifier = Modifier.width(6.dp))

                    IconButton(
                        onClick = {
                            if (inputText.isNotBlank()) {
                                onSendCommand(inputText)
                                inputText = ""
                            }
                        },
                        enabled = inputText.isNotBlank() && !isBusy,
                        modifier = Modifier.testTag("send_command_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Enviar instrução",
                            tint = if (inputText.isNotBlank()) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    }

    // Confirmation Dialog for Sensitive Actions (Calls, SMS)
    if (pendingAction != null) {
        AlertDialog(
            onDismissRequest = { onResolveSensitiveAction(false) },
            containerColor = ElevatedHoloSurface,
            title = {
                Text(
                    text = pendingAction.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            },
            text = {
                Text(
                    text = pendingAction.description,
                    style = MaterialTheme.typography.bodyLarge
                )
            },
            confirmButton = {
                Button(
                    onClick = { onResolveSensitiveAction(true) },
                    modifier = Modifier.testTag("confirm_sensitive_action_button")
                ) {
                    Text("Autorizar")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { onResolveSensitiveAction(false) },
                    modifier = Modifier.testTag("cancel_sensitive_action_button")
                ) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
private fun HoloChatBubble(message: ChatMessageEntity) {
    val isUser = message.role == "USER"
    val bubbleColor = if (isUser) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
    } else {
        ElevatedHoloSurface.copy(alpha = 0.92f)
    }
    val borderColor = if (isUser) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    } else {
        HoloPanelBorder
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Surface(
            color = bubbleColor,
            border = BorderStroke(1.dp, borderColor),
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 18.dp
            ),
            modifier = Modifier.fillMaxWidth(0.90f)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isUser) "VOCÊ" else "RAPHAEL • ${message.agentTag}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = message.providerTag,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (!message.imageUrl.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    SubcomposeAsyncImage(
                        model = message.imageUrl,
                        contentDescription = "Imagem gerada dentro da aplicação",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp, max = 260.dp)
                            .clip(RoundedCornerShape(14.dp)),
                        loading = {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp)
                                    .background(DeepSpaceSurface),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        },
                        error = {
                            Text(
                                text = "Não foi possível carregar a pré-visualização da imagem.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = HoloAmber
                            )
                        }
                    )
                }
            }
        }
    }
}
