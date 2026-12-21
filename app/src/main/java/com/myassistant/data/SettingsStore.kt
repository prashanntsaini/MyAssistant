package com.myassistant.data

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.myassistant.control.UiPolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")


/** How the assistant screen looks while it is active (Settings > Look). */
enum class GlowStyle(val label: String) { BOTTOM_GLOW("Edge + bottom glow"), EDGE_GLOW("Edge glow") }

/** How fast the assistant works the screen. Slower gives you more time to follow along. */
enum class ActionSpeed(val label: String, val factor: Float) {
    SLOW("Slow", 1.8f), NORMAL("Normal", 1.0f), FAST("Fast", 0.5f), TURBO("Turbo", 0.3f),
    /** About 4 taps a second: no human-like waits, screen checked every 40 ms. For your own commands on your own phone. */
    RAPID("Rapid", 0.2f)
}

/**
 * How much the assistant trades depth for speed. Turbo answers at once and searches the web only when the answer
 * depends on today's facts; Deep researches first and writes long answers (the old behaviour).
 * [timeoutSec] is how long one request to an AI may take before the next model is tried. [effort] is the
 * "thinking" level asked from models that support it (null = the model's own default).
 */
enum class SpeedMode(val label: String, val hint: String, val timeoutSec: Long, val effort: String?, val recentChats: Int) {
    TURBO("Turbo", "Fastest. Short direct answers, searches only when needed", 20, "low", 6),
    BALANCED("Balanced", "Quick answers, a little checking", 35, null, 10),
    DEEP("Deep", "Slower. Researches first and writes long answers", 90, "medium", 60)
}

/** How long replies are. Applies on top of the speed mode. */
enum class ReplyLength(val label: String) { SHORT("Short"), NORMAL("Normal"), DETAILED("Detailed") }

/** The language of replies. Auto follows the language you speak or type. */
enum class ReplyLanguage(val label: String) { AUTO("Auto"), HINGLISH("Hinglish"), ENGLISH("English"), HINDI("हिंदी") }

/** When replies are read aloud. Typed messages can be answered silently. */
enum class SpeakReplies(val label: String) { ALWAYS("Always"), VOICE_ONLY("Only after I speak"), NEVER("Never") }

/** Visual effects. Auto switches blur and animations off on phones with little memory so the app stays smooth. */
enum class PerfMode(val label: String) { AUTO("Auto"), FULL("Full effects"), LITE("Lite") }
enum class VisualTheme(val label: String) { AUTO("Auto"), LIGHT("Light"), DARK("Dark") }

/** Colours of the glow and card for listening, thinking and speaking. Chosen in Settings > Look. */
enum class GlowPalette(val label: String, val listen: Int, val think: Int, val speak: Int) {
    AURORA("Aurora", 0xFF59D1FF.toInt(), 0xFFFFA847.toInt(), 0xFFFFBD94.toInt()),
    SUNSET("Sunset", 0xFFFF8A65.toInt(), 0xFFFFD54F.toInt(), 0xFFFF6FA8.toInt()),
    OCEAN("Ocean", 0xFF4FC3F7.toInt(), 0xFF5C7CFA.toInt(), 0xFF2EE6C5.toInt()),
    FOREST("Forest", 0xFF69F0AE.toInt(), 0xFFD4E157.toInt(), 0xFF80CBC4.toInt()),
    VIOLET("Violet", 0xFFB388FF.toInt(), 0xFFFF80AB.toInt(), 0xFFE1BEE7.toInt()),
    MONO("White", 0xFFFFFFFF.toInt(), 0xFFE0E0E0.toInt(), 0xFFF5F5F5.toInt()),
    CUSTOM("Custom", 0, 0, 0);

    /** Listening, thinking and speaking colours. Custom is made from one hue (0..360). */
    fun colors(hue: Float): IntArray {
        if (this != CUSTOM) return intArrayOf(listen, think, speak)
        fun tone(h: Float, saturation: Float): Int =
            android.graphics.Color.HSVToColor(floatArrayOf(((h % 360f) + 360f) % 360f, saturation, 1f))
        return intArrayOf(tone(hue, 0.55f), tone(hue + 40f, 0.7f), tone(hue - 40f, 0.45f))
    }
}

