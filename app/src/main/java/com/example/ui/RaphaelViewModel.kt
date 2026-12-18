package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AIOrchestrator
import com.example.ai.MissionStep
import com.example.ai.OfflineComandos
import com.example.ai.RaphaelAI
import com.example.ai.RaphaelAgent
import com.example.ai.ResearchSource
import com.example.config.AiProviderType
import com.example.config.HologramThemePalette
import com.example.config.RaphaelConfig
import com.example.config.RaphaelSettings
import com.example.config.VoiceCaptureMode
import com.example.core.ActionExecutionResult
import com.example.core.CapturedNotification
import com.example.core.DeviceTelemetry
import com.example.core.InstalledAppInfo
import com.example.core.PendingSensitiveAction
import com.example.data.AgendaEventEntity
import com.example.data.ChatMessageEntity
import com.example.data.CreationItemEntity
import com.example.data.MemoryEntity
import com.example.data.MemoryRepository
import com.example.data.RaphaelDatabase
import com.example.data.TaskEntity
import com.example.maps.MapPlaceResult
import com.example.maps.RaphaelMapas
import com.example.notifications.RaphaelNotificationReaderImpl
import com.example.notifications.RaphaelNotificationStore
import com.example.system.RaphaelControleAndroid
import com.example.agenda.RaphaelSecretaria
import com.example.voice.HologramPhase
import com.example.voice.RaphaelVoiceBus
import com.example.voice.RaphaelVoiceService
import com.example.voice.VoiceEngineState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RaphaelViewModel(application: Application) : AndroidViewModel(application) {

    private val context = application.applicationContext
    private val config = RaphaelConfig(context)
    private val database = RaphaelDatabase.getInstance(context)
    private val memoryRepository = MemoryRepository(database.memoryDao())

    val deviceController = RaphaelControleAndroid(context)
    private val secretaria = RaphaelSecretaria(context, memoryRepository)
    private val mapsNavigator = RaphaelMapas(context)
    private val notificationReader = RaphaelNotificationReaderImpl(context)
    private val orchestrator = AIOrchestrator(context, memoryRepository, secretaria, notificationReader, deviceController)
    private val offlineComandos = OfflineComandos(
        deviceController = deviceController,
        secretaryManager = secretaria,
        mapsNavigator = mapsNavigator,
        notificationReader = notificationReader,
        memoryRepository = memoryRepository
    )
    private val raphaelAI = RaphaelAI(
        config = config,
        memoryRepository = memoryRepository,
        offlineComandos = offlineComandos,
        orchestrator = orchestrator,
        deviceController = deviceController,
        secretaryManager = secretaria,
        mapsNavigator = mapsNavigator
    )

    val settings: StateFlow<RaphaelSettings> = config.settingsFlow.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), RaphaelSettings()
    )
    val voiceState: StateFlow<VoiceEngineState> = RaphaelVoiceBus.state
    val chatMessages: StateFlow<List<ChatMessageEntity>> = memoryRepository.chatHistory.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )
    val memories: StateFlow<List<MemoryEntity>> = memoryRepository.allMemories.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )
    val agendaEvents: StateFlow<List<AgendaEventEntity>> = memoryRepository.agendaEvents.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )
    val tasks: StateFlow<List<TaskEntity>> = memoryRepository.tasks.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )
    val creations: StateFlow<List<CreationItemEntity>> = memoryRepository.creations.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )
    val capturedNotifications: StateFlow<List<CapturedNotification>> = RaphaelNotificationStore.notifications
    val missionSteps: StateFlow<List<MissionStep>> = raphaelAI.missionSteps
    val pendingSensitiveAction: StateFlow<PendingSensitiveAction?> = raphaelAI.pendingAction
    val geminiDemoNoticeVisible: StateFlow<Boolean> = raphaelAI.geminiDemoNoticeVisible

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _telemetry = MutableStateFlow(deviceController.getTelemetry())
    val telemetry: StateFlow<DeviceTelemetry> = _telemetry.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _researchResults = MutableStateFlow<List<ResearchSource>>(emptyList())
    val researchResults: StateFlow<List<ResearchSource>> = _researchResults.asStateFlow()

    private val _researchSummary = MutableStateFlow("")
    val researchSummary: StateFlow<String> = _researchSummary.asStateFlow()

    private val _mapResults = MutableStateFlow<List<MapPlaceResult>>(emptyList())
    val mapResults: StateFlow<List<MapPlaceResult>> = _mapResults.asStateFlow()

    private val _statusToast = MutableStateFlow<String?>(null)
    val statusToast: StateFlow<String?> = _statusToast.asStateFlow()

    init {
        viewModelScope.launch {
            raphaelAI.initialize()
            refreshDeviceState()
            if (memoryRepository.getRecentChatSnapshot(1).isEmpty()) {
                val s = config.currentSettings()
                memoryRepository.addChatMessage(
                    role = "RAPHAEL",
                    content = "Sistemas operacionais, ${s.userTitle}. Sou o RAPHAEL AI 1988004, com núcleo vocal independente e controlo direto de aplicações pronto.",
                    agentTag = "CÉREBRO CENTRAL",
                    providerTag = "LOCAL"
                )
            }
        }

        viewModelScope.launch {
            RaphaelVoiceBus.recognizedCommands.collect { event ->
                sendCommand(event.text, speakResult = true)
            }
        }

        viewModelScope.launch {
            RaphaelVoiceBus.recognizedAudio.collect { audioEvent ->
                handleCapturedVoiceAudio(audioEvent)
            }
        }
    }

    private suspend fun handleCapturedVoiceAudio(audioEvent: com.example.voice.RecognizedAudioEvent) {
        val currentTelemetry = withContext(Dispatchers.IO) { deviceController.getTelemetry() }
        val isOffline = currentTelemetry.networkStatus.contains("Sem ligação", ignoreCase = true)
        if (isOffline) {
            val offlineMsg = "Voz captada offline; sem internet para transcrever voz agora, mas texto e abertura de aplicações continuam 100% operacionais."
            RaphaelVoiceBus.update { it.copy(statusExplanation = offlineMsg) }
            if (audioEvent.directPushToTalk) {
                RaphaelVoiceService.speak(
                    context,
                    "${config.currentSettings().userTitle}, o telemóvel está sem internet para transcrever a sua voz. A escuta independente continua ativa e pode abrir aplicações por texto."
                )
            }
            return
        }

        _isBusy.value = true
        RaphaelVoiceBus.setProcessing(true)
        var dispatchedCommand = false
        try {
            val transcriptRes = raphaelAI.transcribeVoiceAudio(audioEvent.wavBytes)
            val spoken = transcriptRes.text.trim()
            if (transcriptRes.success && spoken.isNotBlank()) {
                val s = config.currentSettings()
                val lower = spoken.lowercase()
                val containsWake = lower.contains("raphael") || lower.contains("rafael")
                if (audioEvent.directPushToTalk || !s.wakeWordEnabled || containsWake) {
                    val cleaned = if (containsWake) {
                        spoken.replace(Regex("(?i)\\b(raphael|rafael)\\b[,:\\s]*"), "").trim().ifBlank { spoken }
                    } else {
                        spoken
                    }
                    dispatchedCommand = true
                    sendCommand(cleaned, speakResult = true)
                } else {
                    RaphaelVoiceBus.update {
                        it.copy(statusExplanation = "Ouvi \"$spoken\" (diga \"Raphael\" ou desative palavra-chave).")
                    }
                }
            } else if (!transcriptRes.success) {
                RaphaelVoiceBus.update {
                    it.copy(statusExplanation = transcriptRes.errorMessage ?: "Falha na transcrição áudio.")
                }
            }
        } finally {
            if (!dispatchedCommand) {
                _isBusy.value = false
                RaphaelVoiceBus.setProcessing(false)
            }
        }
    }

    fun refreshDeviceState() {
        viewModelScope.launch(Dispatchers.IO) {
            _telemetry.value = deviceController.getTelemetry()
            _installedApps.value = deviceController.listLaunchableApps()
        }
    }

    fun sendCommand(
        text: String,
        forcedAgent: RaphaelAgent? = null,
        speakResult: Boolean? = null
    ) {
        val clean = text.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            _isBusy.value = true
            RaphaelVoiceBus.setProcessing(true)
            try {
                val out = raphaelAI.handleUserCommand(clean, forcedAgent)
                val current = config.currentSettings()
                val shouldSpeak = speakResult ?: current.autoSpeakResponses
                if (shouldSpeak && current.voiceOutputEnabled) {
                    RaphaelVoiceService.speak(context, out.text)
                } else if (current.continuousListening && deviceController.hasPermission(android.Manifest.permission.RECORD_AUDIO)) {
                    RaphaelVoiceService.startContinuous(context)
                }
            } finally {
                _isBusy.value = false
                RaphaelVoiceBus.setProcessing(false)
            }
        }
    }

    fun analyzeSelectedImage(uri: Uri, question: String) {
        viewModelScope.launch {
            _isBusy.value = true
            RaphaelVoiceBus.setProcessing(true)
            try {
                val bitmap = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    }
                }
                if (bitmap == null) {
                    _statusToast.value = "Não foi possível abrir a imagem selecionada."
                } else {
                    val out = raphaelAI.handleImageAnalysis(bitmap, question)
                    if (config.currentSettings().autoSpeakResponses) {
                        RaphaelVoiceService.speak(context, out.text)
                    }
                }
            } finally {
                _isBusy.value = false
                RaphaelVoiceBus.setProcessing(false)
            }
        }
    }

    fun onHologramTapped(hasMicPermission: Boolean, requestMicPermission: () -> Unit) {
        if (!hasMicPermission) {
            requestMicPermission()
            return
        }
        when (voiceState.value.phase) {
            HologramPhase.SPEAKING -> RaphaelVoiceService.interruptSpeech(context)
            HologramPhase.LISTENING -> RaphaelVoiceService.stopListening(context)
            HologramPhase.IDLE, HologramPhase.SUSPENDED -> RaphaelVoiceService.listenOnceDirect(context)
            HologramPhase.PROCESSING -> RaphaelVoiceService.interruptSpeech(context)
        }
    }

    fun toggleContinuousListening(enabled: Boolean, hasMicPermission: Boolean) {
        viewModelScope.launch {
            config.updateSettings { it.copy(continuousListening = enabled) }
            if (enabled && hasMicPermission) {
                RaphaelVoiceService.startContinuous(context)
            } else {
                RaphaelVoiceService.stopListening(context)
            }
        }
    }

    fun resolveSensitiveAction(approved: Boolean) {
        viewModelScope.launch {
            val msg = raphaelAI.confirmPendingSensitiveAction(approved)
            _statusToast.value = msg
            if (config.currentSettings().autoSpeakResponses) {
                RaphaelVoiceService.speak(context, msg)
            }
        }
    }

    fun clearVisualChatOnly() {
        viewModelScope.launch {
            memoryRepository.clearVisualChatOnly()
            _statusToast.value = "Conversa visual limpa. Memória persistente mantida intacta."
        }
    }

    fun dismissDemoNotice() = raphaelAI.dismissDemoNotice()

    fun clearStatusToast() {
        _statusToast.value = null
    }

    // Memory CRUD
    fun addOrUpdateMemory(category: String, title: String, content: String, importance: Int, existing: MemoryEntity? = null) {
        viewModelScope.launch {
            if (existing == null) {
                memoryRepository.saveMemory(category, title, content, importance)
            } else {
                memoryRepository.updateMemory(
                    existing.copy(category = category, title = title, content = content, importance = importance)
                )
            }
        }
    }

    fun deleteMemory(memory: MemoryEntity) {
        viewModelScope.launch { memoryRepository.deleteMemory(memory) }
    }

    // Agenda & Tasks
    fun createAgendaEvent(title: String, description: String, location: String, delayMinutes: Int, notify5Min: Boolean, isAlarm: Boolean) {
        viewModelScope.launch {
            val triggerAt = System.currentTimeMillis() + delayMinutes.coerceAtLeast(1) * 60_000L
            secretaria.createAgendaEvent(title, description, location, triggerAt, notify5Min, isAlarm)
            _statusToast.value = if (isAlarm) "Alarme agendado." else "Compromisso agendado."
        }
    }

    fun toggleAgendaEvent(event: AgendaEventEntity) {
        viewModelScope.launch { secretaria.toggleEventCompleted(event) }
    }

    fun deleteAgendaEvent(event: AgendaEventEntity) {
        viewModelScope.launch { secretaria.deleteAgendaEvent(event) }
    }

    fun createTask(title: String, notes: String, priority: Int) {
        viewModelScope.launch { secretaria.createTask(title, notes, priority) }
    }

    fun toggleTask(task: TaskEntity) {
        viewModelScope.launch { secretaria.toggleTaskCompleted(task) }
    }

    fun deleteTask(task: TaskEntity) {
        viewModelScope.launch { secretaria.deleteTask(task) }
    }

    // Creation & Research & Maps
    fun deleteCreation(item: CreationItemEntity) {
        viewModelScope.launch { memoryRepository.deleteCreation(item) }
    }

    fun runWebResearch(query: String) {
        if (query.isBlank()) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val sources = orchestrator.performWebResearch(query)
                _researchResults.value = sources
                val output = orchestrator.processTextOrMission(
                    userInput = "Pesquisa e compara fontes sobre: $query",
                    settings = config.currentSettings(),
                    forcedAgent = RaphaelAgent.PESQUISA
                )
                _researchSummary.value = output.text
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun searchMapPlaces(query: String) {
        if (query.isBlank()) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val res = mapsNavigator.lookupRealPlaces(query)
                res.onSuccess { list ->
                    _mapResults.value = list
                    if (list.isEmpty()) {
                        _statusToast.value = "Nenhum local encontrado para \"$query\"."
                    }
                }.onFailure { err ->
                    _statusToast.value = err.localizedMessage ?: "Falha na consulta de mapas."
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun openMapCoordinates(lat: Double, lon: Double, label: String) {
        val res = mapsNavigator.openCoordinatesInMaps(lat, lon, label)
        _statusToast.value = res.message
    }

    fun navigateToDestination(destination: String) {
        val res = mapsNavigator.navigateTo(destination)
        _statusToast.value = res.message
    }

    fun executeDeviceAction(action: () -> ActionExecutionResult) {
        val res = action()
        _statusToast.value = res.message
        refreshDeviceState()
    }

    // Settings updates
    fun updateUserTitle(title: String) {
        viewModelScope.launch { config.updateSettings { it.copy(userTitle = title) } }
    }

    fun updateLanguage(lang: String) {
        viewModelScope.launch { config.updateSettings { it.copy(languageTag = lang) } }
    }

    fun updateProvider(provider: AiProviderType) {
        viewModelScope.launch { config.updateSettings { it.copy(activeProvider = provider) } }
    }

    fun updatePollinationsConfig(apiKey: String, textModel: String, imageModel: String) {
        viewModelScope.launch {
            config.updateSettings {
                it.copy(
                    pollinationsApiKey = apiKey,
                    pollinationsTextModel = textModel.ifBlank { "openai" },
                    pollinationsImageModel = imageModel.ifBlank { "flux" }
                )
            }
            _statusToast.value = "Configuração Pollinations guardada."
        }
    }

    fun updateThirdPartyConfig(name: String, endpoint: String, apiKey: String, model: String) {
        viewModelScope.launch {
            config.updateSettings {
                it.copy(
                    thirdPartyName = name.ifBlank { "Provedor Externo" },
                    thirdPartyEndpoint = endpoint.trim(),
                    thirdPartyApiKey = apiKey.trim(),
                    thirdPartyModel = model.trim()
                )
            }
            _statusToast.value = "Terceiro provedor guardado com segurança."
        }
    }

    fun updateVoiceTuning(pitch: Float, rate: Float, wakeWord: Boolean, voiceEnabled: Boolean, autoSpeak: Boolean) {
        viewModelScope.launch {
            config.updateSettings {
                it.copy(
                    voicePitch = pitch,
                    voiceRate = rate,
                    wakeWordEnabled = wakeWord,
                    voiceOutputEnabled = voiceEnabled,
                    autoSpeakResponses = autoSpeak
                )
            }
        }
    }

    fun updateVoiceCaptureMode(mode: VoiceCaptureMode) {
        viewModelScope.launch {
            config.updateSettings { it.copy(voiceCaptureMode = mode) }
            val current = config.currentSettings()
            if (current.continuousListening && deviceController.hasPermission(android.Manifest.permission.RECORD_AUDIO)) {
                RaphaelVoiceService.startContinuous(context)
            }
            _statusToast.value = "Motor vocal definido: ${mode.label}"
        }
    }

    fun updatePalette(palette: HologramThemePalette) {
        viewModelScope.launch { config.updateSettings { it.copy(hologramPalette = palette) } }
    }

    fun updateConfirmSensitive(confirm: Boolean) {
        viewModelScope.launch { config.updateSettings { it.copy(confirmSensitiveActions = confirm) } }
    }

    fun updateHideInstallSetupBanner(hide: Boolean) {
        viewModelScope.launch {
            config.updateSettings { it.copy(hideInstallSetupBanner = hide) }
            _statusToast.value = if (hide) {
                "Configuração de instalação ocultada. Pode reativar em Sistema > Configurações."
            } else {
                "Configuração de instalação reativada no ecrã inicial."
            }
        }
    }
}
