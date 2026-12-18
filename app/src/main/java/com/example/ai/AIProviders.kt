package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.example.config.AiProviderType
import com.example.config.RaphaelSettings
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private const val TAG_GEMINI = "FirebaseGeminiProvider"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_GEN_TIMEOUT_MS = 60_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class AiTextResult(
    val success: Boolean,
    val text: String,
    val providerName: String,
    val isDemoPlaceholder: Boolean = false,
    val errorMessage: String? = null
)

data class AiImageResult(
    val success: Boolean,
    val imageUrl: String? = null,
    val statusLabel: String,
    val providerName: String,
    val errorMessage: String? = null
)

interface AiProvider {
    val type: AiProviderType
    val displayName: String

    suspend fun generateText(
        systemPrompt: String,
        userPrompt: String,
        history: List<Pair<String, String>>,
        settings: RaphaelSettings
    ): AiTextResult

    suspend fun generateImage(
        prompt: String,
        settings: RaphaelSettings
    ): AiImageResult

    suspend fun analyzeImage(
        bitmap: Bitmap,
        question: String,
        settings: RaphaelSettings
    ): AiTextResult
}

/**
 * Real Google Gemini provider powered by Firebase AI Logic with App Check,
 * explicit ThinkingLevel configuration, streaming, and split-timeout failover.
 */
class FirebaseGeminiProvider(private val context: Context) : AiProvider {

    override val type: AiProviderType = AiProviderType.GEMINI
    override val displayName: String = "Google Gemini"