/** Whether the glow and card show while Mevora itself is on screen. Over other apps they always show. */
enum class InAppGlow(val label: String) { BRIEF("First 2 seconds"), ALWAYS("Always"), OFF("Never") }

/** Which wake word engine listens in the background. OFFLINE needs no account or key. */
enum class WakeEngineType(val label: String) { OFFLINE("Offline (no key)"), PICOVOICE("Picovoice (needs key)") }

data class Settings(
    val assistantName: String = "Mevora",
    val personality: String = "Short and friendly",
    val enabled: Boolean = true,
    val speechLocale: String = "en-IN",
    /** Claude model. The other providers have their own model fields below. */
    val model: String = Provider.ULTRA.defaultModel,
    val geminiModel: String = Provider.GEMINI.defaultModel,
    val groqModel: String = Provider.GROQ.defaultModel,
    val openRouterModel: String = Provider.OPENROUTER.defaultModel,
    /** Names of Provider values, first one is tried first. */
    val providerOrder: List<String> = Provider.defaultOrder,
    val disabledProviders: Set<String> = emptySet(),
    val allowedApps: Set<String> = UiPolicy.defaultAllowed,
    /** Keep listening after each command. */
    val handsFree: Boolean = true,
    /** Mevora Nano picked: answer only with the model on this phone. */
    val offlineOnly: Boolean = false,
    /** Simple commands (alarm, timer, reminder, volume, lists, spending...) run at once from rules, with no AI wait. */
    val quickTasks: Boolean = true,
    /** Quick tasks are confirmed on screen only, without speaking. */
    val quickQuiet: Boolean = true,
    /** Quick tasks run in the background: no glow, no speaking, only a small toast. */
    val quickBackground: Boolean = true,
    /** A small AI model on this phone decides simple commands by itself. Needs a model file. */
    val onDeviceAi: Boolean = false,
    val onDeviceModelPath: String = "",
    /** The small floating button over other apps. Off until the owner turns it on; it has a cross to close it. */
    val floatingBubble: Boolean = false,
    /** Screen control in every app except sensitive ones. */
    val controlAll: Boolean = false,
    val dmCap: Int = 20,
    /** Pace of taps, scrolls and waits while the assistant controls the screen. */
    val actionSpeed: ActionSpeed = ActionSpeed.RAPID,
    val followCap: Int = 20,
    /** Send to a person saved in Settings > Contacts without the Yes / No question. The daily message cap still applies. */
    val fastSend: Boolean = false,
    /** Name of an installed text-to-speech voice. Empty means the phone's default for the language. */
    val ttsVoice: String = "",
    val ttsRate: Float = 1.0f,
    val ttsPitch: Float = 1.0f,
    /** Speak in the owner's cloned voice when one exists. Off means the phone's voice only. */
    val useClonedVoice: Boolean = true,
    /** Id of the voice at the provider. Empty until Voice Studio has created one. */
    val cloneVoiceId: String = "",
    /** The owner confirmed in Voice Studio that the voice is their own. Reset when the voice is deleted. */
    val voiceConsent: Boolean = false,
    val voiceModel: String = "eleven_multilingual_v2",
    val voiceStability: Float = 0.5f,
    val voiceSimilarity: Float = 0.8f,
    /** Ids of skills (see SkillCatalog) the owner switched off on the Skills screen. */
    val disabledSkills: Set<String> = emptySet(),
    /** Background wake word (Porcupine). Off until the owner turns it on and adds a Picovoice key. */
    val wakeEnabled: Boolean = false,
    val wakeEngine: WakeEngineType = WakeEngineType.OFFLINE,
    val wakeSensitivity: Float = 0.5f,
    /** A custom .ppn file was imported (kept as wake.ppn). Otherwise the built-in "Jarvis" word is used. */
    val wakeCustomPpn: Boolean = false,
    /** Send Claude requests through the owner's own proxy, so the Anthropic key is not on the phone. */
    val proxyEnabled: Boolean = true,
    val proxyUrl: String = DEFAULT_SERVER_URL,
    /** Phase 7A "Look": the colourful assistant screen. */
    val glowStyle: GlowStyle = GlowStyle.BOTTOM_GLOW,
    val glowIntensity: Float = 0.8f,
    val glowPalette: GlowPalette = GlowPalette.AURORA,
    val glowHue: Float = 200f,
    val inAppGlow: InAppGlow = InAppGlow.BRIEF,
    /** Off means reduced motion: the glow still follows your voice but flows very slowly. */
    val visualAnimations: Boolean = true,
    val showWords: Boolean = true,
    val visualTheme: VisualTheme = VisualTheme.AUTO,
    /** Realtime voice (Gemini Live): the mic button, bubble and wake word start a live conversation. */
    val liveDefault: Boolean = true,
    val liveModel: String = DEFAULT_LIVE_MODEL,
    val liveVoice: String = "Puck",
    /** Send a small picture of the screen to the assistant about once a second while live (off until the owner turns it on). */
    val liveScreenShare: Boolean = true,
    /** Live stays on (longer quiet time, keeps listening) while WhatsApp, Telegram or Instagram is in front. */
    val liveStayInChats: Boolean = true,
    /** Live says a short bye and ends by itself once a YouTube video has started, so it does not talk over the video. */
    val liveByeAfterVideo: Boolean = true,
    /** v20: speed and reply style. */
    val speedMode: SpeedMode = SpeedMode.TURBO,
    val replyLength: ReplyLength = ReplyLength.NORMAL,
    val replyLanguage: ReplyLanguage = ReplyLanguage.AUTO,
    val emojis: Boolean = true,
    val speakReplies: SpeakReplies = SpeakReplies.VOICE_ONLY,
    val perfMode: PerfMode = PerfMode.AUTO,
    /** Open the connection to the server and load the phone's AI early, so the first answer does not wait. */
    val preConnect: Boolean = true
) {
    /** Server mode: every AI and voice request goes through the owner's Render server, which holds all the keys. */
    val serverMode: Boolean get() = proxyUrl.isNotBlank()

    fun modelFor(provider: Provider): String = when (provider) {
        Provider.ULTRA -> model
        Provider.GEMINI -> geminiModel
        Provider.GROQ -> groqModel
        Provider.OPENROUTER -> openRouterModel
    }.trim().ifEmpty { provider.defaultModel }

    fun withModel(provider: Provider, value: String): Settings = when (provider) {
        Provider.ULTRA -> copy(model = value)
        Provider.GEMINI -> copy(geminiModel = value)
        Provider.GROQ -> copy(groqModel = value)
        Provider.OPENROUTER -> copy(openRouterModel = value)
    }

    /** Makes this model the first choice, so its own API key is used from the next command. */
    fun select(p: Provider): Settings = copy(
        providerOrder = listOf(p.name) + orderedProviders().filter { it != p }.map { it.name },
        disabledProviders = disabledProviders - p.name
    )

    /** All providers in the saved order, with any missing ones added at the end. */
    fun orderedProviders(): List<Provider> {
        val saved = providerOrder.mapNotNull { Provider.byName(it) }.distinct()
        return saved + Provider.entries.filterNot { it in saved }
    }
}

