package com.example.ai

import android.graphics.Bitmap
import com.example.config.RaphaelConfig
import com.example.config.RaphaelSettings
import com.example.core.DeviceController
import com.example.core.MapsNavigator
import com.example.core.PendingSensitiveAction
import com.example.core.SecretaryManager
import com.example.core.SensitiveActionType
import com.example.data.MemoryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

class RaphaelAI(
    private val config: RaphaelConfig,
    private val memoryRepository: MemoryRepository,
    private val offlineComandos: OfflineComandos,
    private val orchestrator: AIOrchestrator,
    private val deviceController: DeviceController,
    private val secretaryManager: SecretaryManager,
    private val mapsNavigator: MapsNavigator
) {
    private val _missionSteps = MutableStateFlow<List<MissionStep>>(emptyList())
    val missionSteps: StateFlow<List<MissionStep>> = _missionSteps.asStateFlow()

    private val _pendingAction = MutableStateFlow<PendingSensitiveAction?>(null)
    val pendingAction: StateFlow<PendingSensitiveAction?> = _pendingAction.asStateFlow()

    private val _geminiDemoNoticeVisible = MutableStateFlow(false)
    val geminiDemoNoticeVisible: StateFlow<Boolean> = _geminiDemoNoticeVisible.asStateFlow()

    suspend fun initialize() {
        memoryRepository.ensureCreatorBaselineMemories()
    }

    suspend fun transcribeVoiceAudio(wavBytes: ByteArray): AiTextResult {
        val settings = config.currentSettings()
        return orchestrator.transcribeVoiceWav(wavBytes, settings)
    }

    suspend fun handleUserCommand(
        rawText: String,
        forcedAgent: RaphaelAgent? = null
    ): OrchestratorOutput {
        val trimmed = rawText.trim()
        if (trimmed.isBlank()) {
            return OrchestratorOutput(
                text = "Aguardo a sua instrução.",
                primaryAgent = RaphaelAgent.VOZ,
                providerName = "LOCAL"
            )
        }

        val settings = config.currentSettings()
        memoryRepository.addChatMessage(
            role = "USER",
            content = trimmed,
            agentTag = "UTILIZADOR",
            providerTag = "VOZ/TEXTO"
        )

        // 1. Try deterministic offline/Android commands first unless user explicitly forced an AI agent
        if (forcedAgent == null) {
            when (val local = offlineComandos.tryExecute(trimmed, settings)) {
                is OfflineResolution.Handled -> {
                    memoryRepository.addChatMessage(
                        role = "RAPHAEL",
                        content = local.responseText,
                        agentTag = local.agentTag,
                        providerTag = "LOCAL"
                    )
                    return OrchestratorOutput(
                        text = local.responseText,
                        primaryAgent = RaphaelAgent.PESSOAL,
                        providerName = "LOCAL"
                    )
                }

                is OfflineResolution.NeedsConfirmation -> {
                    _pendingAction.value = local.pendingAction
                    memoryRepository.addChatMessage(
                        role = "RAPHAEL",
                        content = local.promptText,
                        agentTag = "SEGURANÇA",
                        providerTag = "LOCAL"
                    )
                    return OrchestratorOutput(
                        text = local.promptText,
                        primaryAgent = RaphaelAgent.PESSOAL,
                        providerName = "LOCAL"
                    )
                }

                OfflineResolution.NotLocal -> Unit
            }
        }

        // 2. Delegate to Central AI Orchestrator (online agents / mission planner)
        _missionSteps.value = emptyList()
        val rawOutput = orchestrator.processTextOrMission(
            userInput = trimmed,
            settings = settings,
            forcedAgent = forcedAgent,
            onStepProgress = { steps -> _missionSteps.value = steps }
        )
        _geminiDemoNoticeVisible.value = rawOutput.isDemoNotice

        // 3. Parse & execute any [ACAO:...] phone tasks emitted by the AI model
        val executedOutput = executeAiActionTags(rawOutput, settings)

        memoryRepository.addChatMessage(
            role = "RAPHAEL",
            content = executedOutput.text,
            agentTag = executedOutput.primaryAgent.title.uppercase(),
            providerTag = executedOutput.providerName,
            imageUrl = executedOutput.imageUrl,
            mediaStatus = executedOutput.mediaStatus
        )
        return executedOutput
    }

    private suspend fun executeAiActionTags(
        output: OrchestratorOutput,
        settings: RaphaelSettings
    ): OrchestratorOutput {
        val actionRegex = Regex("\\[ACAO:([^\\]]+)\\]")
        val matches = actionRegex.findAll(output.text).toList()
        if (matches.isEmpty()) return output

        val actionFeedbacks = mutableListOf<String>()
        for (match in matches) {
            val parts = match.groupValues[1].split(":", limit = 4)
            val cmd = parts.firstOrNull()?.trim()?.uppercase().orEmpty()
            val arg1 = parts.getOrNull(1)?.trim().orEmpty()
            val arg2 = parts.getOrNull(2)?.trim().orEmpty()

            when (cmd) {
                "ABRIR_APP" -> if (arg1.isNotBlank()) {
                    val res = deviceController.openAppByNameOrPackage(arg1)
                    if (!res.success || res.message.contains("ecrã está bloqueado") || res.message.contains("restringiu")) {
                        actionFeedbacks.add(res.message)
                    }
                }
                "DEFINICOES" -> {
                    val res = deviceController.openSystemSettings(arg1.ifBlank { "main" })
                    if (!res.success) actionFeedbacks.add(res.message)
                }
                "CAMARA" -> deviceController.openCamera()
                "GALERIA" -> deviceController.openGallery()
                "NAVEGADOR" -> deviceController.openBrowser(arg1.ifBlank { null })
                "YOUTUBE" -> deviceController.openYouTube(arg1.ifBlank { null })
                "ALARME_HORA" -> {
                    val timeParts = arg1.split("h", ":")
                    val hour = timeParts.getOrNull(0)?.toIntOrNull()
                    val minute = timeParts.getOrNull(1)?.toIntOrNull() ?: 0
                    if (hour != null) {
                        val res = deviceController.setSystemAlarm(hour, minute, arg2.ifBlank { "Alarme Raphael" })
                        actionFeedbacks.add(res.message)
                    }
                }
                "ALARME_MIN" -> {
                    val min = arg1.toIntOrNull() ?: 10
                    val title = arg2.ifBlank { "Lembrete Raphael" }
                    val trigger = System.currentTimeMillis() + min * 60_000L
                    secretaryManager.createAgendaEvent(title, "Criado por comando IA", "", trigger, notify5MinBefore = min > 5, isAlarm = true)
                    actionFeedbacks.add("Alarme \"$title\" agendado para daqui a $min min.")
                }
                "TIMER_SEG" -> {
                    val sec = arg1.toIntOrNull() ?: 60
                    val res = deviceController.setSystemTimer(sec, arg2.ifBlank { "Temporizador Raphael" })
                    actionFeedbacks.add(res.message)
                }
                "TAREFA" -> if (arg1.isNotBlank()) {
                    secretaryManager.createTask(title = arg1)
                    actionFeedbacks.add("Tarefa \"$arg1\" adicionada.")
                }
                "NAVEGAR" -> if (arg1.isNotBlank()) {
                    val res = mapsNavigator.navigateTo(arg1)
                    actionFeedbacks.add(res.message)
                }
                "LIGAR" -> if (arg1.isNotBlank()) {
                    if (settings.confirmSensitiveActions) {
                        _pendingAction.value = PendingSensitiveAction(
                            id = UUID.randomUUID().toString(),
                            title = "Confirmar Chamada",
                            description = "Preparar chamada para: $arg1",
                            actionType = SensitiveActionType.DIAL_CALL,
                            target = arg1
                        )
                    } else {
                        deviceController.openPhoneDialer(arg1)
                    }
                }
                "SMS" -> if (arg1.isNotBlank()) {
                    val smsParts = match.groupValues[1].substringAfter("SMS:").split("|", limit = 2)
                    val target = smsParts.getOrNull(0)?.trim().orEmpty()
                    val body = smsParts.getOrNull(1)?.trim().orEmpty()
                    if (target.isNotBlank()) {
                        if (settings.confirmSensitiveActions) {
                            _pendingAction.value = PendingSensitiveAction(
                                id = UUID.randomUUID().toString(),
                                title = "Confirmar Envio de SMS",
                                description = "Destinatário: $target" + if (body.isNotBlank()) "\nMensagem: $body" else "",
                                actionType = SensitiveActionType.PREPARE_SMS,
                                target = target,
                                payload = body
                            )
                        } else {
                            deviceController.prepareSms(target, body)
                        }
                    }
                }
            }
        }

        val cleanedText = output.text.replace(actionRegex, "").replace(Regex("\\n{3,}"), "\n\n").trim()
        val combinedText = if (actionFeedbacks.isNotEmpty()) {
            listOf(cleanedText, actionFeedbacks.distinct().joinToString(" "))
                .filter { it.isNotBlank() }
                .joinToString("\n\n")
        } else {
            cleanedText.ifBlank { "Tarefa executada no dispositivo, ${settings.userTitle}." }
        }
        return output.copy(text = combinedText)
    }

    suspend fun handleImageAnalysis(bitmap: Bitmap, question: String): OrchestratorOutput {
        val settings = config.currentSettings()
        val promptLabel = question.ifBlank { "Analisar imagem selecionada" }
        memoryRepository.addChatMessage(
            role = "USER",
            content = "[Imagem enviada] $promptLabel",
            agentTag = "VISÃO",
            providerTag = "MULTIMODAL"
        )
        val output = orchestrator.analyzeBitmap(bitmap, promptLabel, settings)
        _geminiDemoNoticeVisible.value = output.isDemoNotice
        memoryRepository.addChatMessage(
            role = "RAPHAEL",
            content = output.text,
            agentTag = output.primaryAgent.title.uppercase(),
            providerTag = output.providerName,
            mediaStatus = output.mediaStatus
        )
        return output
    }

    suspend fun confirmPendingSensitiveAction(approved: Boolean): String {
        val action = _pendingAction.value ?: return "Nenhuma ação pendente."
        _pendingAction.value = null
        val settings = config.currentSettings()

        val message = if (!approved) {
            "${settings.userTitle}, ação cancelada conforme a sua ordem."
        } else {
            val res = when (action.actionType) {
                SensitiveActionType.DIAL_CALL -> deviceController.openPhoneDialer(action.target)
                SensitiveActionType.PREPARE_SMS -> deviceController.prepareSms(action.target, action.payload)
            }
            res.message
        }

        memoryRepository.addChatMessage(
            role = "RAPHAEL",
            content = message,
            agentTag = "SEGURANÇA",
            providerTag = "LOCAL"
        )
        return message
    }

    fun dismissDemoNotice() {
        _geminiDemoNoticeVisible.value = false
    }
}
