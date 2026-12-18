package com.example.voice

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.config.RaphaelConfig
import com.example.config.VoiceCaptureMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.ArrayDeque
import java.util.Locale
import kotlin.math.max
import kotlin.math.sqrt

enum class HologramPhase {
    IDLE,
    LISTENING,
    PROCESSING,
    SPEAKING,
    SUSPENDED
}

data class VoiceEngineState(
    val phase: HologramPhase = HologramPhase.IDLE,
    val isServiceRunning: Boolean = false,
    val isMicrophoneActive: Boolean = false,
    val isLockscreenWakeHeld: Boolean = false,
    val usingIndependentAudioCore: Boolean = true,
    val wakeWordActive: Boolean = false,
    val audioLevel: Float = 0f,
    val partialTranscript: String = "",
    val statusExplanation: String = "Núcleo vocal independente pronto. Toque no holograma ou fale."
)

data class RecognizedCommandEvent(
    val text: String,
    val fromWakeWord: Boolean
)

data class RecognizedAudioEvent(
    val wavBytes: ByteArray,
    val directPushToTalk: Boolean,
    val durationMs: Long
)

object RaphaelVoiceBus {
    private val _state = MutableStateFlow(VoiceEngineState())
    val state: StateFlow<VoiceEngineState> = _state.asStateFlow()

    private val _recognizedCommands = MutableSharedFlow<RecognizedCommandEvent>(extraBufferCapacity = 8)
    val recognizedCommands: SharedFlow<RecognizedCommandEvent> = _recognizedCommands.asSharedFlow()

    private val _recognizedAudio = MutableSharedFlow<RecognizedAudioEvent>(extraBufferCapacity = 8)
    val recognizedAudio: SharedFlow<RecognizedAudioEvent> = _recognizedAudio.asSharedFlow()

    fun update(transform: (VoiceEngineState) -> VoiceEngineState) {
        _state.value = transform(_state.value)
    }

    fun setProcessing(active: Boolean) {
        _state.value = if (active) {
            _state.value.copy(
                phase = HologramPhase.PROCESSING,
                statusExplanation = "Cérebro Central a processar instrução..."
            )
        } else {
            val currentPhase = _state.value.phase
            if (currentPhase == HologramPhase.SPEAKING) {
                _state.value
            } else {
                val nextPhase = if (_state.value.isMicrophoneActive) HologramPhase.LISTENING else HologramPhase.IDLE
                _state.value.copy(
                    phase = nextPhase,
                    statusExplanation = if (nextPhase == HologramPhase.LISTENING) {
                        "Escuta contínua independente ativa (ecrã ligado ou bloqueado)."
                    } else {
                        "Núcleo vocal pronto."
                    }
                )
            }
        }
    }

    fun emitCommand(event: RecognizedCommandEvent) {
        _recognizedCommands.tryEmit(event)
    }

    fun emitAudio(event: RecognizedAudioEvent) {
        _recognizedAudio.tryEmit(event)
    }
}

class RaphaelVoiceService : Service(), TextToSpeech.OnInitListener {