/** Realtime (Gemini Live API) model. Editable in Settings > Live, because Google renames these. */
const val DEFAULT_LIVE_MODEL = "gemini-3.8-live"

/** Older realtime models. A phone that saved one of these moves to the current default. */
private val OLD_LIVE_MODELS = setOf("gemini-2.5-flash-native-audio-preview-12-2025", "gemini-3.1-flash-live-preview")

/** Voices the Live API offers. */
val LIVE_VOICES = listOf("Puck", "Charon", "Kore", "Fenrir", "Aoede", "Leda", "Orus", "Zephyr")

/** The Apaar Group server that holds the API keys. Only the address is here; each person's token is typed in Settings. */
const val DEFAULT_SERVER_URL = "https://myassistant-po31.onrender.com"

/** Stands in for an API key when the server holds the real keys. It is never sent anywhere. */
const val SERVER_KEY = "via-server"

class SettingsStore(private val context: Context) {
    private object Keys {
        val name = stringPreferencesKey("name")
        val personality = stringPreferencesKey("personality")
        val enabled = booleanPreferencesKey("enabled")
        val speechLocale = stringPreferencesKey("speech_locale_auto")
        val model = stringPreferencesKey("model_ultra_gemini")
        val geminiModel = stringPreferencesKey("model_gemini")
        val groqModel = stringPreferencesKey("model_groq")
        val openRouterModel = stringPreferencesKey("model_openrouter")
        val providerOrder = stringPreferencesKey("provider_order")
        val disabledProviders = stringSetPreferencesKey("disabled_providers")
        val allowedApps = stringSetPreferencesKey("allowed_apps")
        val handsFree = booleanPreferencesKey("hands_free")
        val offlineOnly = booleanPreferencesKey("offline_only")
        val quickTasks = booleanPreferencesKey("quick_tasks")
        val quickQuiet = booleanPreferencesKey("quick_quiet")
        val quickBackground = booleanPreferencesKey("quick_background")
        val onDeviceAi = booleanPreferencesKey("on_device_ai")
        val onDeviceModelPath = stringPreferencesKey("on_device_model_path")
        val floatingBubble = booleanPreferencesKey("floating_bubble")
        val controlAll = booleanPreferencesKey("control_all")
        val dmCap = intPreferencesKey("dm_cap")
        val actionSpeed = stringPreferencesKey("action_speed")
        val followCap = intPreferencesKey("follow_cap")
        val fastSend = booleanPreferencesKey("fast_send")
        val ttsVoice = stringPreferencesKey("tts_voice")
        val ttsRate = floatPreferencesKey("tts_rate")
        val ttsPitch = floatPreferencesKey("tts_pitch")
        val useClonedVoice = booleanPreferencesKey("use_cloned_voice")
        val cloneVoiceId = stringPreferencesKey("clone_voice_id")
        val voiceConsent = booleanPreferencesKey("voice_consent")
        val voiceModel = stringPreferencesKey("voice_model")
        val voiceStability = floatPreferencesKey("voice_stability")
        val voiceSimilarity = floatPreferencesKey("voice_similarity")
        val disabledSkills = stringSetPreferencesKey("disabled_skills")
        val wakeEnabled = booleanPreferencesKey("wake_enabled")
        val wakeEngine = stringPreferencesKey("wake_engine")
        val wakeSensitivity = floatPreferencesKey("wake_sensitivity")
        val wakeCustomPpn = booleanPreferencesKey("wake_custom_ppn")
        val proxyEnabled = booleanPreferencesKey("proxy_enabled")
        val proxyUrl = stringPreferencesKey("proxy_url")
        val glowStyle = stringPreferencesKey("glow_style")
        val glowIntensity = floatPreferencesKey("glow_intensity")
        val glowPalette = stringPreferencesKey("glow_palette")
        val glowHue = floatPreferencesKey("glow_hue")
        val inAppGlow = stringPreferencesKey("in_app_glow")
        val visualAnimations = booleanPreferencesKey("visual_animations")
        val showWords = booleanPreferencesKey("show_words")
        val visualTheme = stringPreferencesKey("visual_theme")
        val liveDefault = booleanPreferencesKey("live_default")
        val liveModel = stringPreferencesKey("live_model")
        val liveVoice = stringPreferencesKey("live_voice")
        val liveScreenShare = booleanPreferencesKey("live_screen_share")
        val liveStayInChats = booleanPreferencesKey("live_stay_in_chats")
        val liveByeAfterVideo = booleanPreferencesKey("live_bye_after_video")
        val speedMode = stringPreferencesKey("speed_mode")
        val replyLength = stringPreferencesKey("reply_length")
        val replyLanguage = stringPreferencesKey("reply_language")
        val emojis = booleanPreferencesKey("emojis")
        val speakReplies = stringPreferencesKey("speak_replies")
        val perfMode = stringPreferencesKey("perf_mode")
        val preConnect = booleanPreferencesKey("pre_connect")
    }

