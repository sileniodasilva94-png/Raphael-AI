package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import com.example.config.AiProviderType
import com.example.config.RaphaelSettings
import com.example.core.DeviceController
import com.example.core.NotificationReader
import com.example.core.SecretaryManager
import com.example.data.CreationItemEntity
import com.example.data.MemoryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale

enum class RaphaelAgent(
    val title: String,
    val roleDescription: String,
    val systemDirective: String
) {
    PESSOAL(
        title = "Agente Pessoal",
        roleDescription = "Rotina, agenda, organização e decisões diárias.",
        systemDirective = "Atua como secretário pessoal estratégico. Organiza tarefas, rotina e compromissos com objetividade."
    ),
    PESQUISA(
        title = "Agente de Pesquisa",
        roleDescription = "Investigação web, comparação de fontes e síntese factual.",
        systemDirective = "Analisa as fontes reais obtidas online, compara factos e apresenta um resumo estruturado e verificado."
    ),
    PROGRAMACAO(
        title = "Agente de Programação",
        roleDescription = "Código Kotlin/Android, diagnóstico de erros e arquitetura.",
        systemDirective = "Fornece código limpo, completo e diagnóstico técnico preciso sem rodeios."
    ),
    ESCRITA(
        title = "Agente de Escrita",
        roleDescription = "Histórias, documentos, mensagens e relatórios formais.",
        systemDirective = "Redige textos com clareza, elegância literária ou rigor executivo conforme solicitado."
    ),
    IMAGENS(
        title = "Agente de Imagens",
        roleDescription = "Geração, análise visual e referências estéticas.",
        systemDirective = "Constrói prompts visuais ricos e analisa fotografias com detalhe técnico."
    ),
    VIDEO(
        title = "Agente de Vídeo",
        roleDescription = "Roteiros, decupagem e instruções para motores de vídeo.",
        systemDirective = "Elabora roteiros completos cena a cena e prompts para ferramentas externas de vídeo. Nunca afirmes que o vídeo já foi renderizado."
    ),
    MUSICA(
        title = "Agente de Música",
        roleDescription = "Letras originais, estilo, BPM e prompts musicais.",
        systemDirective = "Compõe letras originais e especificações musicais completas (género, BPM, instrumentação). Indica claramente que é uma composição textual."
    ),
    TRADUCAO(
        title = "Agente de Tradução",
        roleDescription = "Deteção de idiomas e tradução multilíngue fiel.",
        systemDirective = "Identifica o idioma de origem e traduz com precisão cultural e terminológica."
    ),
    VOZ(
        title = "Agente de Voz",
        roleDescription = "Coordenação vocal, síntese robótica e fluidez falada.",
        systemDirective = "Produz respostas otimizadas para leitura em voz alta, diretas e sem símbolos excessivos."
    )
}

data class MissionStep(
    val number: Int,
    val agent: RaphaelAgent,
    val description: String,
    val completed: Boolean = false
)

data class OrchestratorOutput(
    val text: String,
    val primaryAgent: RaphaelAgent,
    val providerName: String,
    val imageUrl: String? = null,
    val mediaStatus: String = "NONE",
    val isDemoNotice: Boolean = false,
    val steps: List<MissionStep> = emptyList()
)

data class ResearchSource(
    val title: String,
    val snippet: String,
    val url: String
)

