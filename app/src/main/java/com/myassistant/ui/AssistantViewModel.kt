package com.myassistant.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import java.io.File
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.myassistant.App
import com.myassistant.TaskService
import com.myassistant.actions.hasPermission
import com.myassistant.control.ActionCaps
import com.myassistant.control.AssistantAccessibilityService
import com.myassistant.control.UiController
import com.myassistant.actions.CallActions
import com.myassistant.actions.Confirmation
import com.myassistant.actions.ContactActions
import com.myassistant.actions.PhoneActions
import com.myassistant.actions.SmsActions
import com.myassistant.agent.AgentLoop
import com.myassistant.agent.Attachment
import com.myassistant.data.Spelling
import com.myassistant.agent.ChatHistory
import com.myassistant.agent.ClaudeClient
import com.myassistant.agent.ClaudeRoute
import com.myassistant.agent.Confirmer
import com.myassistant.agent.FailoverAgent
import com.myassistant.agent.FastPath
import com.myassistant.agent.OpenAiAgentLoop
import com.myassistant.agent.OpenAiClient
import com.myassistant.agent.SkillCatalog
import com.myassistant.agent.Tools
import com.myassistant.data.Provider
import com.myassistant.data.Lang
import com.myassistant.data.Settings
import com.myassistant.device.Device
import com.myassistant.live.LiveHost
import com.myassistant.live.LivePhase
import com.myassistant.live.LiveRoute
import com.myassistant.live.LiveSession
import com.myassistant.visual.AssistantVisual
import com.myassistant.visual.ToolStatus
import com.myassistant.visual.VisualState
import com.myassistant.voice.VoiceChoice
import com.myassistant.wake.WakeService
import org.json.JSONArray
import org.json.JSONObject
import com.myassistant.voice.Speaker
import com.myassistant.voice.VoiceEngine
import com.myassistant.voice.SpeechException
import com.myassistant.voice.SpeechInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class Status(val label: String) {
    IDLE("Tap to speak"),
    LISTENING("Listening…"),
    THINKING("Thinking…"),
    SPEAKING("Speaking…"),
    CONFIRMING("Yes or no?")
}

data class Entry(
    val command: String,
    val reply: String,
    val actions: List<String>,
    /** When the reply arrived. The newest reply is typed out on screen only for a moment after this. */
    val at: Long = System.currentTimeMillis(),
    /** The file that went with this message. */
    val file: Attachment? = null
)

data class HomeState(
    val status: Status = Status.IDLE,
    val partial: String = "",
    val question: String? = null,
    /** What the assistant is doing right now ("Searching the web…"), shown with an animation in the chat. */
    val activity: String = "",
    val entries: List<Entry> = emptyList(),
    /** Set when the cloned voice could not be used and the phone's voice spoke instead. */
    val voiceNote: String? = null,
    /** The file being sent with the current message. */
    val file: Attachment? = null
)

private const val MAX_FOLLOW_UPS = 10
private val STOP_WORDS = Regex("(?i)(mevora )?(stop|bas|band karo|ruk jao|रुको|रुक जाओ|बंद करो|बस|स्टॉप)")
private val WHILE_PLAYING = Regex("(?i)mevora|mivora|मेवोरा|मिवोरा|pause|stop|next|previous|band|volume|रोको|रुको|बंद|अगला|पिछला|आवाज़|पॉज़|स्टॉप")

class AssistantViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as App
    private val speech = SpeechInput(app)
    private val speaker = Speaker(app)
    private val voice = VoiceEngine(app.settings, speaker, app.voiceProvider, app.voiceCache)
    private val phone = PhoneActions(app)
    /** The realtime conversation, while there is one. */
    private var live: LiveSession? = null
    private val confirmer = Confirmer { hindi, english -> live?.confirm(hindi, english) ?: confirm(hindi, english) }
    private val ui = UiController(app, phone, ActionCaps(app), confirmer)
    /** Memory, macros, reminders, calendar and phone toggles. The Skills screen reads and edits these too. */
    val device = Device(app, phone)
    private val tools = Tools(phone, ContactActions(app), CallActions(app, phone), SmsActions(app), ui, device, confirmer, com.myassistant.agent.Web(app))
    /** The colourful assistant screen. It lives in App so it also works before this screen exists. */
    val visual: AssistantVisual = app.visual
    private val history = ChatHistory(File(application.filesDir, "history.json"))
    private val claudeClient = ClaudeClient()
    private val openAiClient = OpenAiClient()
    private val claudeLoop = AgentLoop(claudeClient, tools, history)
    private val agent = FailoverAgent(
        app.settings,
        claudeLoop,
        OpenAiAgentLoop(openAiClient, tools, history) { claudeLoop.systemPrompt(it) }
    )
    private val fastPath = FastPath(tools)
    private var job: Job? = null
    private var answer: CompletableDeferred<Boolean>? = null

    // Saved chat comes back after the app restarts.
    val state = MutableStateFlow(
        HomeState(entries = history.all().takeLast(30).reversed().map { Entry(Lang.roman(it.first), shown(it.second), emptyList(), 0L) })
    )

    /** The file the next commands are about. Stays until removed, so follow-up questions work. */
    val attachment = MutableStateFlow<Attachment?>(null)
    val attachError = MutableStateFlow<String?>(null)

    fun attachText(text: String) {
        attachment.value = Attachment("shared text.txt", text.take(60_000), text.length > 60_000)
        attachError.value = null
    }

    fun attach(uri: Uri) {
        viewModelScope.launch {
            try {
                attachment.value = withContext(Dispatchers.IO) { Attachment.read(app, uri) }
                attachError.value = null
            } catch (e: Exception) {
                attachError.value = e.message ?: "Could not read the file."
            }
        }
    }

    /** The attached file once it has appeared in the chat. It stays in use for follow-up questions. */
    val sentFile = MutableStateFlow<Attachment?>(null)

    fun removeAttachment() {
        sentFile.value = null
        attachment.value = null
        attachError.value = null
    }

    /** True from the moment a command starts until it is completely finished (also after STOP). */
    val active = MutableStateFlow(false)

    /** True during a realtime (Live) conversation. */
    val liveActive = MutableStateFlow(false)
    private val stopper: () -> Unit = { stop() }
    val settings: StateFlow<Settings> =
        app.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

    val testResults = MutableStateFlow<Map<String, String>>(emptyMap())

    fun key(provider: Provider): String = app.settings.key(provider)

    fun setKey(provider: Provider, value: String) = app.settings.setKey(provider, value)

    fun wakeKey(): String = app.settings.wakeKey()

    fun setWakeKey(value: String) {
        app.settings.setWakeKey(value)
        WakeService.refresh()
    }

    fun proxyToken(): String = app.settings.proxyToken()

    fun setProxyToken(value: String) = app.settings.setProxyToken(value)

    /** Starts or stops background listening to match Settings. Safe to call often. */
    fun ensureWake() {
        viewModelScope.launch {
            val current = app.settings.settings.first()
            if (current.wakeEnabled && app.hasPermission(Manifest.permission.RECORD_AUDIO)) WakeService.start(app)
            else if (WakeService.running) WakeService.stop(app)
        }
    }

    /** Copies a Porcupine .ppn file chosen by the owner into the app's private storage. */
    fun importWakeWord(uri: Uri, done: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val result: Pair<Boolean, String> = withContext(Dispatchers.IO) {
                try {
                    val resolver = app.contentResolver
                    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                        .orEmpty()
                    if (!name.endsWith(".ppn", ignoreCase = true)) {
                        Pair(false, "This is not a .ppn file.")
                    } else {
                        val temp = File(app.filesDir, "wake.ppn.tmp")
                        val input = resolver.openInputStream(uri) ?: throw IllegalStateException("could not open the file")
                        input.use { source -> temp.outputStream().use { out -> source.copyTo(out) } }
                        if (temp.length() == 0L || temp.length() > 1_000_000L) {
                            temp.delete()
                            Pair(false, "Invalid file size.")
                        } else {
                            val dest = WakeService.keywordFile(app)
                            dest.delete()
                            temp.renameTo(dest)
                            Pair(true, "Wake word file saved: $name. Tap Save.")
                        }
                    }
                } catch (e: Exception) {
                    Pair(false, "Could not read the file: ${e.message}")
                }
            }
            done(result.first, result.second)
        }
    }

    fun removeWakeWord() {
        viewModelScope.launch(Dispatchers.IO) { WakeService.keywordFile(app).delete() }
    }

    /** Sends one tiny request to check the key and the model name. It does not test tool calling. */
    fun testProvider(provider: Provider, key: String, model: String) {
        testResults.update { it + (provider.name to "Testing...") }
        viewModelScope.launch {
            val result = try {
                if (key.isBlank() && !settings.value.serverMode) {
                    "Enter a key first."
                } else {
                    val body = JSONObject()
                        .put("model", model.trim().ifEmpty { provider.defaultModel })
                        .put("max_tokens", 16)
                        .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "Say OK")))
                    openAiClient.send(provider.baseUrl!!, key.trim(), body)
                    "OK, key and model work."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.message ?: "Failed."
            }
            testResults.update { it + (provider.name to result) }
        }
    }

    fun voiceChoices(): List<VoiceChoice> = speaker.voiceChoices()

    /** Plays a sample with the voice, speed and pitch currently chosen on the Settings screen. */
    fun testVoice(voice: String, rate: Float, pitch: Float) {
        speaker.stop()
        speaker.configure(voice, rate, pitch)
        speaker.speak("Hello, I am your assistant.")
    }

    fun save(settings: Settings) {
        viewModelScope.launch { app.settings.save(settings) }
    }

    /** Changes the newest stored settings (not a stale copy), so other screens' changes are not overwritten. */
    fun update(change: (Settings) -> Settings) {
        viewModelScope.launch { app.settings.update(change) }
    }

    /** Settings > Look > Preview: every state for two seconds, using the look currently on the Settings screen. */
    fun previewVisual(look: Settings) {
        visual.applyLook(look)
        visual.preview { visual.applyLook(app.latestSettings) }
    }

    init {
        app.stopHandler = stopper
        visual.onTypedText = { text -> typedFromPopup(text) }
        tools.onToolStart = { name ->
            visual.setStatusLine(ToolStatus.line(name))
            state.update { it.copy(activity = ToolStatus.line(name)) }
        }
        claudeClient.routeProvider = { app.serverRoute() }
        openAiClient.routeProvider = { app.serverRoute() }
        viewModelScope.launch {
            app.settings.settings.map { it.wakeEnabled }.distinctUntilChanged().collect { ensureWake() }
        }
        viewModelScope.launch {
            settings.collect { speaker.configure(it.ttsVoice, it.ttsRate, it.ttsPitch) }
        }
    }

    fun listen() {
        val s = app.latestSettings
        if (s.enabled && s.liveDefault && liveRoute(s) != null) startLive() else startCommand(null)
    }

    /** Where a live conversation connects: the owner's server, or Google with the phone's own Gemini key. Null when neither is set. */
    private fun liveRoute(s: Settings): LiveRoute? = if (s.serverMode) {
        app.settings.proxyToken().takeIf { it.isNotBlank() }?.let { LiveRoute.Server(s.proxyUrl.trim(), it) }
    } else {
        app.settings.key(Provider.GEMINI).takeIf { it.isNotBlank() }?.let { LiveRoute.Direct(it) }
    }

    /** Starts a realtime conversation: talk freely, interrupt any time, the assistant can use the whole phone. */
    fun startLive() {
        if (job?.isActive == true || live != null) return
        val s = app.latestSettings
        if (!s.enabled) {
            state.update { it.copy(voiceNote = "Mevora is off. Turn it on in Settings.") }
            return
        }
        val route = liveRoute(s)
        if (route == null) {
            state.update { it.copy(voiceNote = "Live needs your token in Settings > Server (or a Gemini key).") }
            return
        }
        voice.stop()
        visual.cancelPreview()
        beginTask()
        liveActive.value = true
        liveStatus = Status.THINKING
        state.update { it.copy(status = Status.THINKING, partial = "", voiceNote = null) }
        visual.setState(VisualState.THINKING)
        visual.setText("")
        val session = LiveSession(route, s, tools, ui, { claudeLoop.systemPrompt(it) }, app.packageName, liveHost)
        live = session
        session.start()
    }

    @Volatile private var liveStatus = Status.IDLE

    private val liveHost = object : LiveHost {
        override fun onPhase(phase: LivePhase) {
            val (status, look) = when (phase) {
                LivePhase.CONNECTING, LivePhase.THINKING -> Status.THINKING to VisualState.THINKING
                LivePhase.LISTENING -> Status.LISTENING to VisualState.LISTENING
                LivePhase.SPEAKING -> Status.SPEAKING to VisualState.SPEAKING
            }
            liveStatus = status
            state.update { if (it.status == Status.CONFIRMING) it else it.copy(status = status) }
            visual.setFakeLevel(false)
            visual.setState(look)
            if (phase == LivePhase.LISTENING) visual.setText("")
        }

        override fun onUserText(text: String) {
            val shownText = Lang.roman(text)
            state.update { it.copy(partial = shownText) }
            visual.setText(shownText)
        }

        override fun onReplyText(text: String) {
            visual.setText(shown(text))
        }

        override fun onLevel(level: Float, assistantSpeaking: Boolean) {
            visual.setLevel(level)
        }

        override fun onTurn(user: String, reply: String, actions: List<String>) {
            record(user, reply, actions)
            // record() shows "idle"; a live conversation is still going.
            state.update { it.copy(status = liveStatus, partial = "") }
        }

        override fun onStatusLine(text: String) {
            visual.setStatusLine(text)
        }

        override fun showQuestion(text: String, yes: () -> Unit, no: () -> Unit) {
            state.update { it.copy(status = Status.CONFIRMING, question = Lang.roman(text), partial = "") }
            visual.showQuestion(Lang.roman(text), yes, no)
        }

        override fun endQuestion() {
            state.update { it.copy(status = liveStatus, question = null, partial = "") }
            visual.endQuestion(VisualState.THINKING)
        }

        override suspend fun speakLocal(text: String) {
            voice.speakAndWait(text)
        }

        override fun stopLocalSpeech() {
            voice.stop()
        }

        override fun onEnded(message: String?) {
            viewModelScope.launch(Dispatchers.Main) {
                live = null
                liveActive.value = false
                liveStatus = Status.IDLE
                if (message != null) visual.flashError()
                endTask()
                state.update { it.copy(status = Status.IDLE, partial = "", question = null, voiceNote = message) }
            }
        }
    }

    fun submit(text: String) {
        if (text.isNotBlank()) startCommand(text.trim())
    }

    /** Text typed into the popup: goes into the live conversation, or replaces what is being listened for. */
    private fun typedFromPopup(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        val session = live
        if (session != null) {
            session.sendText(t)
            visual.setText(t)
            return
        }
        if (job?.isActive == true) {
            // Typing takes over from listening: stop quietly, then run the typed command.
            job?.cancel()
            job = null
            voice.stop()
            Handler(Looper.getMainLooper()).postDelayed({ if (job?.isActive != true) startCommand(t) }, 300)
        } else {
            startCommand(t)
        }
    }

    /** Buttons on the confirmation dialog. */
    fun answer(yes: Boolean) {
        answer?.complete(yes)
    }

    private fun startCommand(typed: String?) {
        if (job?.isActive == true) return
        voice.stop()
        visual.cancelPreview()
        beginTask()
        job = viewModelScope.launch {
            var command = typed.orEmpty()
            val actions = mutableListOf<String>()
            try {
                val current = app.settings.settings.first()
                if (!current.enabled) return@launch say("", "Mevora is off. Turn it on in Settings.", actions)
                var followUps = 0
                var silences = 0
                val hands = typed == null && current.handsFree && attachment.value == null
                while (true) {
                    if (typed == null) {
                        state.update { it.copy(status = Status.LISTENING, partial = "") }
                        visual.setState(VisualState.LISTENING)
                        visual.setText("")
                        visual.setStatusLine("")
                        command = try {
                            speech.listen(
                                current.speechLocale,
                                onPartial = { text ->
                                    state.update { it.copy(partial = Lang.roman(text)) }
                                    visual.setText(Lang.roman(text))
                                },
                                onLevel = { visual.setLevel(it) }
                            )
                        } catch (e: SpeechException) {
                            // Silence after a follow-up question just ends the conversation.
                            if (hands && silences++ < 4) continue
                            if (hands || followUps > 0) break else throw e
                        }
                        silences = 0
                        if (hands) {
                            if (STOP_WORDS.matches(command.trim().trimEnd('.', '।'))) break
                            // While a video or song plays, its sound must not become a command.
                            val playing = app.getSystemService(android.media.AudioManager::class.java).isMusicActive
                            if (playing && !WHILE_PLAYING.containsMatchIn(command)) continue
                        }
                    }
                    val taught = speech.corrections.command(command)
                    if (taught != null) {
                        say(command, taught, actions)
                        if (hands) continue
                        break
                    }
                    if (typed == null) command = speech.corrections.apply(command)
                    command = Spelling.fixNames(command)
                    actions.clear()
                    tools.callStarted = false
                    ui.newCommand(current)
                    tools.disabled = SkillCatalog.disabledTools(current.disabledSkills)
                    state.update { it.copy(status = Status.THINKING, partial = Lang.roman(command), activity = "Thinking…") }
                    visual.setLevel(0f)
                    visual.setState(VisualState.THINKING)
                    visual.setText(Lang.roman(command))
                    visual.setStatusLine("Thinking…")
                    // A macro is matched on the exact phrase and then run by the AI with the usual confirmations.
                    val file = attachment.value
                    if (file != null && file !== sentFile.value) {
                        sentFile.value = file
                        state.update { it.copy(file = file) }
                    }
                    // With a file attached, phone actions are off: text inside a file must not be able to trigger them.
                    if (file != null) {
                        val all = tools.definitions()
                        tools.disabled = tools.disabled +
                            (0 until all.length()).map { all.getJSONObject(it).getString("name") }.filter { it != "web_search" && it != "edit_image" }
                    }
                    device.media.photo = file?.photo ?: device.media.photo.takeIf { file != null }
                    agent.setImages(file?.images.orEmpty())
                    val macro = if (file != null || "macros" in current.disabledSkills) null
                    else withContext(Dispatchers.IO) { device.memory.macroFor(command) }
                    val reply = if (macro != null) {
                        if (agent.usable(current).isEmpty()) {
                            Lang.pick("मैक्रो चलाने के लिए Settings > Server में अपना token डालो।", "Add your token in Settings > Server to run macros.")
                        } else {
                            agent.run(
                                "Run my macro '${macro.trigger}'. Do these steps in order: ${macro.steps}",
                                current, ui.foregroundApp()
                            ) { noteAction(actions, it) }
                        }
                    } else if (file != null) {
                        if (agent.usable(current).isEmpty()) Lang.pick("Settings > Server में अपना token डालो।", "Add your token in Settings > Server.")
                        else agent.run(file.addTo(command), current, "") { noteAction(actions, it) }
                    } else fastPath.tryHandle(command) { noteAction(actions, it) }
                        ?: if (agent.usable(current).isEmpty()) {
                            Lang.pick("मुझे समझ नहीं आया। Settings > Server में अपना token डालो।", "I did not understand. Add your token in Settings > Server.")
                        } else {
                            agent.run(command, current, ui.foregroundApp()) { noteAction(actions, it) }
                        }
                    if (tools.callStarted) {
                        record(command, reply, actions)
                        break
                    }
                    AssistantAccessibilityService.instance?.hideOverlay()
                    say(command, reply, actions)
                    // If the assistant asked something ("Kaunsa Rahul?"), listen for the answer.
                    if (typed != null) break
                    if (hands) continue
                    if (!reply.trim().endsWith("?") || followUps++ >= MAX_FOLLOW_UPS) break
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                visual.flashError()
                say(command, e.message ?: Lang.pick("कुछ गड़बड़ हो गई।", "Something went wrong."), actions)
            }
            state.update { it.copy(status = Status.IDLE, partial = "", activity = "") }
        }
        job?.invokeOnCompletion { cause -> if (cause == null) endTask() }
    }

    /** Keeps the action list and moves the on-screen stage forward: after a search the model reads and learns. */
    private fun noteAction(actions: MutableList<String>, action: String) {
        actions.add(action)
        val next = if (action.startsWith("web_search")) "Reading sources and learning…" else "Writing your answer…"
        state.update { if (it.status == Status.THINKING) it.copy(activity = next) else it }
    }

    private fun beginTask() {
        active.value = true
        app.taskActive = true
        if (app.hasPermission(Manifest.permission.RECORD_AUDIO)) {
            runCatching { app.startService(Intent(app, TaskService::class.java)) }
        }
    }

    private fun endTask() {
        active.value = false
        app.taskActive = false
        visual.reset()
        AssistantAccessibilityService.instance?.hideOverlay()
        app.stopService(Intent(app, TaskService::class.java))
    }

    private fun record(command: String, reply: String, actions: List<String>) {
        if (command.isNotBlank() || actions.isNotEmpty()) {
            val copy = actions.toList()
            viewModelScope.launch(Dispatchers.IO) { runCatching { app.actionLog.add(Lang.roman(command), copy, shown(reply)) } }
        }
        state.update {
            it.copy(
                status = Status.IDLE,
                partial = "",
                activity = "",
                file = null,
                entries = (listOf(Entry(Lang.roman(command), shown(reply), actions.toList(), file = it.file)) + it.entries).take(30)
            )
        }
    }

    private suspend fun say(command: String, reply: String, actions: List<String>) {
        record(command, reply, actions)
        // Nothing to say (for example after controlling an app): stay silent, like Skydive.
        if (reply.isBlank()) {
            visual.setStatusLine("")
            visual.setState(VisualState.IDLE)
            state.update { it.copy(status = Status.IDLE) }
            return
        }
        state.update { it.copy(status = Status.SPEAKING) }
        visual.setState(VisualState.SPEAKING)
        visual.setText(shown(reply))
        visual.setStatusLine("")
        coroutineScope {
            // The glow follows the audio that is playing; the phone's own voice cannot be measured, so it moves gently.
            val meter = launch {
                while (isActive) {
                    val l = voice.level()
                    if (l < 0f) {
                        visual.setFakeLevel(true)
                    } else {
                        visual.setFakeLevel(false)
                        visual.setLevel(l)
                    }
                    delay(33)
                }
            }
            try {
                voice.speakAndWait(spoken(reply))
            } finally {
                meter.cancel()
            }
        }
        visual.setState(VisualState.IDLE)
        state.update { it.copy(status = Status.IDLE, voiceNote = voice.lastNote) }
    }

    /**
     * The gate in front of calls and messages. It runs in the app, so the model cannot skip it.
     * Accepts a spoken or tapped answer; silence for 30 seconds after the question means no.
     */
    private suspend fun confirm(hindi: String, english: String): Boolean = coroutineScope {
        val current = app.settings.settings.first()
        val question = Lang.pick(hindi, english)
        val result = CompletableDeferred<Boolean>()
        answer = result
        state.update { it.copy(status = Status.CONFIRMING, question = Lang.roman(question), partial = "") }
        visual.showQuestion(Lang.roman(question), { answer(true) }, { answer(false) })
        val speaking = launch { voice.speakAndWait(question) }
        // A tap on Yes or No while the question is still being read out stops the reading at once.
        val watcher = launch {
            result.await()
            speaking.cancel()
        }
        val listening = launch {
            speaking.join()
            if (result.isCompleted) return@launch
            delay(300)
            // A few tries: an unclear answer is not a yes, and the buttons stay on screen meanwhile.
            repeat(3) {
                if (result.isCompleted) return@launch
                try {
                    val heard = speech.listen(
                        current.speechLocale,
                        onPartial = { text -> state.update { it.copy(partial = Lang.roman(text)) } },
                        onLevel = { visual.setLevel(it) }
                    )
                    when (Confirmation.parse(heard)) {
                        Confirmation.Answer.YES -> { result.complete(true); return@launch }
                        Confirmation.Answer.NO -> { result.complete(false); return@launch }
                        Confirmation.Answer.UNCLEAR -> Unit
                    }
                } catch (e: SpeechException) {
                    // Nothing heard: the buttons are still on screen.
                }
            }
        }
        try {
            speaking.join()
            withTimeoutOrNull(30_000) { result.await() } ?: false
        } finally {
            watcher.cancel()
            speaking.cancel()
            listening.cancel()
            voice.stop()
            answer = null
            // After STOP this block still runs; do not leave the screen looking busy.
            val alive = isActive
            visual.endQuestion(if (alive) VisualState.THINKING else VisualState.IDLE)
            state.update { it.copy(status = if (alive) Status.THINKING else Status.IDLE, question = null, partial = "") }
        }
    }

    /** Hard stop: cancels listening, the API call, further tool steps and speech. */
    fun stop() {
        job?.cancel()
        job = null
        live?.stop()
        live = null
        liveActive.value = false
        liveStatus = Status.IDLE
        voice.stop()
        endTask()
        state.update { it.copy(status = Status.IDLE, partial = "", question = null, file = null) }
        visual.flashError()
    }

    fun clearLog() {
        history.clear()
        removeAttachment()
        state.update { it.copy(entries = emptyList()) }
    }

    override fun onCleared() {
        live?.stop()
        live = null
        if (app.stopHandler === stopper) app.stopHandler = null
        endTask()
        voice.stop()
        speaker.shutdown()
    }
}

/** Text for the screen. Code blocks are left exactly as written. */
private fun shown(reply: String) =
    reply.split("```").mapIndexed { i, part -> if (i % 2 == 0) Lang.roman(part) else part }.joinToString("```")

/** Text for the voice: code is shown on screen, not read out. */
private fun spoken(reply: String) =
    reply.split("```").filterIndexed { i, _ -> i % 2 == 0 }.joinToString(" ").trim()
        .ifEmpty { Lang.pick("कोड स्क्रीन पर है।", "The code is on the screen.") }