    val settings: Flow<Settings> = context.dataStore.data.map { p ->
        val d = Settings()
        Settings(
            assistantName = p[Keys.name]?.takeUnless { it.isBlank() || it == "Jarvis" } ?: d.assistantName,
            personality = p[Keys.personality] ?: d.personality,
            enabled = p[Keys.enabled] ?: d.enabled,
            speechLocale = p[Keys.speechLocale] ?: d.speechLocale,
            model = p[Keys.model] ?: d.model,
            geminiModel = p[Keys.geminiModel] ?: d.geminiModel,
            groqModel = p[Keys.groqModel] ?: d.groqModel,
            openRouterModel = p[Keys.openRouterModel] ?: d.openRouterModel,
            providerOrder = p[Keys.providerOrder]?.split(",")?.filter { it.isNotBlank() } ?: d.providerOrder,
            disabledProviders = p[Keys.disabledProviders] ?: d.disabledProviders,
            allowedApps = p[Keys.allowedApps] ?: d.allowedApps,
            handsFree = p[Keys.handsFree] ?: d.handsFree,
            offlineOnly = p[Keys.offlineOnly] ?: d.offlineOnly,
            quickTasks = p[Keys.quickTasks] ?: d.quickTasks,
            quickQuiet = p[Keys.quickQuiet] ?: d.quickQuiet,
            quickBackground = p[Keys.quickBackground] ?: d.quickBackground,
            onDeviceAi = p[Keys.onDeviceAi] ?: d.onDeviceAi,
            onDeviceModelPath = p[Keys.onDeviceModelPath] ?: d.onDeviceModelPath,
            floatingBubble = p[Keys.floatingBubble] ?: d.floatingBubble,
            controlAll = p[Keys.controlAll] ?: d.controlAll,
            dmCap = p[Keys.dmCap] ?: d.dmCap,
            actionSpeed = ActionSpeed.entries.firstOrNull { it.name == p[Keys.actionSpeed] } ?: d.actionSpeed,
            followCap = p[Keys.followCap] ?: d.followCap,
            fastSend = p[Keys.fastSend] ?: d.fastSend,
            ttsVoice = p[Keys.ttsVoice] ?: d.ttsVoice,
            ttsRate = p[Keys.ttsRate] ?: d.ttsRate,
            ttsPitch = p[Keys.ttsPitch] ?: d.ttsPitch,
            useClonedVoice = p[Keys.useClonedVoice] ?: d.useClonedVoice,
            cloneVoiceId = p[Keys.cloneVoiceId] ?: d.cloneVoiceId,
            voiceConsent = p[Keys.voiceConsent] ?: d.voiceConsent,
            voiceModel = p[Keys.voiceModel] ?: d.voiceModel,
            voiceStability = p[Keys.voiceStability] ?: d.voiceStability,
            voiceSimilarity = p[Keys.voiceSimilarity] ?: d.voiceSimilarity,
            disabledSkills = p[Keys.disabledSkills] ?: d.disabledSkills,
            wakeEnabled = p[Keys.wakeEnabled] ?: d.wakeEnabled,
            wakeEngine = WakeEngineType.entries.firstOrNull { it.name == p[Keys.wakeEngine] } ?: d.wakeEngine,
            wakeSensitivity = p[Keys.wakeSensitivity] ?: d.wakeSensitivity,
            wakeCustomPpn = p[Keys.wakeCustomPpn] ?: d.wakeCustomPpn,
            proxyEnabled = p[Keys.proxyEnabled] ?: d.proxyEnabled,
            proxyUrl = p[Keys.proxyUrl] ?: d.proxyUrl,
            glowStyle = GlowStyle.entries.firstOrNull { it.name == p[Keys.glowStyle] } ?: d.glowStyle,
            glowIntensity = p[Keys.glowIntensity] ?: d.glowIntensity,
            glowPalette = GlowPalette.entries.firstOrNull { it.name == p[Keys.glowPalette] } ?: d.glowPalette,
            glowHue = p[Keys.glowHue] ?: d.glowHue,
            inAppGlow = InAppGlow.entries.firstOrNull { it.name == p[Keys.inAppGlow] } ?: d.inAppGlow,
            visualAnimations = p[Keys.visualAnimations] ?: d.visualAnimations,
            showWords = p[Keys.showWords] ?: d.showWords,
            visualTheme = VisualTheme.entries.firstOrNull { it.name == p[Keys.visualTheme] } ?: d.visualTheme,
            liveDefault = p[Keys.liveDefault] ?: d.liveDefault,
            liveModel = p[Keys.liveModel]?.takeUnless { it in OLD_LIVE_MODELS } ?: d.liveModel,
            liveVoice = p[Keys.liveVoice] ?: d.liveVoice,
            liveScreenShare = p[Keys.liveScreenShare] ?: d.liveScreenShare,
            liveStayInChats = p[Keys.liveStayInChats] ?: d.liveStayInChats,
            liveByeAfterVideo = p[Keys.liveByeAfterVideo] ?: d.liveByeAfterVideo,
            speedMode = SpeedMode.entries.firstOrNull { it.name == p[Keys.speedMode] } ?: d.speedMode,
            replyLength = ReplyLength.entries.firstOrNull { it.name == p[Keys.replyLength] } ?: d.replyLength,
            replyLanguage = ReplyLanguage.entries.firstOrNull { it.name == p[Keys.replyLanguage] } ?: d.replyLanguage,
            emojis = p[Keys.emojis] ?: d.emojis,
            speakReplies = SpeakReplies.entries.firstOrNull { it.name == p[Keys.speakReplies] } ?: d.speakReplies,
            perfMode = PerfMode.entries.firstOrNull { it.name == p[Keys.perfMode] } ?: d.perfMode,
            preConnect = p[Keys.preConnect] ?: d.preConnect
        )
    }