    private fun createTextModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryModel by lazy {
        // gemini-4-hydrogen requires ThinkingLevel.LOW (MINIMAL throws HTTP 400).
        createTextModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createTextModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private val imageModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    suspend fun transcribeAudioWav(wavBytes: ByteArray, settings: RaphaelSettings): AiTextResult {
        if (wavBytes.size <= 44) {
            return AiTextResult(false, "", displayName, errorMessage = "Áudio vazio.")
        }
        return try {
            val prompt = content {
                inlineData(wavBytes, "audio/wav")
                text(
                    "Transcreve exatamente o que foi dito neste áudio no idioma ${settings.languageTag}. " +
                        "Devolve APENAS o texto falado, sem aspas, sem explicações e sem pontuação extra. " +
                        "Se houver apenas ruído ou silêncio sem fala clara, responde exatamente: SILENCIO"
                )
            }
            val transcript = try {
                withTimeout(15_000L) {
                    val buf = StringBuilder()
                    fallbackModel.generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) buf.append(delta)
                    }
                    buf.toString().trim()
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                withTimeout(25_000L) {
                    val buf = StringBuilder()
                    primaryModel.generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) buf.append(delta)
                    }
                    buf.toString().trim()
                }
            }
            val clean = transcript.trim().trim('"', '\'', '.', ' ')
            if (clean.isBlank() || clean.equals("SILENCIO", ignoreCase = true) || clean.equals("SILÊNCIO", ignoreCase = true)) {
                AiTextResult(success = true, text = "", providerName = displayName)
            } else {
                AiTextResult(success = true, text = transcript.trim(), providerName = displayName)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG_GEMINI, "Gemini audio transcription failed", e)
            AiTextResult(
                success = false,
                text = "",
                providerName = displayName,
                errorMessage = e.localizedMessage ?: "Falha na transcrição áudio Gemini."
            )
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG_GEMINI, "Primary Gemini model timed out; falling back to flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG_GEMINI, "Primary Gemini model hit transient error; falling back to flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    override suspend fun generateText(
        systemPrompt: String,
        userPrompt: String,
        history: List<Pair<String, String>>,
        settings: RaphaelSettings
    ): AiTextResult {
        return try {
            val fullHistory = buildList {
                add(content("user") { text("Instruções de sistema do RAPHAEL AI 1988004:\n$systemPrompt") })
                add(content("model") { text("Compreendido. Atuarei rigorosamente segundo estas diretrizes.") })
                history.takeLast(8).forEach { (role, msg) ->
                    if (msg.isNotBlank()) {
                        add(content(if (role == "USER") "user" else "model") { text(msg) })
                    }
                }
            }

            val reply = runWithFallback { model ->
                val chat = model.startChat(history = fullHistory)
                val buffer = StringBuilder()
                chat.sendMessageStream(userPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString().trim()
            }

            if (reply.isNotBlank()) {
                AiTextResult(success = true, text = reply, providerName = displayName)
            } else {
                AiTextResult(
                    success = false,
                    text = "",
                    providerName = displayName,
                    errorMessage = "O modelo Gemini devolveu uma resposta vazia."
                )
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG_GEMINI, "Gemini text generation timed out after fallback", e)
            AiTextResult(
                success = false,
                text = "",
                providerName = displayName,
                errorMessage = "Tempo limite excedido no Gemini. Tente novamente."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG_GEMINI, "Gemini text generation failed", e)
            AiTextResult(
                success = false,
                text = "",
                providerName = displayName,
                errorMessage = e.localizedMessage ?: "Falha na ligação ao Gemini."
            )
        }
    }

    override suspend fun generateImage(
        prompt: String,
        settings: RaphaelSettings
    ): AiImageResult {
        return try {
            val bitmap = withTimeout(IMAGE_GEN_TIMEOUT_MS) {
                val response = imageModel.generateContent(prompt)
                response.candidates.firstOrNull()
                    ?.content?.parts?.filterIsInstance<ImagePart>()
                    ?.firstOrNull()?.image
            }
            if (bitmap != null) {
                val savedUri = saveGeneratedBitmap(context, bitmap)
                AiImageResult(
                    success = true,
                    imageUrl = savedUri,
                    statusLabel = "Imagem real gerada via Gemini Nano Banana 2.1",
                    providerName = displayName
                )
            } else {
                AiImageResult(
                    success = false,
                    imageUrl = null,
                    statusLabel = "Nenhuma imagem devolvida pelo modelo Gemini.",
                    providerName = displayName,
                    errorMessage = "Nenhuma imagem devolvida pelo modelo."
                )
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG_GEMINI, "Gemini image generation timed out", e)
            AiImageResult(
                success = false,
                imageUrl = null,
                statusLabel = "Tempo limite (60s) excedido na geração de imagem.",
                providerName = displayName,
                errorMessage = "Tempo limite (60s) excedido."
            )
        } catch (e: QuotaExceededException) {
            Log.e(TAG_GEMINI, "Gemini image quota exceeded", e)
            AiImageResult(
                success = false,
                imageUrl = null,
                statusLabel = "Limite de quota atingido no Gemini Image (requer plano Blaze).",
                providerName = displayName,
                errorMessage = e.localizedMessage ?: "Quota excedida."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG_GEMINI, "Gemini image generation failed", e)
            AiImageResult(
                success = false,
                imageUrl = null,
                statusLabel = "Falha na geração de imagem Gemini",
                providerName = displayName,
                errorMessage = e.localizedMessage ?: "Erro ao gerar imagem no Gemini."
            )
        }
    }

    override suspend fun analyzeImage(
        bitmap: Bitmap,
        question: String,
        settings: RaphaelSettings
    ): AiTextResult {
        return try {
            val scaled = scaleBitmapForUpload(bitmap, maxDim = 1024)
            val prompt = content {
                image(scaled)
                text(question.ifBlank { "Analisa esta imagem em português com rigor técnico e objetividade." })
            }
            val text = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString().trim()
            }
            if (text.isNotBlank()) {
                AiTextResult(success = true, text = text, providerName = displayName)
            } else {
                AiTextResult(
                    success = false,
                    text = "",
                    providerName = displayName,
                    errorMessage = "Análise visual vazia devolvida pelo Gemini."
                )
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG_GEMINI, "Gemini vision timed out", e)
            AiTextResult(
                success = false,
                text = "",
                providerName = displayName,
                errorMessage = "Tempo limite excedido na análise de imagem."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG_GEMINI, "Gemini vision failed", e)
            AiTextResult(
                success = false,
                text = "",
                providerName = displayName,
                errorMessage = e.localizedMessage ?: "Falha na análise visual Gemini."
            )
        }
    }
}

