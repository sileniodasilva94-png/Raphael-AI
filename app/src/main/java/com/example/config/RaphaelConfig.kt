package com.example.config

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.raphaelDataStore: DataStore<Preferences> by preferencesDataStore(name = "raphael_config")

enum class AiProviderType(val displayName: String) {
    GEMINI("Google Gemini (Firebase AI Logic)"),
    POLLINATIONS("Pollinations AI"),
    THIRD_PARTY("Terceiro Provedor (API Personalizada)")
}

enum class HologramThemePalette(val label: String, val hex: String) {
    CYAN_CORE("Ciano Holográfico", "#00D9FF"),
    ABYSSAL_SAPPHIRE("Safira Abissal", "#38BDF8"),
    MYSTERY_VIOLET("Violeta dos Mistérios", "#8B5CF6"),
    EMERALD_MATRIX("Esmeralda Tática", "#10B981")
}

enum class VoiceCaptureMode(val label: String) {
    INDEPENDENT_AUDIO("Núcleo Independente (Audio + Gemini)"),
    SYSTEM_OFFLINE_FALLBACK("Motor do Sistema se Offline")
}

data class RaphaelSettings(
    val userTitle: String = "Monarca das Sombras",
    val languageTag: String = "pt-PT",
    val activeProvider: AiProviderType = AiProviderType.GEMINI,
    val pollinationsApiKey: String = "",
    val pollinationsTextModel: String = "openai",
    val pollinationsImageModel: String = "flux",
    val thirdPartyName: String = "Provedor Externo",
    val thirdPartyEndpoint: String = "",
    val thirdPartyApiKey: String = "",
    val thirdPartyModel: String = "",
    val continuousListening: Boolean = true,
    val wakeWordEnabled: Boolean = false,
    val voiceOutputEnabled: Boolean = true,
    val voicePitch: Float = 0.78f,
    val voiceRate: Float = 0.96f,
    val hologramPalette: HologramThemePalette = HologramThemePalette.CYAN_CORE,
    val confirmSensitiveActions: Boolean = true,
    val autoSpeakResponses: Boolean = true,
    val voiceCaptureMode: VoiceCaptureMode = VoiceCaptureMode.INDEPENDENT_AUDIO,
    val hideInstallSetupBanner: Boolean = false
)

class RaphaelConfig(private val context: Context) {

    private object Keys {
        val USER_TITLE = stringPreferencesKey("user_title")
        val LANGUAGE_TAG = stringPreferencesKey("language_tag")
        val ACTIVE_PROVIDER = stringPreferencesKey("active_provider")
        val POLLINATIONS_KEY = stringPreferencesKey("pollinations_api_key")
        val POLLINATIONS_TEXT_MODEL = stringPreferencesKey("pollinations_text_model")
        val POLLINATIONS_IMAGE_MODEL = stringPreferencesKey("pollinations_image_model")
        val THIRD_PARTY_NAME = stringPreferencesKey("third_party_name")
        val THIRD_PARTY_ENDPOINT = stringPreferencesKey("third_party_endpoint")
        val THIRD_PARTY_KEY = stringPreferencesKey("third_party_api_key")
        val THIRD_PARTY_MODEL = stringPreferencesKey("third_party_model")
        val CONTINUOUS_LISTENING = booleanPreferencesKey("continuous_listening")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val VOICE_OUTPUT_ENABLED = booleanPreferencesKey("voice_output_enabled")
        val VOICE_PITCH = floatPreferencesKey("voice_pitch")
        val VOICE_RATE = floatPreferencesKey("voice_rate")
        val HOLOGRAM_PALETTE = stringPreferencesKey("hologram_palette")
        val CONFIRM_SENSITIVE = booleanPreferencesKey("confirm_sensitive_actions")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak_responses")
        val VOICE_CAPTURE_MODE = stringPreferencesKey("voice_capture_mode")
        val HIDE_INSTALL_SETUP_BANNER = booleanPreferencesKey("hide_install_setup_banner")
    }