    companion object {
        const val CHANNEL_VOICE_ID = "raphael_voice_channel"
        const val NOTIFICATION_ID = 1988
        const val ACTION_START_CONTINUOUS = "com.example.voice.START_CONTINUOUS"
        const val ACTION_LISTEN_ONCE = "com.example.voice.LISTEN_ONCE"
        const val ACTION_STOP_LISTENING = "com.example.voice.STOP_LISTENING"
        const val ACTION_SPEAK = "com.example.voice.SPEAK"
        const val ACTION_STOP_SPEAKING = "com.example.voice.STOP_SPEAKING"
        const val EXTRA_SPEAK_TEXT = "extra_speak_text"

        fun startContinuous(context: Context) {
            val intent = Intent(context, RaphaelVoiceService::class.java).apply {
                action = ACTION_START_CONTINUOUS
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun listenOnceDirect(context: Context) {
            val intent = Intent(context, RaphaelVoiceService::class.java).apply {
                action = ACTION_LISTEN_ONCE
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stopListening(context: Context) {
            val intent = Intent(context, RaphaelVoiceService::class.java).apply {
                action = ACTION_STOP_LISTENING
            }
            runCatching { context.startService(intent) }
        }

        fun speak(context: Context, text: String) {
            val intent = Intent(context, RaphaelVoiceService::class.java).apply {
                action = ACTION_SPEAK
                putExtra(EXTRA_SPEAK_TEXT, text)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun interruptSpeech(context: Context) {
            val intent = Intent(context, RaphaelVoiceService::class.java).apply {
                action = ACTION_STOP_SPEAKING
            }
            runCatching { context.startService(intent) }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var config: RaphaelConfig

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeakText: String? = null
    @Volatile
    private var isSpeakingNow = false
    @Volatile
    private var lastUtteranceId: String? = null

    private var wakeLock: PowerManager.WakeLock? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var continuousMode = false
    private var directPushToTalk = false
    private var isRecognizerActive = false
    private var audioMonitorJob: Job? = null

    private val pendingRestartRunnable = Runnable {
        if (continuousMode && !isSpeakingNow) {
            startVoiceEngines(forceRestart = false)
        }
    }

    override fun onCreate() {
        super.onCreate()
        config = RaphaelConfig(applicationContext)
        ensureChannel()
        tts = TextToSpeech(applicationContext, this)
        RaphaelVoiceBus.update { it.copy(isServiceRunning = true) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        promoteToForeground("Núcleo vocal independente ativo")
        when (intent?.action) {
            ACTION_START_CONTINUOUS -> {
                continuousMode = true
                directPushToTalk = false
                acquireLockscreenWakeLock()
                if (!isSpeakingNow) {
                    startVoiceEngines(forceRestart = false)
                }
            }
            ACTION_LISTEN_ONCE -> {
                directPushToTalk = true
                stopSpeakingInternal()
                startVoiceEngines(forceRestart = true)
            }
            ACTION_STOP_LISTENING -> {
                continuousMode = false
                directPushToTalk = false
                releaseLockscreenWakeLock()
                stopVoiceEngines("Escuta pausada pelo utilizador.")
            }
            ACTION_SPEAK -> {
                val text = intent.getStringExtra(EXTRA_SPEAK_TEXT).orEmpty()
                if (text.isNotBlank()) speakInternal(text)
            }
            ACTION_STOP_SPEAKING -> {
                stopSpeakingInternal()
                if (continuousMode) startVoiceEngines(forceRestart = true)
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        releaseLockscreenWakeLock()
        stopVoiceEngines("Serviço vocal encerrado.")
        tts?.stop()
        tts?.shutdown()
        serviceScope.cancel()
        RaphaelVoiceBus.update {
            it.copy(
                isServiceRunning = false,
                isMicrophoneActive = false,
                isLockscreenWakeHeld = false,
                phase = HologramPhase.IDLE
            )
        }
        super.onDestroy()
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireLockscreenWakeLock() {
        if (wakeLock?.isHeld == true) return
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RaphaelAI::ContinuousVoiceWakeLock").apply {
                setReferenceCounted(false)
                acquire()
            }
            RaphaelVoiceBus.update { it.copy(isLockscreenWakeHeld = true) }
        }
    }

    private fun releaseLockscreenWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        RaphaelVoiceBus.update { it.copy(isLockscreenWakeHeld = false) }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            tts?.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    isSpeakingNow = true
                    RaphaelVoiceBus.update {
                        it.copy(
                            phase = HologramPhase.SPEAKING,
                            statusExplanation = "RAPHAEL a responder por voz..."
                        )
                    }
                }

                override fun onDone(utteranceId: String?) {
                    if (utteranceId != null && utteranceId != lastUtteranceId) return
                    mainHandler.post {
                        isSpeakingNow = false
                        if (continuousMode) {
                            startVoiceEngines(forceRestart = true)
                        } else {
                            RaphaelVoiceBus.update {
                                it.copy(
                                    phase = HologramPhase.IDLE,
                                    statusExplanation = "Resposta concluída."
                                )
                            }
                        }
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    handleTtsError(utteranceId)
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    handleTtsError(utteranceId)
                }
            })

            val queued = pendingSpeakText
            if (!queued.isNullOrBlank()) {
                pendingSpeakText = null
                speakInternal(queued)
            }
        }
    }

    private fun handleTtsError(utteranceId: String?) {
        if (utteranceId != null && utteranceId != lastUtteranceId) return
        mainHandler.post {
            isSpeakingNow = false
            if (continuousMode) {
                startVoiceEngines(forceRestart = true)
            } else {
                RaphaelVoiceBus.update {
                    it.copy(
                        phase = HologramPhase.IDLE,
                        statusExplanation = "Falha pontual na síntese vocal."
                    )
                }
            }
        }
    }

    private fun speakInternal(rawText: String) {
        isSpeakingNow = true
        mainHandler.removeCallbacks(pendingRestartRunnable)
        pauseAllAudioCaptureForSpeech()

        serviceScope.launch {
            val settings = config.currentSettings()
            if (!settings.voiceOutputEnabled) {
                isSpeakingNow = false
                if (continuousMode) startVoiceEngines(forceRestart = false)
                return@launch
            }
            if (!ttsReady) {
                pendingSpeakText = rawText
                return@launch
            }

            val locale = when (settings.languageTag) {
                "pt-BR" -> Locale("pt", "BR")
                "en-US" -> Locale.US
                "es-ES" -> Locale("es", "ES")
                else -> Locale("pt", "PT")
            }
            tts?.language = locale
            tts?.setPitch(settings.voicePitch)
            tts?.setSpeechRate(settings.voiceRate)

            val chunks = prepareSpeechChunks(rawText)
            if (chunks.isEmpty()) {
                isSpeakingNow = false
                if (continuousMode) startVoiceEngines(forceRestart = false)
                return@launch
            }

            RaphaelVoiceBus.update {
                it.copy(
                    phase = HologramPhase.SPEAKING,
                    statusExplanation = "RAPHAEL a responder por voz..."
                )
            }

            val baseId = System.currentTimeMillis()
            lastUtteranceId = "raphael_${baseId}_${chunks.lastIndex}"

            var failed = false
            chunks.forEachIndexed { idx, chunk ->
                val queueMode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                val uttId = "raphael_${baseId}_$idx"
                val res = tts?.speak(chunk, queueMode, null, uttId) ?: TextToSpeech.ERROR
                if (res == TextToSpeech.ERROR) {
                    failed = true
                }
            }

            if (failed) {
                isSpeakingNow = false
                if (continuousMode) {
                    startVoiceEngines(forceRestart = true)
                } else {
                    RaphaelVoiceBus.update {
                        it.copy(
                            phase = HologramPhase.IDLE,
                            statusExplanation = "Motor de voz indisponível para esta resposta."
                        )
                    }
                }
            }
        }
    }

    private fun prepareSpeechChunks(rawText: String): List<String> {
        val cleaned = rawText
            .replace(Regex("```[\\s\\S]*?```"), ". Código apresentado no ecrã. ")
            .replace(Regex("https?://\\S+"), "")
            .replace(Regex("[*#_`~>|]"), " ")
            .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (cleaned.isBlank()) return emptyList()

        val maxChunkLen = minOf(260, (TextToSpeech.getMaxSpeechInputLength() - 100).coerceAtLeast(180))
        val sentences = cleaned.split(Regex("(?<=[.!?;:])\\s+"))
        val chunks = mutableListOf<String>()
        val current = StringBuilder()

        for (sentence in sentences) {
            val s = sentence.trim()
            if (s.isEmpty()) continue
            if (s.length > maxChunkLen) {
                if (current.isNotEmpty()) {
                    chunks.add(current.toString().trim())
                    current.setLength(0)
                }
                var start = 0
                while (start < s.length) {
                    var end = (start + maxChunkLen).coerceAtMost(s.length)
                    if (end < s.length) {
                        val lastSpace = s.lastIndexOf(' ', end)
                        if (lastSpace > start + 40) end = lastSpace
                    }
                    chunks.add(s.substring(start, end).trim())
                    start = end
                }
            } else if (current.length + s.length + 1 <= maxChunkLen) {
                if (current.isNotEmpty()) current.append(' ')
                current.append(s)
            } else {
                if (current.isNotEmpty()) {
                    chunks.add(current.toString().trim())
                    current.setLength(0)
                }
                current.append(s)
            }
        }
        if (current.isNotEmpty()) {
            chunks.add(current.toString().trim())
        }
        return chunks
    }

    private fun stopSpeakingInternal() {
        pendingSpeakText = null
        lastUtteranceId = null
        isSpeakingNow = false
        tts?.stop()
        RaphaelVoiceBus.update {
            it.copy(
                phase = if (continuousMode) HologramPhase.LISTENING else HologramPhase.IDLE,
                statusExplanation = "Pronto para ouvir."
            )
        }
    }

    private fun startVoiceEngines(forceRestart: Boolean) {
        if (isSpeakingNow) return
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            RaphaelVoiceBus.update {
                it.copy(
                    phase = HologramPhase.SUSPENDED,
                    isMicrophoneActive = false,
                    statusExplanation = "Permissão de microfone necessária para escuta contínua."
                )
            }
            return
        }

        serviceScope.launch {
            val settings = config.currentSettings()
            val online = isNetworkAvailable()
            val useSystemOffline = !online &&
                settings.voiceCaptureMode == VoiceCaptureMode.SYSTEM_OFFLINE_FALLBACK &&
                SpeechRecognizer.isRecognitionAvailable(this@RaphaelVoiceService)

            if (useSystemOffline) {
                audioMonitorJob?.cancel()
                audioMonitorJob = null
                startOfflineSystemRecognizerLoop(forceRestart, settings.languageTag)
            } else {
                // Primary independent audio capture engine (bypasses buggy phone SpeechRecognizer)
                stopSystemRecognizerOnly()
                startIndependentContinuousAudioEngine(forceRestart)
            }
        }
    }

    private fun startIndependentContinuousAudioEngine(forceRestart: Boolean) {
        if (isSpeakingNow) return
        if (forceRestart) {
            audioMonitorJob?.cancel()
            audioMonitorJob = null
        } else if (audioMonitorJob?.isActive == true) {
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return
        }

        val initialStatus = if (directPushToTalk) {
            "Núcleo independente a ouvir — fale agora..."
        } else {
            "Escuta contínua independente ativa (inclusive com ecrã bloqueado)."
        }

        RaphaelVoiceBus.update {
            it.copy(
                phase = HologramPhase.LISTENING,
                isMicrophoneActive = true,
                usingIndependentAudioCore = true,
                partialTranscript = "",
                statusExplanation = initialStatus
            )
        }
        promoteToForeground("Microfone independente ativo (ecrã bloqueado suportado)")

        audioMonitorJob = serviceScope.launch(Dispatchers.IO) {
            val sampleRate = 16000
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) return@launch

            val recorder = createBestAudioRecord(sampleRate, minBuf * 3)
            if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                RaphaelVoiceBus.update {
                    it.copy(
                        phase = HologramPhase.SUSPENDED,
                        isMicrophoneActive = false,
                        statusExplanation = "O Android suspendeu o acesso ao microfone. Verifique permissões e bateria."
                    )
                }
                recorder?.release()
                return@launch
            }

            val frameSize = 512 // ~32ms at 16kHz
            val frameBuffer = ShortArray(frameSize)
            val preSpeechRing = ArrayDeque<ShortArray>(20)
            val maxPreSpeechFrames = 16 // ~512ms pre-roll
            val speechSamples = ArrayList<Short>(sampleRate * 6)

            var ambientRms = 260.0
            var consecutiveSpeechFrames = 0
            var consecutiveSilenceFrames = 0
            var inSpeech = false
            val maxSpeechSamples = sampleRate * 14 // 14s cap per command

            try {
                recorder.startRecording()
                while (isActive && !isSpeakingNow && (continuousMode || directPushToTalk)) {
                    val read = recorder.read(frameBuffer, 0, frameSize)
                    if (read <= 0) {
                        delay(20)
                        continue
                    }

                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val v = frameBuffer[i].toDouble()
                        sumSq += v * v
                    }
                    val rms = sqrt(sumSq / read)
                    val normalized = (rms / 5500.0).toFloat().coerceIn(0f, 1f)
                    RaphaelVoiceBus.update { it.copy(audioLevel = normalized) }

                    val startThreshold = max(ambientRms * 2.4, 520.0)
                    val keepThreshold = max(ambientRms * 1.55, 360.0)

                    if (!inSpeech) {
                        // Maintain rolling pre-speech buffer & adapt noise floor smoothly
                        val copy = frameBuffer.copyOf(read)
                        if (preSpeechRing.size >= maxPreSpeechFrames) {
                            preSpeechRing.removeFirst()
                        }
                        preSpeechRing.addLast(copy)

                        if (rms > startThreshold) {
                            consecutiveSpeechFrames++
                            if (consecutiveSpeechFrames >= 2) {
                                inSpeech = true
                                consecutiveSilenceFrames = 0
                                speechSamples.clear()
                                while (preSpeechRing.isNotEmpty()) {
                                    val pre = preSpeechRing.removeFirst()
                                    for (s in pre) speechSamples.add(s)
                                }
                                RaphaelVoiceBus.update {
                                    it.copy(partialTranscript = "A captar comando de voz...")
                                }
                            }
                        } else {
                            consecutiveSpeechFrames = 0
                            ambientRms = (ambientRms * 0.94 + rms * 0.06).coerceIn(150.0, 1800.0)
                        }
                    } else {
                        for (i in 0 until read) {
                            speechSamples.add(frameBuffer[i])
                        }
                        if (rms < keepThreshold) {
                            consecutiveSilenceFrames++
                        } else {
                            consecutiveSilenceFrames = 0
                        }

                        val endBySilence = consecutiveSilenceFrames >= 30 // ~960ms silence
                        val endByLength = speechSamples.size >= maxSpeechSamples

                        if (endBySilence || endByLength) {
                            inSpeech = false
                            consecutiveSpeechFrames = 0
                            consecutiveSilenceFrames = 0
                            RaphaelVoiceBus.update { it.copy(partialTranscript = "") }

                            // Require >= 0.45s (7200 samples) to ignore tiny clicks/taps
                            if (speechSamples.size >= 7200) {
                                val pcmArray = ShortArray(speechSamples.size) { idx -> speechSamples[idx] }
                                val wavBytes = encodePcmToWav(pcmArray, sampleRate)
                                val durationMs = (pcmArray.size * 1000L) / sampleRate
                                val wasDirect = directPushToTalk
                                if (wasDirect && !continuousMode) {
                                    directPushToTalk = false
                                }
                                RaphaelVoiceBus.emitAudio(
                                    RecognizedAudioEvent(
                                        wavBytes = wavBytes,
                                        directPushToTalk = wasDirect,
                                        durationMs = durationMs
                                    )
                                )
                                if (!continuousMode) {
                                    break
                                }
                            }
                            speechSamples.clear()
                        }
                    }
                }
            } catch (_: Exception) {
                if (!isSpeakingNow) {
                    RaphaelVoiceBus.update {
                        it.copy(
                            phase = HologramPhase.SUSPENDED,
                            isMicrophoneActive = false,
                            statusExplanation = "Captura independente interrompida temporariamente pelo sistema."
                        )
                    }
                }
            } finally {
                runCatching {
                    recorder.stop()
                    recorder.release()
                }
                if (!continuousMode && !isSpeakingNow) {
                    RaphaelVoiceBus.update {
                        it.copy(
                            phase = HologramPhase.IDLE,
                            isMicrophoneActive = false,
                            audioLevel = 0f,
                            partialTranscript = ""
                        )
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createBestAudioRecord(sampleRate: Int, bufferBytes: Int): AudioRecord? {
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.DEFAULT
        )
        for (src in sources) {
            val rec = runCatching {
                AudioRecord(
                    src,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes
                )
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                return rec
            }
            rec?.release()
        }
        return null
    }

    private fun encodePcmToWav(samples: ShortArray, sampleRate: Int): ByteArray {
        val dataSize = samples.size * 2
        val totalSize = 36 + dataSize
        val out = ByteArrayOutputStream(44 + dataSize)

        fun writeStr(s: String) {
            out.write(s.toByteArray(Charsets.US_ASCII))
        }
        fun writeIntLE(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
            out.write((v shr 16) and 0xFF)
            out.write((v shr 24) and 0xFF)
        }
        fun writeShortLE(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
        }

        writeStr("RIFF")
        writeIntLE(totalSize)
        writeStr("WAVE")
        writeStr("fmt ")
        writeIntLE(16) // PCM chunk size
        writeShortLE(1) // PCM format
        writeShortLE(1) // Mono
        writeIntLE(sampleRate)
        writeIntLE(sampleRate * 2) // byte rate
        writeShortLE(2) // block align
        writeShortLE(16) // bits per sample
        writeStr("data")
        writeIntLE(dataSize)
        for (s in samples) {
            writeShortLE(s.toInt())
        }
        return out.toByteArray()
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun startOfflineSystemRecognizerLoop(forceRestart: Boolean, languageTag: String) {
        mainHandler.post {
            if (isSpeakingNow) return@post
            try {
                if (speechRecognizer == null) {
                    speechRecognizer = SpeechRecognizer.createSpeechRecognizer(applicationContext).apply {
                        setRecognitionListener(createOfflineRecognitionListener())
                    }
                }
                if (forceRestart && isRecognizerActive) {
                    runCatching { speechRecognizer?.cancel() }
                    isRecognizerActive = false
                }
                if (isRecognizerActive) return@post

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                }
                isRecognizerActive = true
                speechRecognizer?.startListening(intent)
                RaphaelVoiceBus.update {
                    it.copy(
                        phase = HologramPhase.LISTENING,
                        isMicrophoneActive = true,
                        usingIndependentAudioCore = false,
                        statusExplanation = "Escuta offline via pacote do sistema ativa."
                    )
                }
            } catch (_: Exception) {
                isRecognizerActive = false
                startIndependentContinuousAudioEngine(forceRestart = true)
            }
        }
    }

    private fun stopSystemRecognizerOnly() {
        mainHandler.post {
            isRecognizerActive = false
            runCatching {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
                speechRecognizer = null
            }
        }
    }

    private fun pauseAllAudioCaptureForSpeech() {
        audioMonitorJob?.cancel()
        audioMonitorJob = null
        isRecognizerActive = false
        runCatching { speechRecognizer?.cancel() }
        RaphaelVoiceBus.update { it.copy(isMicrophoneActive = false, audioLevel = 0f, partialTranscript = "") }
    }

    private fun stopVoiceEngines(reason: String) {
        mainHandler.removeCallbacks(pendingRestartRunnable)
        audioMonitorJob?.cancel()
        audioMonitorJob = null
        mainHandler.post {
            isRecognizerActive = false
            runCatching {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
                speechRecognizer = null
            }
            RaphaelVoiceBus.update {
                it.copy(
                    phase = if (isSpeakingNow) HologramPhase.SPEAKING else HologramPhase.IDLE,
                    isMicrophoneActive = false,
                    audioLevel = 0f,
                    partialTranscript = "",
                    statusExplanation = reason
                )
            }
            promoteToForeground("Núcleo em espera")
        }
    }

    private fun createOfflineRecognitionListener() = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit

        override fun onBeginningOfSpeech() {
            if (isSpeakingNow || tts?.isSpeaking == true) {
                stopSpeakingInternal()
            }
        }

        override fun onRmsChanged(rmsdB: Float) {
            if (!isSpeakingNow) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                RaphaelVoiceBus.update { it.copy(audioLevel = normalized) }
            }
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() {
            isRecognizerActive = false
        }

        override fun onError(error: Int) {
            isRecognizerActive = false
            if (isSpeakingNow) return
            // If offline system recognizer fails, revert seamlessly to our independent AudioRecord engine
            if (continuousMode) {
                mainHandler.removeCallbacks(pendingRestartRunnable)
                mainHandler.postDelayed({
                    if (continuousMode && !isSpeakingNow) {
                        startIndependentContinuousAudioEngine(forceRestart = true)
                    }
                }, 600L)
            }
        }

        override fun onResults(results: Bundle?) {
            isRecognizerActive = false
            if (isSpeakingNow) return
            val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
            RaphaelVoiceBus.update { it.copy(partialTranscript = "") }
            if (spoken.isNotBlank()) {
                directPushToTalk = false
                RaphaelVoiceBus.emitCommand(RecognizedCommandEvent(spoken, fromWakeWord = false))
            } else if (continuousMode && !isSpeakingNow) {
                mainHandler.postDelayed(pendingRestartRunnable, 400L)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (isSpeakingNow) return
            val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (partial.isNotBlank()) {
                RaphaelVoiceBus.update { it.copy(partialTranscript = partial) }
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_VOICE_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_VOICE_ID,
                    getString(R.string.voice_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = getString(R.string.voice_channel_desc)
                }
                nm.createNotificationChannel(ch)
            }
        }
    }

    private fun promoteToForeground(statusText: String) {
        val openIntent = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_VOICE_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("RAPHAEL AI 1988004")
            .setContentText(statusText)
            .setOngoing(true)
            .setContentIntent(pi)
            .build()

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                if (hasMic) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
    }
}