class PollinationsProvider(
    private val client: OkHttpClient = defaultHttpClient()
) : AiProvider {

    override val type: AiProviderType = AiProviderType.POLLINATIONS
    override val displayName: String = "Pollinations AI"

    override suspend fun generateText(
        systemPrompt: String,
        userPrompt: String,
        history: List<Pair<String, String>>,
        settings: RaphaelSettings
    ): AiTextResult = withContext(Dispatchers.IO) {
        try {
            val messages = JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt)
                })
                history.takeLast(8).forEach { (role, content) ->
                    put(JSONObject().apply {
                        put("role", if (role == "USER") "user" else "assistant")
                        put("content", content)
                    })
                }
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", userPrompt)
                })
            }

            val bodyJson = JSONObject().apply {
                put("model", settings.pollinationsTextModel.ifBlank { "openai" })
                put("messages", messages)
                put("temperature", 0.7)
            }.toString()

            val requestBuilder = Request.Builder()
                .url("https://text.pollinations.ai/openai")
                .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))

            if (settings.pollinationsApiKey.isNotBlank()) {
                requestBuilder.addHeader("Authorization", "Bearer ${settings.pollinationsApiKey.trim()}")
            }

            client.newCall(requestBuilder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (response.isSuccessful && raw.isNotBlank()) {
                    val extracted = parseOpenAiStyleContent(raw)
                    if (extracted.isNotBlank()) {
                        return@withContext AiTextResult(
                            success = true,
                            text = extracted,
                            providerName = displayName
                        )
                    }
                }
            }

            val encodedPrompt = URLEncoder.encode(userPrompt, "UTF-8")
            val encodedSystem = URLEncoder.encode(systemPrompt.take(450), "UTF-8")
            val model = URLEncoder.encode(settings.pollinationsTextModel.ifBlank { "openai" }, "UTF-8")
            val getUrl = "https://text.pollinations.ai/$encodedPrompt?model=$model&system=$encodedSystem"
            val getReq = Request.Builder().url(getUrl).get().apply {
                if (settings.pollinationsApiKey.isNotBlank()) {
                    addHeader("Authorization", "Bearer ${settings.pollinationsApiKey.trim()}")
                }
            }.build()

            client.newCall(getReq).execute().use { response ->
                val raw = response.body?.string().orEmpty().trim()
                if (response.isSuccessful && raw.isNotBlank()) {
                    AiTextResult(success = true, text = raw, providerName = displayName)
                } else {
                    AiTextResult(
                        success = false,
                        text = "",
                        providerName = displayName,
                        errorMessage = "Pollinations respondeu com código ${response.code}."
                    )
                }
            }
        } catch (e: Exception) {
            AiTextResult(
                success = false,
                text = "",
                providerName = displayName,
                errorMessage = "Falha de rede no Pollinations: ${e.localizedMessage ?: "Erro desconhecido"}"
            )
        }
    }

    override suspend fun generateImage(
        prompt: String,
        settings: RaphaelSettings
    ): AiImageResult = withContext(Dispatchers.IO) {
        try {
            val encoded = URLEncoder.encode(prompt.trim(), "UTF-8")
            val model = URLEncoder.encode(settings.pollinationsImageModel.ifBlank { "flux" }, "UTF-8")
            val seed = (System.currentTimeMillis() % 999_999L)
            val url = "https://image.pollinations.ai/prompt/$encoded?model=$model&width=1024&height=1024&nologo=true&seed=$seed"

            val req = Request.Builder().url(url).get().apply {
                if (settings.pollinationsApiKey.isNotBlank()) {
                    addHeader("Authorization", "Bearer ${settings.pollinationsApiKey.trim()}")
                }
            }.build()

            client.newCall(req).execute().use { resp ->
                val contentType = resp.header("Content-Type").orEmpty()
                if (resp.isSuccessful && contentType.startsWith("image/")) {
                    AiImageResult(
                        success = true,
                        imageUrl = url,
                        statusLabel = "Imagem real gerada e verificada via Pollinations ($model)",
                        providerName = displayName
                    )
                } else {
                    AiImageResult(
                        success = false,
                        imageUrl = null,
                        statusLabel = "Falha na geração real de imagem (HTTP ${resp.code})",
                        providerName = displayName,
                        errorMessage = "O servidor não devolveu uma imagem válida (HTTP ${resp.code})."
                    )
                }
            }
        } catch (e: Exception) {
            AiImageResult(
                success = false,
                imageUrl = null,
                statusLabel = "Erro de ligação ao gerar imagem",
                providerName = displayName,
                errorMessage = e.localizedMessage ?: "Falha de ligação."
            )
        }
    }

    override suspend fun analyzeImage(
        bitmap: Bitmap,
        question: String,
        settings: RaphaelSettings
    ): AiTextResult = withContext(Dispatchers.IO) {
        try {
            val scaled = scaleBitmapForUpload(bitmap, maxDim = 1024)
            val stream = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, stream)
            val b64 = Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
            val dataUrl = "data:image/jpeg;base64,$b64"

            val contentArr = JSONArray().apply {
                put(JSONObject().apply {
                    put("type", "text")
                    put("text", question.ifBlank { "Analise esta imagem em português com precisão técnica e objetiva." })
                })
                put(JSONObject().apply {
                    put("type", "image_url")
                    put("image_url", JSONObject().put("url", dataUrl))
                })
            }

            val payload = JSONObject().apply {
                put("model", "openai")
                put("messages", JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("content", contentArr)
                    }
                ))
            }.toString()

            val reqBuilder = Request.Builder()
                .url("https://text.pollinations.ai/openai")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            if (settings.pollinationsApiKey.isNotBlank()) {
                reqBuilder.addHeader("Authorization", "Bearer ${settings.pollinationsApiKey.trim()}")
            }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val text = parseOpenAiStyleContent(raw)
                if (resp.isSuccessful && text.isNotBlank()) {
                    AiTextResult(success = true, text = text, providerName = displayName)
                } else {
                    AiTextResult(
                        success = false,
                        text = "",
                        providerName = displayName,
                        errorMessage = "Análise visual indisponível neste momento (HTTP ${resp.code})."
                    )
                }
            }
        } catch (e: Exception) {
            AiTextResult(
                success = false,
                text = "",
                providerName = displayName,
                errorMessage = "Erro ao analisar imagem: ${e.localizedMessage ?: "Erro desconhecido"}"
            )
        }
    }
}