    suspend fun save(s: Settings) {
        context.dataStore.edit { p ->
            p[Keys.name] = s.assistantName
            p[Keys.personality] = s.personality
            p[Keys.enabled] = s.enabled
            p[Keys.speechLocale] = s.speechLocale
            p[Keys.model] = s.model
            p[Keys.geminiModel] = s.geminiModel
            p[Keys.groqModel] = s.groqModel
            p[Keys.openRouterModel] = s.openRouterModel
            p[Keys.providerOrder] = s.providerOrder.joinToString(",")
            p[Keys.disabledProviders] = s.disabledProviders
            p[Keys.allowedApps] = s.allowedApps
            p[Keys.handsFree] = s.handsFree
            p[Keys.offlineOnly] = s.offlineOnly
            p[Keys.quickTasks] = s.quickTasks
            p[Keys.quickQuiet] = s.quickQuiet
            p[Keys.quickBackground] = s.quickBackground
            p[Keys.onDeviceAi] = s.onDeviceAi
            p[Keys.onDeviceModelPath] = s.onDeviceModelPath
            p[Keys.floatingBubble] = s.floatingBubble
            p[Keys.controlAll] = s.controlAll
            p[Keys.dmCap] = s.dmCap
            p[Keys.actionSpeed] = s.actionSpeed.name
            p[Keys.followCap] = s.followCap
            p[Keys.fastSend] = s.fastSend
            p[Keys.ttsVoice] = s.ttsVoice
            p[Keys.ttsRate] = s.ttsRate
            p[Keys.ttsPitch] = s.ttsPitch
            p[Keys.useClonedVoice] = s.useClonedVoice
            p[Keys.cloneVoiceId] = s.cloneVoiceId
            p[Keys.voiceConsent] = s.voiceConsent
            p[Keys.voiceModel] = s.voiceModel
            p[Keys.voiceStability] = s.voiceStability
            p[Keys.voiceSimilarity] = s.voiceSimilarity
            p[Keys.disabledSkills] = s.disabledSkills
            p[Keys.wakeEnabled] = s.wakeEnabled
            p[Keys.wakeEngine] = s.wakeEngine.name
            p[Keys.wakeSensitivity] = s.wakeSensitivity
            p[Keys.wakeCustomPpn] = s.wakeCustomPpn
            p[Keys.proxyEnabled] = s.proxyEnabled
            p[Keys.proxyUrl] = s.proxyUrl.trim()
            p[Keys.glowStyle] = s.glowStyle.name
            p[Keys.glowIntensity] = s.glowIntensity
            p[Keys.glowPalette] = s.glowPalette.name
            p[Keys.glowHue] = s.glowHue
            p[Keys.inAppGlow] = s.inAppGlow.name
            p[Keys.visualAnimations] = s.visualAnimations
            p[Keys.showWords] = s.showWords
            p[Keys.visualTheme] = s.visualTheme.name
            p[Keys.liveDefault] = s.liveDefault
            p[Keys.liveModel] = s.liveModel.trim().ifEmpty { DEFAULT_LIVE_MODEL }
            p[Keys.liveVoice] = s.liveVoice
            p[Keys.liveScreenShare] = s.liveScreenShare
            p[Keys.liveStayInChats] = s.liveStayInChats
            p[Keys.liveByeAfterVideo] = s.liveByeAfterVideo
            p[Keys.speedMode] = s.speedMode.name
            p[Keys.replyLength] = s.replyLength.name
            p[Keys.replyLanguage] = s.replyLanguage.name
            p[Keys.emojis] = s.emojis
            p[Keys.speakReplies] = s.speakReplies.name
            p[Keys.perfMode] = s.perfMode.name
            p[Keys.preConnect] = s.preConnect
        }
    }

