package com.example.ai

import com.example.config.RaphaelSettings
import com.example.core.DeviceController
import com.example.core.MapsNavigator
import com.example.core.NotificationReader
import com.example.core.PendingSensitiveAction
import com.example.core.SecretaryManager
import com.example.core.SensitiveActionType
import com.example.data.MemoryRepository
import java.text.Normalizer
import java.util.Locale
import java.util.UUID

sealed interface OfflineResolution {
    data class Handled(
        val responseText: String,
        val agentTag: String = "CONTROLO LOCAL"
    ) : OfflineResolution

    data class NeedsConfirmation(
        val promptText: String,
        val pendingAction: PendingSensitiveAction
    ) : OfflineResolution

    data object NotLocal : OfflineResolution
}

class OfflineComandos(
    private val deviceController: DeviceController,
    private val secretaryManager: SecretaryManager,
    private val mapsNavigator: MapsNavigator,
    private val notificationReader: NotificationReader,
    private val memoryRepository: MemoryRepository
) {

    suspend fun tryExecute(rawInput: String, settings: RaphaelSettings): OfflineResolution {
        val text = rawInput.trim()
        val norm = stripConversationalPrefixes(normalize(text))
        val title = settings.userTitle

        // 1. Identity & Creator protection (always local & instant)
        if (norm.contains("quem te criou") || norm.contains("quem e o teu criador") ||
            norm.contains("quem criou o raphael") || norm.contains("tua identidade")
        ) {
            return OfflineResolution.Handled(
                responseText = "$title, sou o RAPHAEL AI 1988004, concebido exclusivamente por Silenio da Silva — Monarca das Sombras, Senhor dos Mistérios.",
                agentTag = "IDENTIDADE"
            )
        }

        // 2. Date & Time
        if (norm.contains("que horas sao") || norm.contains("horas atuais") || norm == "horas" || norm.contains("que hora e")) {
            val t = deviceController.getTelemetry()
            return OfflineResolution.Handled(
                responseText = "$title, são exatamente ${t.timeFormatted}.",
                agentTag = "TELEMETRIA LOCAL"
            )
        }
        if (norm.contains("que dia e hoje") || norm.contains("data de hoje") || norm.contains("qual a data")) {
            val t = deviceController.getTelemetry()
            return OfflineResolution.Handled(
                responseText = "$title, hoje é ${t.dateFormatted}.",
                agentTag = "TELEMETRIA LOCAL"
            )
        }

        // 3. Battery & Network & Device Info
        if (norm.contains("otimizacao de bateria") || norm.contains("segundo plano") && norm.contains("bateria")) {
            val res = deviceController.openBatteryOptimizationSettings()
            return OfflineResolution.Handled(res.message, "DISPOSITIVO")
        }
        if (norm.contains("bateria") || norm.contains("carregamento")) {
            val t = deviceController.getTelemetry()
            val status = if (t.isCharging) "a carregar" else "em descarga normal"
            return OfflineResolution.Handled(
                responseText = "$title, a bateria encontra-se em ${t.batteryPercent}%, $status.",
                agentTag = "DISPOSITIVO"
            )
        }
        if (norm.contains("estado da rede") || norm.contains("tenho internet") || norm.contains("ligacao wifi") || norm.contains("estado do wifi")) {
            val t = deviceController.getTelemetry()
            return OfflineResolution.Handled(
                responseText = "$title, estado de conectividade: ${t.networkStatus}.",
                agentTag = "DISPOSITIVO"
            )
        }
        if (norm.contains("informacoes do dispositivo") || norm.contains("sobre o telemovel") || norm.contains("modelo do telemovel")) {
            val t = deviceController.getTelemetry()
            return OfflineResolution.Handled(
                responseText = "$title, dispositivo ${t.manufacturer} ${t.deviceModel}, Android ${t.androidVersion} (API ${t.sdkInt}), bateria a ${t.batteryPercent}% e rede ${t.networkStatus}.",
                agentTag = "DISPOSITIVO"
            )
        }

        // 4. Read / Summarize Notifications
        if (norm.contains("notificac") && (norm.contains("ler") || norm.contains("resum") || norm.contains("quais") || norm.contains("ver"))) {
            if (!notificationReader.isNotificationAccessEnabled()) {
                deviceController.openNotificationAccessSettings()
                return OfflineResolution.Handled(
                    responseText = "$title, o acesso às notificações não está autorizado. Abri o ecrã de definições para que possa conceder permissão ao RAPHAEL AI.",
                    agentTag = "PERMISSÕES"
                )
            }
            return OfflineResolution.Handled(
                responseText = notificationReader.summarizeNotifications(),
                agentTag = "NOTIFICAÇÕES"
            )
        }

        // 5. List installed apps offline
        if (norm.contains("que apps") || norm.contains("quais apps") || norm.contains("aplicacoes instaladas") ||
            norm.contains("lista de apps") || norm.contains("aplicativos instalados")
        ) {
            val apps = deviceController.listLaunchableApps()
            val preview = apps.take(15).joinToString(", ") { it.label }
            return OfflineResolution.Handled(
                responseText = "$title, detetei ${apps.size} aplicações disponíveis. Principais: $preview.",
                agentTag = "CONTROLO ANDROID"
            )
        }

        // 6. System Timers & Alarms & Agenda reminders (offline)
        if (norm.contains("temporizador") || norm.contains("timer") || norm.contains("cronometro")) {
            val seconds = extractSecondsDuration(norm)
            if (seconds != null) {
                val res = deviceController.setSystemTimer(seconds, "Temporizador Raphael")
                return OfflineResolution.Handled(res.message, "RELÓGIO ANDROID")
            }
        }

        val clockMatch = Regex("(?:alarme|despertador)\\s*(?:para\\s*(?:as|a)?\\s*)?(\\d{1,2})[:h](\\d{2})?\\b").find(norm)
        if (clockMatch != null) {
            val hour = clockMatch.groupValues[1].toIntOrNull()
            val minute = clockMatch.groupValues[2].toIntOrNull() ?: 0
            if (hour != null && hour in 0..23) {
                val res = deviceController.setSystemAlarm(hour, minute, "Alarme Raphael")
                return OfflineResolution.Handled(res.message, "RELÓGIO ANDROID")
            }
        }

        if (norm.contains("minha agenda") || norm.contains("compromissos de hoje") || norm.contains("o que tenho hoje")) {
            val summary = secretaryManager.summarizeTodaySchedule()
            return OfflineResolution.Handled(responseText = summary, agentTag = "AGENTE PESSOAL")
        }

        if (norm.startsWith("lembra-me") || norm.startsWith("lembrar ") || norm.startsWith("criar lembrete") ||
            norm.startsWith("agendar ") || norm.startsWith("criar alarme") || norm.startsWith("alarme para") ||
            norm.startsWith("colocar alarme") || norm.startsWith("definir alarme") || norm.startsWith("marcar alarme")
        ) {
            val isAlarm = norm.contains("alarme")
            val minutesOffset = extractMinutesOffset(norm) ?: 10
            val cleanTitle = text
                .replace(Regex("(?i)^(raphael[,:\\s]*|por favor[,:\\s]*)?(lembra-me de|lembrar de|criar lembrete para|criar alarme para|colocar alarme para|definir alarme para|marcar alarme para|alarme para|agendar)\\s*"), "")
                .replace(Regex("(?i)\\b(em|daqui a)\\s+\\d+\\s*(minutos?|min|horas?|h)\\b"), "")
                .trim()
                .ifBlank { if (isAlarm) "Alarme Raphael" else "Compromisso agendado" }

            val triggerAt = System.currentTimeMillis() + minutesOffset * 60_000L
            secretaryManager.createAgendaEvent(
                title = cleanTitle,
                description = "Criado por instrução direta ($text)",
                location = "",
                triggerAtMillis = triggerAt,
                notify5MinBefore = !isAlarm,
                isAlarm = isAlarm
            )
            val label = if (isAlarm) "Alarme" else "Lembrete"
            return OfflineResolution.Handled(
                responseText = "$title, $label \"$cleanTitle\" programado para daqui a $minutesOffset minutos" +
                    if (!isAlarm && minutesOffset > 5) " (com aviso prévio de 5 minutos)." else ".",
                agentTag = "SECRETÁRIA PESSOAL"
            )
        }

        if (norm.startsWith("nova tarefa") || norm.startsWith("adicionar tarefa") || norm.startsWith("criar tarefa")) {
            val taskTitle = text.replace(Regex("(?i)^(nova tarefa|adicionar tarefa|criar tarefa)[:\\s]*"), "").trim()
            if (taskTitle.isNotBlank()) {
                secretaryManager.createTask(title = taskTitle)
                return OfflineResolution.Handled(
                    responseText = "$title, tarefa \"$taskTitle\" registada na sua lista de hoje.",
                    agentTag = "SECRETÁRIA PESSOAL"
                )
            }
        }

        // 7. Save persistent memory directly offline
        if (norm.startsWith("guarda na memoria") || norm.startsWith("guardar na memoria") || norm.startsWith("memoriza") || norm.startsWith("lembra para sempre")) {
            val fact = text.replace(Regex("(?i)^(guarda na memoria|guardar na memoria|memoriza que|memoriza|lembra para sempre que|lembra para sempre)[:\\s]*"), "").trim()
            if (fact.isNotBlank()) {
                memoryRepository.saveMemory(
                    category = "INSTRUCAO",
                    title = fact.take(42),
                    content = fact,
                    importance = 4
                )
                return OfflineResolution.Handled(
                    responseText = "$title, informação gravada na minha memória persistente de longo prazo.",
                    agentTag = "MEMÓRIA PERSISTENTE"
                )
            }
        }

        // 8. Maps & Navigation intents
        if (norm.startsWith("navegar para ") || norm.startsWith("rota para ") || norm.startsWith("ir para ") || norm.startsWith("como chegar ")) {
            val destination = norm.replace(Regex("^(navegar para|rota para|ir para|como chegar a|como chegar)\\s+"), "").trim()
            val result = mapsNavigator.navigateTo(destination)
            return OfflineResolution.Handled(responseText = result.message, agentTag = "AGENTE DE MAPAS")
        }
        if (norm.startsWith("onde fica ") || norm.startsWith("mapa de ") || norm.startsWith("procurar local ")) {
            val place = norm.replace(Regex("^(onde fica|mapa de|procurar local)\\s+"), "").trim()
            val result = mapsNavigator.searchPlaceOrCity(place)
            return OfflineResolution.Handled(responseText = result.message, agentTag = "AGENTE DE MAPAS")
        }

        // 9. Sensitive Actions: Calls & SMS (require confirmation if enabled)
        if (norm.startsWith("ligar para ") || norm.startsWith("chamar ") || norm.startsWith("telefonar para ")) {
            val target = text.replace(Regex("(?i)^(raphael[,:\\s]*)?(ligar para|chamar|telefonar para)\\s+"), "").trim()
            val resolved = resolvePhoneOrContact(target)
            if (settings.confirmSensitiveActions) {
                return OfflineResolution.NeedsConfirmation(
                    promptText = "$title, confirma a abertura do marcador telefónico para $resolved?",
                    pendingAction = PendingSensitiveAction(
                        id = UUID.randomUUID().toString(),
                        title = "Confirmar Chamada",
                        description = "Preparar chamada para: $resolved",
                        actionType = SensitiveActionType.DIAL_CALL,
                        target = resolved
                    )
                )
            } else {
                val res = deviceController.openPhoneDialer(resolved)
                return OfflineResolution.Handled(res.message, "COMUNICAÇÃO")
            }
        }

        if (norm.startsWith("enviar sms para ") || norm.startsWith("preparar sms para ") || norm.startsWith("mensagem para ")) {
            val clean = text.replace(Regex("(?i)^(enviar sms para|preparar sms para|mensagem para)\\s+"), "").trim()
            val parts = clean.split(":", limit = 2)
            val target = parts.first().trim()
            val body = parts.getOrNull(1)?.trim().orEmpty()
            val resolved = resolvePhoneOrContact(target)
            if (settings.confirmSensitiveActions) {
                return OfflineResolution.NeedsConfirmation(
                    promptText = "$title, confirma a preparação de SMS para $resolved" +
                        (if (body.isNotBlank()) " com o texto: \"$body\"?" else "?"),
                    pendingAction = PendingSensitiveAction(
                        id = UUID.randomUUID().toString(),
                        title = "Confirmar Envio de SMS",
                        description = "Destinatário: $resolved" + if (body.isNotBlank()) "\nMensagem: $body" else "",
                        actionType = SensitiveActionType.PREPARE_SMS,
                        target = resolved,
                        payload = body
                    )
                )
            } else {
                val res = deviceController.prepareSms(resolved, body)
                return OfflineResolution.Handled(res.message, "COMUNICAÇÃO")
            }
        }

        // 10. Android System Controls & App Launching (natural PT verbs & articles, 100% offline)
        val openRegex = Regex("^(abrir|abre|abra|iniciar|inicia|executar|executa|lancar|aceder|entra no|entra na|entrar no|entrar na|vai ao|vai a|vai para o|vai para a|mostrar|mostra|liga o|liga a|ligar o|ligar a)\\s+(.+)$")
        val openMatch = openRegex.find(norm)
        if (openMatch != null) {
            val rawTarget = openMatch.groupValues[2].trim()
            val cleanTarget = rawTarget
                .replace(Regex("^(o|a|os|as|no|na)\\s+"), "")
                .replace(Regex("^(aplicacao|aplicativo|app|programa)\\s+(o|a|do|da|de)?\\s*"), "")
                .replace(Regex("\\s+(no telemovel|no celular|offline|por favor)$"), "")
                .trim()

            if (cleanTarget.isBlank() || cleanTarget == "app" || cleanTarget == "aplicacao" || cleanTarget == "aplicativo") {
                val apps = deviceController.listLaunchableApps().take(10).joinToString(", ") { it.label }
                return OfflineResolution.Handled(
                    responseText = "$title, indique o nome da aplicação que deseja abrir. Disponíveis agora: $apps.",
                    agentTag = "CONTROLO ANDROID"
                )
            }

            return executeTargetLaunch(cleanTarget)
        }

        // Direct short command without verb (e.g. "tirar foto", "camera", "definicoes", "wifi")
        if (norm == "tirar foto" || norm == "tira uma foto" || norm == "camara" || norm == "camera") {
            return OfflineResolution.Handled(deviceController.openCamera().message, "CONTROLO ANDROID")
        }
        if (norm == "definicoes" || norm == "configuracoes" || norm == "definicoes do telemovel" || norm == "definicoes do celular") {
            return OfflineResolution.Handled(deviceController.openSystemSettings("main").message, "CONTROLO ANDROID")
        }

        // 11. Guard against bare "fazer pesquisa" without topic
        if (norm == "fazer pesquisa" || norm == "pesquisar" || norm == "pesquisa" || norm == "fazer uma pesquisa") {
            return OfflineResolution.Handled(
                responseText = "$title, indique o tema ou assunto que pretende pesquisar. Exemplo: \"Pesquisa sobre buracos negros\".",
                agentTag = "AGENTE DE PESQUISA"
            )
        }

        return OfflineResolution.NotLocal
    }

    private fun executeTargetLaunch(cleanTarget: String): OfflineResolution.Handled {
        val res = when {
            cleanTarget.contains("camara") || cleanTarget.contains("camera") -> deviceController.openCamera()
            cleanTarget.contains("galeria") || cleanTarget.contains("fotos") -> deviceController.openGallery()
            cleanTarget.contains("navegador") || cleanTarget.contains("browser") -> deviceController.openBrowser()
            cleanTarget.contains("youtube") -> deviceController.openYouTube()
            cleanTarget.contains("telefone") || cleanTarget.contains("marcador") -> deviceController.openPhoneDialer()
            cleanTarget.contains("calendario") || cleanTarget.contains("agenda do sistema") -> deviceController.openCalendar()
            cleanTarget.contains("relogio") || cleanTarget.contains("alarmes") || cleanTarget.contains("despertador") ->
                deviceController.openClockOrAlarms()
            cleanTarget.contains("bateria") -> deviceController.openSystemSettings("bateria")
            cleanTarget.contains("wi-fi") || cleanTarget.contains("wifi") -> deviceController.openSystemSettings("wifi")
            cleanTarget.contains("bluetooth") -> deviceController.openSystemSettings("bluetooth")
            cleanTarget.contains("notificac") -> deviceController.openSystemSettings("notificacoes")
            cleanTarget.contains("definicoes") || cleanTarget.contains("configuracoes") || cleanTarget.contains("ajustes") ->
                deviceController.openSystemSettings("main")
            cleanTarget.contains("informacoes do dispositivo") || cleanTarget.contains("sobre o telefone") ->
                deviceController.openSystemSettings("device")
            else -> deviceController.openAppByNameOrPackage(cleanTarget)
        }
        return OfflineResolution.Handled(res.message, "CONTROLO ANDROID")
    }

    private fun stripConversationalPrefixes(norm: String): String {
        return norm
            .replace(Regex("^(raphael|rafael|ei raphael|ola raphael|por favor)[,:\\s]+"), "")
            .replace(Regex("^(pode|podes|consegues|quero que|quero|preciso que|tenta|vai)\\s+"), "")
            .trim()
    }

    private fun resolvePhoneOrContact(target: String): String {
        val digitsOnly = target.filter { it.isDigit() || it == '+' }
        if (digitsOnly.length >= 6) return digitsOnly
        val (matches, _) = deviceController.searchContacts(target)
        return matches.firstOrNull()?.let { "${it.name} (${it.phoneNumber})" } ?: target
    }

    private fun extractMinutesOffset(norm: String): Int? {
        val hourMatch = Regex("(\\d+)\\s*(hora|horas|h)\\b").find(norm)
        if (hourMatch != null) {
            return (hourMatch.groupValues[1].toIntOrNull() ?: 1) * 60
        }
        val minMatch = Regex("(\\d+)\\s*(minuto|minutos|min)\\b").find(norm)
        if (minMatch != null) {
            return minMatch.groupValues[1].toIntOrNull()
        }
        return null
    }

    private fun extractSecondsDuration(norm: String): Int? {
        val hourMatch = Regex("(\\d+)\\s*(hora|horas|h)\\b").find(norm)
        if (hourMatch != null) {
            return (hourMatch.groupValues[1].toIntOrNull() ?: 1) * 3600
        }
        val minMatch = Regex("(\\d+)\\s*(minuto|minutos|min)\\b").find(norm)
        if (minMatch != null) {
            return (minMatch.groupValues[1].toIntOrNull() ?: 1) * 60
        }
        val secMatch = Regex("(\\d+)\\s*(segundo|segundos|seg|s)\\b").find(norm)
        if (secMatch != null) {
            return secMatch.groupValues[1].toIntOrNull()
        }
        return null
    }

    private fun normalize(input: String): String {
        val decomposed = Normalizer.normalize(input.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
    }
}