class ThirdPartyProvider(
    private val client: OkHttpClient = defaultHttpClient()
) : AiProvider {

    override val type: AiProviderType = AiProviderType.THIRD_PARTY
    override val displayName: String = "Terceiro Provedor"

    override suspend fun generateText(
        systemPrompt: String,
        userPrompt: String,
        history: List<Pair<String, String>>,
        settings: RaphaelSettings
    ): AiTextResult = withContext(Dispatchers.IO) {
        val endpoint = settings.thirdPartyEndpoint.trim()
        val apiKey = settings.thirdPartyApiKey.trim()
        val model = settings.thirdPartyModel.trim()
        val providerLabel = settings.thirdPartyName.ifBlank { displayName }

        if (endpoint.isBlank() || apiKey.isBlank() || model.isBlank()) {
            return@withContext AiTextResult(
                success = false,
                text = "",
                providerName = providerLabel,
                errorMessage = "Terceiro provedor não configurado. Indique o URL do endpoint, modelo e chave API nas Definições."
            )
        }

        if (!endpoint.startsWith("https://")) {
            return@withContext AiTextResult(
                success = false,
                text = "",
                providerName = providerLabel,
                errorMessage = "Por segurança, o endpoint personalizado deve utilizar HTTPS."
            )
        }

        try {
            val messages = JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt)
                })
                history.takeLast(8).forEach { (role, content) ->
                    put(JSONObject().apply {
                        put("role", if (role == "USER") "user" else "assistant")
                        put("content", content)
                    })
                }
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", userPrompt)
                })
            }

            val body = JSONObject().apply {
                put("model", model)
                put("messages", messages)
            }.toString()

            val req = Request.Builder()
                .url(endpoint)
                .addHeader("Authorization", "Bearer $apiKey")
                .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val text = parseOpenAiStyleContent(raw)
                if (resp.isSuccessful && text.isNotBlank()) {
                    AiTextResult(success = true, text = text, providerName = providerLabel)
                } else {
                    AiTextResult(
                        success = false,
                        text = "",
                        providerName = providerLabel,
                        errorMessage = "$providerLabel devolveu HTTP ${resp.code}."
                    )
                }
            }
        } catch (e: Exception) {
            AiTextResult(
                success = false,
                text = "",
                providerName = providerLabel,
                errorMessage = "Falha em $providerLabel: ${e.localizedMessage ?: "Erro desconhecido"}"
            )
        }
    }

    override suspend fun generateImage(
        prompt: String,
        settings: RaphaelSettings
    ): AiImageResult {
        return AiImageResult(
            success = false,
            imageUrl = null,
            statusLabel = "Terceiro provedor configurado apenas para texto; use Gemini ou Pollinations AI para imagens.",
            providerName = settings.thirdPartyName.ifBlank { displayName },
            errorMessage = "Geração de imagens não suportada neste endpoint."
        )
    }

    override suspend fun analyzeImage(
        bitmap: Bitmap,
        question: String,
        settings: RaphaelSettings
    ): AiTextResult {
        return AiTextResult(
            success = false,
            text = "",
            providerName = settings.thirdPartyName.ifBlank { displayName },
            errorMessage = "Análise visual no terceiro provedor requer endpoint multimodal dedicado."
        )
    }
}