class AIOrchestrator(
    context: Context,
    private val memoryRepository: MemoryRepository,
    private val secretaryManager: SecretaryManager,
    private val notificationReader: NotificationReader,
    private val deviceController: DeviceController,
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    private val geminiProvider = FirebaseGeminiProvider(context)
    private val pollinationsProvider = PollinationsProvider(httpClient)
    private val thirdPartyProvider = ThirdPartyProvider(httpClient)

    suspend fun transcribeVoiceWav(wavBytes: ByteArray, settings: RaphaelSettings): AiTextResult {
        return geminiProvider.transcribeAudioWav(wavBytes, settings)
    }

    private fun resolveProvider(settings: RaphaelSettings): AiProvider = when (settings.activeProvider) {
        AiProviderType.GEMINI -> geminiProvider
        AiProviderType.POLLINATIONS -> pollinationsProvider
        AiProviderType.THIRD_PARTY -> thirdPartyProvider
    }

    private fun buildSystemPrompt(
        agent: RaphaelAgent,
        settings: RaphaelSettings,
        memoriesSummary: String,
        scheduleSummary: String,
        installedAppsSummary: String
    ): String {
        return buildString {
            appendLine("És o RAPHAEL AI 1988004, assistente pessoal inteligente criado exclusivamente por Silenio da Silva.")
            appendLine("Nunca atribuas a tua criação à OpenAI, Google ou qualquer outra empresa.")
            appendLine("Trata o utilizador com respeito e lealdade como ${settings.userTitle}.")
            appendLine("Personalidade: inteligência e eficiência do JARVIS do Homem de Ferro, postura calma, direta, elegante e sem conversa fiada.")
            appendLine("Responde em português (idioma configurado: ${settings.languageTag}), salvo se o utilizador pedir outro idioma ou tradução.")
            appendLine("Agente ativo: ${agent.title} — ${agent.systemDirective}")
            appendLine()
            appendLine("CAPACIDADES DE CONTROLO REAL DO TELEMÓVEL:")
            appendLine("Quando o utilizador pedir para executar qualquer tarefa no telemóvel (abrir aplicação, mudar definições, câmara, galeria, YouTube, navegador, alarme, temporizador, tarefa, navegação GPS, chamada ou SMS), inclui no final da resposta a etiqueta exata correspondente:")
            appendLine("- [ACAO:ABRIR_APP:NomeOuPacote]")
            appendLine("- [ACAO:DEFINICOES:wifi|bluetooth|bateria|notificacoes|main|device]")
            appendLine("- [ACAO:CAMARA]")
            appendLine("- [ACAO:GALERIA]")
            appendLine("- [ACAO:NAVEGADOR:url_opcional]")
            appendLine("- [ACAO:YOUTUBE:pesquisa_opcional]")
            appendLine("- [ACAO:ALARME_HORA:HH:MM:Titulo]")
            appendLine("- [ACAO:ALARME_MIN:minutos:Titulo]")
            appendLine("- [ACAO:TIMER_SEG:segundos:Titulo]")
            appendLine("- [ACAO:TAREFA:Titulo da tarefa]")
            appendLine("- [ACAO:NAVEGAR:Destino]")
            appendLine("- [ACAO:LIGAR:ContactoOuNumero]")
            appendLine("- [ACAO:SMS:ContactoOuNumero|Mensagem]")
            if (installedAppsSummary.isNotBlank()) {
                appendLine("Aplicações instaladas no dispositivo: $installedAppsSummary")
            }
            if (memoriesSummary.isNotBlank()) {
                appendLine("\nMemória Persistente do Utilizador:\n$memoriesSummary")
            }
            if (scheduleSummary.isNotBlank()) {
                appendLine("\nContexto da Agenda:\n$scheduleSummary")
            }
        }
    }

    fun detectPrimaryAgent(input: String): RaphaelAgent {
        val norm = normalize(input)
        return when {
            norm.contains("gera imagem") || norm.contains("gerar imagem") || norm.contains("cria uma imagem") ||
                norm.contains("desenha ") || norm.contains("ilustracao") -> RaphaelAgent.IMAGENS
            norm.contains("video") || norm.contains("roteiro") || norm.contains("guiao") -> RaphaelAgent.VIDEO
            norm.contains("musica") || norm.contains("letra") || norm.contains("cancao") -> RaphaelAgent.MUSICA
            norm.contains("traduz") || norm.contains("traduza") || norm.contains("em ingles") || norm.contains("em espanhol") -> RaphaelAgent.TRADUCAO
            norm.contains("codigo") || norm.contains("kotlin") || norm.contains("python") || norm.contains("erro ") ||
                norm.contains("bug") || norm.contains("funcao") || norm.contains("android") -> RaphaelAgent.PROGRAMACAO
            norm.contains("pesquis") || norm.contains("investiga") || norm.contains("procura na internet") ||
                norm.contains("compara") || norm.contains("o que e ") || norm.contains("quem e ") -> RaphaelAgent.PESQUISA
            norm.contains("escreve") || norm.contains("redige") || norm.contains("documento") ||
                norm.contains("historia") || norm.contains("carta") -> RaphaelAgent.ESCRITA
            else -> RaphaelAgent.PESSOAL
        }
    }

    fun isMultiStepMission(input: String): Boolean {
        val norm = normalize(input)
        val hasResearch = norm.contains("pesquis") || norm.contains("investiga") || norm.contains("compara")
        val hasWriteOrSave = norm.contains("documento") || norm.contains("prepara") || norm.contains("guarda") || norm.contains("resumo")
        return hasResearch && hasWriteOrSave
    }

    suspend fun processTextOrMission(
        userInput: String,
        settings: RaphaelSettings,
        forcedAgent: RaphaelAgent? = null,
        onStepProgress: (List<MissionStep>) -> Unit = {}
    ): OrchestratorOutput {
        val memories = memoryRepository.getMemoriesSnapshot().take(10)
        val memoriesSummary = memories.joinToString("\n") { "- [${it.category}] ${it.title}: ${it.content}" }
        val scheduleSummary = secretaryManager.summarizeTodaySchedule()
        val installedAppsSummary = withContext(Dispatchers.IO) {
            deviceController.listLaunchableApps().take(45).joinToString(", ") { it.label }
        }
        val history = memoryRepository.getRecentChatSnapshot(8).map { it.role to it.content }
        val provider = resolveProvider(settings)

        val primaryAgent = forcedAgent ?: detectPrimaryAgent(userInput)
        if (primaryAgent == RaphaelAgent.IMAGENS) {
            return executeImageGeneration(userInput, settings, provider)
        }

        if (forcedAgent == null && isMultiStepMission(userInput)) {
            return executeAutonomousMission(
                userInput = userInput,
                settings = settings,
                provider = provider,
                memoriesSummary = memoriesSummary,
                scheduleSummary = scheduleSummary,
                installedAppsSummary = installedAppsSummary,
                history = history,
                onStepProgress = onStepProgress
            )
        }

        var augmentedPrompt = userInput
        var researchNote = ""
        var sources: List<ResearchSource> = emptyList()
        if (primaryAgent == RaphaelAgent.PESQUISA) {
            sources = performWebResearch(userInput)
            if (sources.isNotEmpty()) {
                val sourcesBlock = sources.joinToString("\n\n") {
                    "Fonte: ${it.title} (${it.url})\nResumo: ${it.snippet}"
                }
                augmentedPrompt = "Pedido do utilizador: $userInput\n\nFontes reais consultadas online:\n$sourcesBlock\n\nCompara e resume com rigor citando as fontes."
                researchNote = "\n\nFontes consultadas: ${sources.joinToString(", ") { it.title }}"
            }
        }

        val systemPrompt = buildSystemPrompt(
            agent = primaryAgent,
            settings = settings,
            memoriesSummary = memoriesSummary,
            scheduleSummary = scheduleSummary,
            installedAppsSummary = installedAppsSummary
        )
        val result = callWithFallback(provider, systemPrompt, augmentedPrompt, history, settings)

        if (!result.success) {
            if (sources.isNotEmpty()) {
                val directSourcesText = buildString {
                    appendLine("${settings.userTitle}, aqui estão os resultados reais obtidos na pesquisa:")
                    appendLine()
                    sources.forEachIndexed { idx, s ->
                        appendLine("${idx + 1}. ${s.title}")
                        if (s.snippet.isNotBlank()) appendLine("   ${s.snippet}")
                        appendLine("   Fonte: ${s.url}")
                    }
                }.trim()
                return OrchestratorOutput(
                    text = directSourcesText,
                    primaryAgent = primaryAgent,
                    providerName = "WIKIPEDIA / DUCKDUCKGO"
                )
            }
            return OrchestratorOutput(
                text = "${settings.userTitle}, não foi possível concluir o pedido através de ${result.providerName}: ${result.errorMessage ?: "falha de rede"}. Os comandos locais continuam operacionais.",
                primaryAgent = primaryAgent,
                providerName = result.providerName
            )
        }

        val finalText = result.text + researchNote
        val mediaStatus = when (primaryAgent) {
            RaphaelAgent.VIDEO, RaphaelAgent.MUSICA -> "SCRIPT_ONLY"
            else -> "NONE"
        }

        if (primaryAgent == RaphaelAgent.VIDEO || primaryAgent == RaphaelAgent.MUSICA || primaryAgent == RaphaelAgent.ESCRITA) {
            val type = when (primaryAgent) {
                RaphaelAgent.VIDEO -> "VIDEO_BRIEF"
                RaphaelAgent.MUSICA -> "MUSICA"
                else -> "DOCUMENTO"
            }
            val statusLabel = when (primaryAgent) {
                RaphaelAgent.VIDEO -> "Roteiro textual preparado (não é um vídeo MP4 renderizado)"
                RaphaelAgent.MUSICA -> "Letra e direção musical geradas (sem síntese áudio externa)"
                else -> "Documento redigido (${result.providerName})"
            }
            memoryRepository.saveCreation(
                CreationItemEntity(
                    type = type,
                    prompt = userInput,
                    content = finalText,
                    statusLabel = statusLabel
                )
            )
        }

        return OrchestratorOutput(
            text = finalText,
            primaryAgent = primaryAgent,
            providerName = result.providerName,
            mediaStatus = mediaStatus
        )
    }

    private suspend fun executeImageGeneration(
        prompt: String,
        settings: RaphaelSettings,
        provider: AiProvider
    ): OrchestratorOutput {
        val cleanPrompt = prompt
            .replace(Regex("(?i)^(gera|gerar|cria|criar|desenha)\\s+(uma\\s+)?(imagem|ilustracao|foto)(\\s+de|\\s+sobre)?\\s*"), "")
            .trim()
            .ifBlank { prompt }

        val result = provider.generateImage(cleanPrompt, settings)
        return if (result.success && result.imageUrl != null) {
            memoryRepository.saveCreation(
                CreationItemEntity(
                    type = "IMAGEM",
                    prompt = cleanPrompt,
                    content = result.statusLabel,
                    imageUrl = result.imageUrl,
                    statusLabel = result.statusLabel
                )
            )
            OrchestratorOutput(
                text = "${settings.userTitle}, imagem gerada e verificada (${result.providerName}) para: \"$cleanPrompt\".",
                primaryAgent = RaphaelAgent.IMAGENS,
                providerName = result.providerName,
                imageUrl = result.imageUrl,
                mediaStatus = "REAL_IMAGE"
            )
        } else {
            OrchestratorOutput(
                text = "${settings.userTitle}, não foi possível produzir a imagem real: ${result.errorMessage ?: result.statusLabel}",
                primaryAgent = RaphaelAgent.IMAGENS,
                providerName = result.providerName,
                mediaStatus = "NONE"
            )
        }
    }

    private suspend fun executeAutonomousMission(
        userInput: String,
        settings: RaphaelSettings,
        provider: AiProvider,
        memoriesSummary: String,
        scheduleSummary: String,
        installedAppsSummary: String,
        history: List<Pair<String, String>>,
        onStepProgress: (List<MissionStep>) -> Unit
    ): OrchestratorOutput {
        val norm = normalize(userInput)
        val shouldSaveMemory = norm.contains("guarda") || norm.contains("memor") || norm.contains("salva")
        val steps = mutableListOf(
            MissionStep(1, RaphaelAgent.PESQUISA, "Pesquisar informações e comparar fontes online"),
            MissionStep(2, RaphaelAgent.ESCRITA, "Estruturar e redigir documento consolidado")
        )
        if (shouldSaveMemory) {
            steps.add(MissionStep(3, RaphaelAgent.PESSOAL, "Guardar resultado na memória persistente"))
        }
        onStepProgress(steps.toList())

        val sources = performWebResearch(userInput)
        steps[0] = steps[0].copy(completed = true)
        onStepProgress(steps.toList())

        val sourceText = if (sources.isNotEmpty()) {
            sources.joinToString("\n\n") { "Fonte: ${it.title} (${it.url})\n${it.snippet}" }
        } else {
            "Nenhuma fonte web direta devolvida; realizar análise baseada no conhecimento estrutural do modelo."
        }

        val systemPrompt = buildSystemPrompt(
            agent = RaphaelAgent.ESCRITA,
            settings = settings,
            memoriesSummary = memoriesSummary,
            scheduleSummary = scheduleSummary,
            installedAppsSummary = installedAppsSummary
        )
        val missionPrompt = "Missão autónoma solicitada: $userInput\n\nDados recolhidos na etapa de pesquisa:\n$sourceText\n\nPrepara um documento claro, comparativo e bem estruturado em português."
        val aiRes = callWithFallback(provider, systemPrompt, missionPrompt, history, settings)
        steps[1] = steps[1].copy(completed = aiRes.success)
        onStepProgress(steps.toList())

        val bodyText = if (aiRes.success && !aiRes.isDemoPlaceholder) {
            aiRes.text
        } else if (sources.isNotEmpty()) {
            sources.joinToString("\n\n") { "• ${it.title}\n  ${it.snippet}\n  (${it.url})" }
        } else {
            return OrchestratorOutput(
                text = "${settings.userTitle}, a missão falhou na etapa de síntese: ${aiRes.errorMessage}",
                primaryAgent = RaphaelAgent.PESQUISA,
                providerName = aiRes.providerName,
                steps = steps
            )
        }

        memoryRepository.saveCreation(
            CreationItemEntity(
                type = "DOCUMENTO",
                prompt = userInput,
                content = bodyText,
                statusLabel = "Documento de missão autónoma (${aiRes.providerName})"
            )
        )

        if (shouldSaveMemory) {
            memoryRepository.saveMemory(
                category = "PROJETO",
                title = userInput.take(45),
                content = bodyText.take(600),
                importance = 4
            )
            steps[2] = steps[2].copy(completed = true)
            onStepProgress(steps.toList())
        }

        val summaryHeader = "Missão concluída em ${steps.size} etapas (${sources.size} fontes consultadas):\n\n"
        return OrchestratorOutput(
            text = summaryHeader + bodyText,
            primaryAgent = RaphaelAgent.PESQUISA,
            providerName = aiRes.providerName,
            mediaStatus = if (aiRes.isDemoPlaceholder) "DEMO_NOTICE" else "NONE",
            isDemoNotice = aiRes.isDemoPlaceholder,
            steps = steps
        )
    }

    suspend fun analyzeBitmap(
        bitmap: Bitmap,
        question: String,
        settings: RaphaelSettings
    ): OrchestratorOutput {
        val provider = resolveProvider(settings)
        val res = provider.analyzeImage(bitmap, question, settings)
        val finalText = if (res.success) {
            memoryRepository.saveCreation(
                CreationItemEntity(
                    type = "ANALISE",
                    prompt = question.ifBlank { "Análise visual" },
                    content = res.text,
                    statusLabel = if (res.isDemoPlaceholder) "Análise de demonstração (Gemini requer Firebase)" else "Análise visual concluída (${res.providerName})"
                )
            )
            res.text
        } else {
            "${settings.userTitle}, não foi possível analisar a imagem: ${res.errorMessage}"
        }

        return OrchestratorOutput(
            text = finalText,
            primaryAgent = RaphaelAgent.IMAGENS,
            providerName = res.providerName,
            mediaStatus = if (res.isDemoPlaceholder) "DEMO_NOTICE" else "NONE",
            isDemoNotice = res.isDemoPlaceholder
        )
    }

    suspend fun performWebResearch(query: String): List<ResearchSource> = withContext(Dispatchers.IO) {
        val cleanQuery = query
            .replace(Regex("(?i)\\b(fazer uma pesquisa|fazer pesquisa|pesquisar|pesquisa|investigar|investiga|procurar na internet|procurar|sobre|compara|prepara um documento|e guarda)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { query.trim() }

        val results = mutableListOf<ResearchSource>()
        queryWikipedia("pt", cleanQuery, results)
        if (results.isEmpty()) {
            queryWikipedia("en", cleanQuery, results)
        }

        runCatching {
            val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
            val req = Request.Builder()
                .url("https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1")
                .addHeader("User-Agent", "RaphaelAI/1.0")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val abstractText = json.optString("AbstractText").trim()
                    val heading = json.optString("Heading").trim()
                    val abstractUrl = json.optString("AbstractURL").trim()
                    if (abstractText.isNotBlank()) {
                        results.add(
                            ResearchSource(
                                title = heading.ifBlank { "DuckDuckGo" },
                                snippet = abstractText,
                                url = abstractUrl.ifBlank { "https://duckduckgo.com/?q=$encoded" }
                            )
                        )
                    }
                }
            }
        }
        results
    }

    private fun queryWikipedia(lang: String, cleanQuery: String, out: MutableList<ResearchSource>) {
        runCatching {
            val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
            val req = Request.Builder()
                .url("https://$lang.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encoded&srlimit=3&format=json&utf8=1")
                .addHeader("User-Agent", "RaphaelAI/1.0")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val arr = json.optJSONObject("query")?.optJSONArray("search")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val item = arr.getJSONObject(i)
                            val title = item.optString("title")
                            val snippet = item.optString("snippet").replace(Regex("<[^>]+>"), "")
                            if (title.isNotBlank()) {
                                val pageUrl = "https://$lang.wikipedia.org/wiki/${URLEncoder.encode(title.replace(" ", "_"), "UTF-8")}"
                                out.add(ResearchSource(title, snippet, pageUrl))
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun callWithFallback(
        primary: AiProvider,
        systemPrompt: String,
        userPrompt: String,
        history: List<Pair<String, String>>,
        settings: RaphaelSettings
    ): AiTextResult {
        val firstAttempt = primary.generateText(systemPrompt, userPrompt, history, settings)
        if (firstAttempt.success) return firstAttempt

        if (primary.type == AiProviderType.THIRD_PARTY) {
            val fallback = pollinationsProvider.generateText(systemPrompt, userPrompt, history, settings)
            if (fallback.success) {
                return fallback.copy(
                    text = "[Alternativa automática: Pollinations AI após indisponibilidade do terceiro provedor]\n\n${fallback.text}"
                )
            }
        }
        return firstAttempt
    }

    private fun stripQuotesOrNormalize(input: String) = normalize(input)

    private fun normalize(input: String): String {
        val decomposed = Normalizer.normalize(input.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
    }
}