    /** Changes some fields of the stored settings without touching the rest. */
    suspend fun update(change: (Settings) -> Settings) {
        save(change(settings.first()))
    }

    @Suppress("DEPRECATION")
    private val secrets: SharedPreferences by lazy {
        val key = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            context,
            "secrets",
            key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    /** Keys live only in encrypted storage. Claude's key keeps the name used by earlier phases. */
    private fun prefName(provider: Provider) = if (provider == Provider.ULTRA) "key_${Provider.GEMINI.name}" else "key_${provider.name}"

    fun key(provider: Provider): String = secrets.getString(prefName(provider), "").orEmpty()

    fun setKey(provider: Provider, value: String) {
        if (provider == Provider.ULTRA) return // Ultra shares the Gemini key.
        secrets.edit().putString(prefName(provider), value.trim()).apply()
    }

    /** The voice provider's key (ElevenLabs). Stored encrypted like the AI keys. Call off the main thread. */
    fun voiceKey(): String = secrets.getString("key_voice", "").orEmpty()

    /** In server mode the phone holds no key: the server adds the real one. This placeholder only means "ready". */
    fun voiceKeyFor(s: Settings): String = if (s.serverMode) SERVER_KEY else voiceKey()

    fun setVoiceKey(value: String) {
        secrets.edit().putString("key_voice", value.trim()).apply()
    }

    /** Picovoice AccessKey for the wake word. Encrypted like the other keys. */
    fun wakeKey(): String = secrets.getString("key_wake", "").orEmpty()

    fun setWakeKey(value: String) {
        secrets.edit().putString("key_wake", value.trim()).apply()
    }

    /** Shared secret that proves to the owner's proxy that the request comes from this phone. */
    fun proxyToken(): String = secrets.getString("proxy_token", "").orEmpty()

    fun setProxyToken(value: String) {
        secrets.edit().putString("proxy_token", value.trim()).apply()
    }

    /** Random id made once on this phone. Used only to get a free token; it says nothing about the person. */
    fun deviceId(): String {
        val saved = secrets.getString("device_id", "").orEmpty()
        if (saved.length >= 16) return saved
        val fresh = java.util.UUID.randomUUID().toString()
        secrets.edit().putString("device_id", fresh).apply()
        return fresh
    }
}