    private fun parseSettings(prefs: Preferences): RaphaelSettings {
        val rawProvider = prefs[Keys.ACTIVE_PROVIDER] ?: AiProviderType.GEMINI.name
        val resolvedProvider = if (rawProvider == "GEMINI_DEMO") {
            AiProviderType.GEMINI
        } else {
            runCatching { AiProviderType.valueOf(rawProvider) }.getOrDefault(AiProviderType.GEMINI)
        }
        val paletteName = prefs[Keys.HOLOGRAM_PALETTE] ?: HologramThemePalette.CYAN_CORE.name
        val captureModeName = prefs[Keys.VOICE_CAPTURE_MODE] ?: VoiceCaptureMode.INDEPENDENT_AUDIO.name
        return RaphaelSettings(
            userTitle = prefs[Keys.USER_TITLE] ?: "Monarca das Sombras",
            languageTag = prefs[Keys.LANGUAGE_TAG] ?: "pt-PT",
            activeProvider = resolvedProvider,
            pollinationsApiKey = prefs[Keys.POLLINATIONS_KEY] ?: "",
            pollinationsTextModel = prefs[Keys.POLLINATIONS_TEXT_MODEL] ?: "openai",
            pollinationsImageModel = prefs[Keys.POLLINATIONS_IMAGE_MODEL] ?: "flux",
            thirdPartyName = prefs[Keys.THIRD_PARTY_NAME] ?: "Provedor Externo",
            thirdPartyEndpoint = prefs[Keys.THIRD_PARTY_ENDPOINT] ?: "",
            thirdPartyApiKey = prefs[Keys.THIRD_PARTY_KEY] ?: "",
            thirdPartyModel = prefs[Keys.THIRD_PARTY_MODEL] ?: "",
            continuousListening = prefs[Keys.CONTINUOUS_LISTENING] ?: true,
            wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: false,
            voiceOutputEnabled = prefs[Keys.VOICE_OUTPUT_ENABLED] ?: true,
            voicePitch = prefs[Keys.VOICE_PITCH] ?: 0.78f,
            voiceRate = prefs[Keys.VOICE_RATE] ?: 0.96f,
            hologramPalette = runCatching { HologramThemePalette.valueOf(paletteName) }
                .getOrDefault(HologramThemePalette.CYAN_CORE),
            confirmSensitiveActions = prefs[Keys.CONFIRM_SENSITIVE] ?: true,
            autoSpeakResponses = prefs[Keys.AUTO_SPEAK] ?: true,
            voiceCaptureMode = runCatching { VoiceCaptureMode.valueOf(captureModeName) }
                .getOrDefault(VoiceCaptureMode.INDEPENDENT_AUDIO),
            hideInstallSetupBanner = prefs[Keys.HIDE_INSTALL_SETUP_BANNER] ?: false
        )
    }

    val settingsFlow: Flow<RaphaelSettings> = context.raphaelDataStore.data.map(::parseSettings)

    suspend fun currentSettings(): RaphaelSettings = settingsFlow.first()

    suspend fun updateSettings(transform: (RaphaelSettings) -> RaphaelSettings) {
        context.raphaelDataStore.edit { prefs ->
            val current = parseSettings(prefs)
            val updated = transform(current)
            prefs[Keys.USER_TITLE] = updated.userTitle
            prefs[Keys.LANGUAGE_TAG] = updated.languageTag
            prefs[Keys.ACTIVE_PROVIDER] = updated.activeProvider.name
            prefs[Keys.POLLINATIONS_KEY] = updated.pollinationsApiKey
            prefs[Keys.POLLINATIONS_TEXT_MODEL] = updated.pollinationsTextModel
            prefs[Keys.POLLINATIONS_IMAGE_MODEL] = updated.pollinationsImageModel
            prefs[Keys.THIRD_PARTY_NAME] = updated.thirdPartyName
            prefs[Keys.THIRD_PARTY_ENDPOINT] = updated.thirdPartyEndpoint
            prefs[Keys.THIRD_PARTY_KEY] = updated.thirdPartyApiKey
            prefs[Keys.THIRD_PARTY_MODEL] = updated.thirdPartyModel
            prefs[Keys.CONTINUOUS_LISTENING] = updated.continuousListening
            prefs[Keys.WAKE_WORD_ENABLED] = updated.wakeWordEnabled
            prefs[Keys.VOICE_OUTPUT_ENABLED] = updated.voiceOutputEnabled
            prefs[Keys.VOICE_PITCH] = updated.voicePitch.coerceIn(0.5f, 1.4f)
            prefs[Keys.VOICE_RATE] = updated.voiceRate.coerceIn(0.6f, 1.5f)
            prefs[Keys.HOLOGRAM_PALETTE] = updated.hologramPalette.name
            prefs[Keys.CONFIRM_SENSITIVE] = updated.confirmSensitiveActions
            prefs[Keys.AUTO_SPEAK] = updated.autoSpeakResponses
            prefs[Keys.VOICE_CAPTURE_MODE] = updated.voiceCaptureMode.name
            prefs[Keys.HIDE_INSTALL_SETUP_BANNER] = updated.hideInstallSetupBanner
        }
    }
}