private suspend fun saveGeneratedBitmap(context: Context, bitmap: Bitmap): String = withContext(Dispatchers.IO) {
    val dir = File(context.filesDir, "generated_images").apply { mkdirs() }
    val outFile = File(dir, "raphael_${System.currentTimeMillis()}.png")
    FileOutputStream(outFile).use { fos ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
    }
    Uri.fromFile(outFile).toString()
}

private fun parseOpenAiStyleContent(raw: String): String {
    return try {
        val json = JSONObject(raw)
        val choices = json.optJSONArray("choices")
        if (choices != null && choices.length() > 0) {
            val message = choices.getJSONObject(0).optJSONObject("message")
            message?.optString("content")?.trim().orEmpty()
        } else {
            json.optString("text").trim().ifBlank { json.optString("content").trim() }
        }
    } catch (_: Exception) {
        if (raw.trimStart().startsWith("{")) "" else raw.trim()
    }
}

private fun scaleBitmapForUpload(bitmap: Bitmap, maxDim: Int): Bitmap {
    val maxSide = maxOf(bitmap.width, bitmap.height)
    if (maxSide <= maxDim) return bitmap
    val ratio = maxDim.toFloat() / maxSide.toFloat()
    val w = (bitmap.width * ratio).toInt().coerceAtLeast(1)
    val h = (bitmap.height * ratio).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, w, h, true)
}

fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(12, TimeUnit.SECONDS)
    .readTimeout(18, TimeUnit.SECONDS)
    .writeTimeout(15, TimeUnit.SECONDS)
    .build()
