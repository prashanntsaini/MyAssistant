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
import com.myassistant.agent.MAX_ATTACHMENTS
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
    /** The files that went with this message. */
    val files: List<Attachment> = emptyList(),
    /** The reply was already shown piece by piece while it was written, so it is not typed out again. */
    val instant: Boolean = false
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
    /** The files being sent with the current message. */
    val files: List<Attachment> = emptyList(),
    /** The answer written so far by the model on the phone. It grows on screen while the model is still writing. */
    val streaming: String = ""
)

private const val MAX_FOLLOW_UPS = 10
private val phoneTaskWords = Regex("(?i)alarm|timer|remind|yaad|wifi|wi-fi|bluetooth|flash|torch|dnd|brightness|volume|awaaz|list|kharch|expense|paani|water|gaana|song|music|play|pause|next|previous|battery|\\d")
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
    private val confirmer = object : Confirmer {
        override suspend fun confirm(hindi: String, english: String): Boolean =
            live?.confirm(hindi, english) ?: this@AssistantViewModel.confirm(hindi, english)

        // In live voice the plain Yes/No question is used; in chat the message opens in an editable box.
        override suspend fun confirmMessage(who: String, text: String): String? =
            if (live != null) super.confirmMessage(who, text) else editDraft(who, text)
    }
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
    /** Mevora's own fast learner: turns what the AI did once into a rule that runs instantly next time. */
    private val learned = com.myassistant.agent.LearnedRules(app)
    /** The small helper on the phone: fixes spelling, answers time, date, battery and similar by itself. */
    private val localBrain = com.myassistant.agent.LocalBrain(app)
    /** The small AI model on this phone (needs a model file chosen in Settings). */
    private val onDevice = com.myassistant.agent.OnDeviceBrain(app, tools)

    /** The message about to be sent, shown in an editable box. Null when nothing is waiting. */
    val draft = MutableStateFlow<MessageDraft?>(null)
    private var draftSpeech: Job? = null

    /** The owner tapped Send (with the edited text) or Cancel (null) in the message box. */
    fun finishDraft(text: String?) {
        draft.value?.result?.complete(text)
    }

    private suspend fun editDraft(who: String, text: String): String? {
        val d = MessageDraft(who, text, CompletableDeferred())
        draft.value = d
        state.update { it.copy(status = Status.CONFIRMING, question = null, partial = "") }
        draftSpeech = viewModelScope.launch {
            runCatching { voice.speakAndWait(Lang.pick("मैसेज तैयार है। देखो, चाहो तो बदलो, फिर Send दबाओ।", "The message is ready. Check it, edit it if you like, then tap Send.")) }
        }
        try {
            return withTimeoutOrNull(120_000) { d.result.await() }
        } finally {
            draftSpeech?.cancel()
            voice.stop()
            draft.value = null
            val alive = kotlinx.coroutines.currentCoroutineContext()[Job]?.isActive != false
            state.update { it.copy(status = if (alive) Status.THINKING else Status.IDLE, question = null, partial = "") }
        }
    }

    private fun offlineReady(s: Settings) = s.onDeviceAi && s.onDeviceModelPath.isNotBlank() && File(s.onDeviceModelPath).exists()

    /** True when a small phone task was done by the phone's model, so it finishes quietly in the background. */
    private var phoneTask = false

    /** Used only when the online AI is not available: a simple task first, otherwise a full written answer. */
    private suspend fun phoneAi(command: String, s: Settings, actions: MutableList<String>): String? {
        if (!offlineReady(s)) return null
        state.update { it.copy(activity = "Getting your answer ready…") }
        // Only things that sound like a phone task go through the quick task check; a normal question goes straight to the written answer, which saves a whole round of waiting.
        if (phoneTaskWords.containsMatchIn(command)) {
            onDevice.tryHandle(command, s.onDeviceModelPath) { noteAction(actions, it) }?.let {
                phoneTask = true
                return it
            }
        }
        return offlineReply(command, s)
    }

    /** A calm message, never "no model could answer". Says what is happening with the phone's own model. */
    private fun unavailableMessage(s: Settings): String {
        val note = modelNote.value
        return when {
            note.startsWith("Downloading") || note.startsWith("Starting") ->
                Lang.pick("अभी इंटरनेट से जुड़ नहीं पा रहा। फ़ोन का अपना AI डाउनलोड हो रहा है ($note)। थोड़ी देर बाद फिर पूछो।",
                    "I cannot reach the internet right now. The phone's own AI is still downloading ($note). Ask again in a little while.")
            s.onDeviceModelPath.isBlank() ->
                Lang.pick("अभी इंटरनेट से जुड़ नहीं पा रहा। फ़ोन का अपना AI अभी तैयार नहीं है; Wi-Fi मिलते ही Settings से डाउनलोड कर सकते हो।",
                    "I cannot reach the internet right now. The phone's own AI is not ready yet; it can be downloaded from Settings.")
            else ->
                Lang.pick("अभी इंटरनेट से जुड़ नहीं पा रहा और फ़ोन का AI इस सवाल का जवाब नहीं बना पाया। दोबारा पूछो या थोड़ी देर बाद कोशिश करो।",
                    "I cannot reach the internet right now and the phone's AI could not write this answer. Please ask again or try in a little while.")
        }
    }

    private fun isOnline(): Boolean = runCatching {
        val cm = app.getSystemService(android.net.ConnectivityManager::class.java) ?: return@runCatching true
        val net = cm.activeNetwork ?: return@runCatching false
        cm.getNetworkCapabilities(net)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }.getOrDefault(true)

    /** A full answer from the model on the phone. It appears on screen while it is being written. */
    private suspend fun offlineReply(command: String, s: Settings): String? {
        val recent = state.value.entries.take(2).reversed().map { it.command to it.reply }
        state.update { it.copy(streaming = "", activity = "Writing your answer…") }
        return onDevice.chat(command, s.onDeviceModelPath, s.assistantName, recent) { partial ->
            state.update { it.copy(streaming = shown(partial)) }
        }
    }

    /** What the model import is doing, shown in Settings. */
    val modelNote = MutableStateFlow("")

    /** Copies the small AI model file chosen by the owner into private storage. Tap Save in Settings afterwards. */
    fun importOnDeviceModel(uri: Uri, done: (path: String) -> Unit) {
        viewModelScope.launch {
            modelNote.value = "Copying the model, please wait. Large files take a minute."
            val result: Pair<String, String> = withContext(Dispatchers.IO) {
                try {
                    val resolver = app.contentResolver
                    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                        .orEmpty()
                    if (!(name.endsWith(".task", true) || name.endsWith(".bin", true))) {
                        "" to "This is not a model file. Choose a MediaPipe .task file."
                    } else {
                        val dir = File(app.filesDir, "models").apply { mkdirs() }
                        dir.listFiles()?.forEach { it.delete() }
                        val dest = File(dir, name)
                        val input = resolver.openInputStream(uri) ?: throw IllegalStateException("could not open the file")
                        input.use { source -> dest.outputStream().use { out -> source.copyTo(out) } }
                        if (dest.length() < 1_000_000L) {
                            dest.delete()
                            "" to "The file is too small to be a model."
                        } else {
                            dest.absolutePath to "Model ready: $name. Tap Save."
                        }
                    }
                } catch (e: Exception) {
                    "" to "Could not copy the model: ${e.message}"
                }
            }
            onDevice.release()
            modelNote.value = result.second
            if (result.first.isNotEmpty()) done(result.first)
        }
    }

    private var modelDownload: Job? = null
    /** True while the first-start question "download the model?" is on screen. */
    val askDownload = MutableStateFlow(false)
    fun answerDownload(yes: Boolean) {
        askDownload.value = false
        startupPrefs.edit().putBoolean("asked", true).apply()
        if (yes) downloadOnDeviceModel()
    }
    private val startupPrefs = app.getSharedPreferences("startup", android.content.Context.MODE_PRIVATE)

    /** At app start: if the phone has no model yet, download it by itself on Wi-Fi or mobile data (not while roaming). */
    private fun autoDownloadModel() {
        viewModelScope.launch {
            val s = app.settings.settings.first()
            if (startupPrefs.getBoolean("model_removed", false)) return@launch
            val ready = File(app.filesDir, "models/$MODEL_NAME")
            if (s.onDeviceModelPath.isNotBlank() && File(s.onDeviceModelPath).exists()) return@launch
            if (ready.exists() && ready.length() > 100_000_000L) {
                update { it.copy(onDeviceModelPath = ready.absolutePath, onDeviceAi = true) }
                return@launch
            }
            val cm = app.getSystemService(android.net.ConnectivityManager::class.java)
            val usable = runCatching { cm?.getNetworkCapabilities(cm.activeNetwork)?.let {
                it.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    it.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING)
            } == true }.getOrDefault(false)
            if (usable && !startupPrefs.getBoolean("asked", false)) askDownload.value = true
        }
    }

    /**
     * Downloads the small AI model inside the app (Qwen 2.5 0.5B, int8, about 550 MB, Apache-2.0 licence),
     * saves it in private storage and switches the small AI on. A broken download continues where it stopped.
     */
    fun downloadOnDeviceModel() {
        if (modelDownload?.isActive == true) return
        startupPrefs.edit().putBoolean("model_removed", false).apply()
        modelDownload = viewModelScope.launch {
            modelNote.value = "Starting download…"
            val result: Pair<String, String> = withContext(Dispatchers.IO) {
                val dir = File(app.filesDir, "models").apply { mkdirs() }
                val temp = File(dir, "download.part")
                try {
                    val have = if (temp.exists()) temp.length() else 0L
                    val client = okhttp3.OkHttpClient.Builder()
                        .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                        .build()
                    val builder = okhttp3.Request.Builder().url(MODEL_URL)
                    if (have > 0) builder.header("Range", "bytes=$have-")
                    client.newCall(builder.build()).execute().use { response ->
                        val resumed = response.code == 206
                        if (response.code == 416 && have > 0) return@use
                        if (!response.isSuccessful) return@withContext "" to "Download failed (error ${response.code}). It will try again next time."
                        val body = response.body ?: return@withContext "" to "Download failed: empty answer."
                        val start = if (resumed) have else 0L
                        val total = if (body.contentLength() > 0) start + body.contentLength() else -1L
                        var done = start
                        var lastPercent = -1
                        body.byteStream().use { input ->
                            java.io.FileOutputStream(temp, resumed).use { out ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    val n = input.read(buffer)
                                    if (n < 0) break
                                    out.write(buffer, 0, n)
                                    done += n
                                    val percent = if (total > 0) (done * 100 / total).toInt() else (done / 1_000_000L).toInt()
                                    if (percent != lastPercent) {
                                        lastPercent = percent
                                        modelNote.value = if (total > 0) "Downloading the model: $percent%" else "Downloading the model: ${done / 1_000_000L} MB"
                                    }
                                }
                            }
                        }
                    }
                    if (temp.length() < 500_000_000L) {
                        "" to "Download not finished yet. It continues next time."
                    } else {
                        dir.listFiles()?.filter { it != temp }?.forEach { it.delete() }
                        val dest = File(dir, MODEL_NAME)
                        temp.renameTo(dest)
                        dest.absolutePath to "Model ready. The phone's own AI is on."
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // The part file stays, so the next try continues from here.
                    "" to "Download paused: ${e.message ?: "no internet"}. It continues next time."
                }
            }
            onDevice.release()
            modelNote.value = result.second
            if (result.first.isNotEmpty()) update { it.copy(onDeviceModelPath = result.first, onDeviceAi = true) }
        }
    }

    fun cancelModelDownload() {
        modelDownload?.cancel()
        File(app.filesDir, "models/download.part").delete()
        modelNote.value = "Download cancelled."
    }

    /** Deletes the model file from this phone. */
    fun removeOnDeviceModel() {
        onDevice.release()
        startupPrefs.edit().putBoolean("model_removed", true).apply()
        viewModelScope.launch(Dispatchers.IO) { File(app.filesDir, "models").deleteRecursively() }
        modelNote.value = "Model removed. Tap Save."
    }

    /** The time stamp of the reply being read aloud right now, or 0. Drives the play and stop icon under a reply. */
    val readingId = MutableStateFlow(0L)
    private var readJob: Job? = null

    /** Read a reply aloud, or stop if that same reply is already being read. */
    fun toggleRead(id: Long, text: String) {
        if (state.value.status != Status.IDLE) return
        val sameOne = readingId.value == id
        readJob?.cancel()
        voice.stop()
        readingId.value = 0L
        if (sameOne) return
        readJob = viewModelScope.launch {
            readingId.value = id
            try {
                voice.speakAndWait(spoken(text))
            } finally {
                if (readingId.value == id) readingId.value = 0L
            }
        }
    }
    private var job: Job? = null
    private var answer: CompletableDeferred<Boolean>? = null

    /** Every chat on the screen, saved on this phone so it is still there after the app is closed. */
    private val chatStore = com.myassistant.agent.ChatStore(File(application.filesDir, "chats.json"))

    /** How many chats are saved on this phone. */
    fun savedChats(): Int = chatStore.count()

    /** For developer options: how many separate chats there are, and how big the chat file is. */
    fun chatCount(): Int = chatStore.sessions().size
    fun chatFileBytes(): Long = File(app.filesDir, "chats.json").length()

    /** For developer options: unloads the offline model from memory. It loads again on the next question. */
    fun releaseModel() { onDevice.release() }

    /** The id of the chat on screen. Every time the app is opened a new chat starts; the old ones wait in the side list. */
    private var currentSid = newSid()

    /** The saved chats for the side list, newest first. */
    val sessions = MutableStateFlow(chatStore.sessions())

    /** Which saved chat is open right now. */
    val currentChat = MutableStateFlow(currentSid)

    val state = MutableStateFlow(HomeState())

    private fun newSid() = "c" + System.currentTimeMillis() + (0..999).random()

    private fun refreshSessions() {
        sessions.value = chatStore.sessions()
    }

    /** Starts an empty chat. The chat that was open stays saved in the side list. */
    fun newChat() {
        if (job?.isActive == true) return
        history.clear()
        removeAttachment()
        currentSid = newSid()
        currentChat.value = currentSid
        state.update { it.copy(entries = emptyList(), streaming = "", activity = "", partial = "") }
        refreshSessions()
    }

    /** Opens an older chat from the side list and carries on from where it ended. */
    fun openChat(sid: String) {
        if (job?.isActive == true) return
        val items = chatStore.itemsOf(sid)
        history.clear()
        items.takeLast(12).forEach { history.add(it.command, it.reply) }
        removeAttachment()
        currentSid = sid
        currentChat.value = sid
        state.update {
            it.copy(
                entries = items.takeLast(300).reversed().map { i -> Entry(i.command, i.reply, i.actions, i.at, instant = true) },
                streaming = "", activity = "", partial = ""
            )
        }
    }

    /** Deletes one saved chat. If it is the one on screen, a fresh chat opens. */
    fun deleteChat(sid: String) {
        chatStore.deleteSession(sid)
        if (sid == currentSid) newChat() else refreshSessions()
    }

    /** The files the next commands are about (up to [MAX_ATTACHMENTS]). They stay until removed, so follow-up questions work. */
    val attachments = MutableStateFlow<List<Attachment>>(emptyList())
    val attachError = MutableStateFlow<String?>(null)

    /** True while picked files are being read. */
    val attaching = MutableStateFlow(false)

    fun attachText(text: String) {
        if (attachments.value.size >= MAX_ATTACHMENTS) {
            attachError.value = "You can attach up to $MAX_ATTACHMENTS files."
            return
        }
        attachments.update { it + Attachment("shared text.txt", text.take(60_000), text.length > 60_000) }
        attachError.value = null
    }

    fun attach(uri: Uri) = attachAll(listOf(uri))

    /** Photos, files and camera pictures all end up here. Together they can be at most [MAX_ATTACHMENTS]. */
    fun attachAll(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val room = MAX_ATTACHMENTS - attachments.value.size
        if (room <= 0) {
            attachError.value = "You can attach up to $MAX_ATTACHMENTS files."
            return
        }
        val picked = uris.distinct().take(room)
        val many = picked.size > 1 || attachments.value.isNotEmpty()
        viewModelScope.launch {
            attaching.value = true
            val problems = mutableListOf<String>()
            try {
                val read = withContext(Dispatchers.IO) {
                    picked.mapNotNull { uri ->
                        try {
                            Attachment.read(app, uri, many)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            problems += Attachment.displayName(app, uri) + ": " + (e.message ?: "Could not read the file.")
                            null
                        }
                    }
                }
                // The list may have changed while reading, so the limit is checked again.
                val added = read.take((MAX_ATTACHMENTS - attachments.value.size).coerceAtLeast(0))
                if (added.isNotEmpty()) attachments.update { (it + added).take(MAX_ATTACHMENTS) }
                if (added.size < read.size || picked.size < uris.distinct().size) {
                    problems += "Only $MAX_ATTACHMENTS files fit in one message, the rest were left out."
                }
            } finally {
                attaching.value = false
            }
            attachError.value = problems.takeIf { it.isNotEmpty() }?.joinToString("\n")?.take(300)
        }
    }

    /** The attached files once they have appeared in the chat. They stay in use for follow-up questions. */
    val sentFiles = MutableStateFlow<List<Attachment>>(emptyList())

    fun removeAttachmentAt(index: Int) {
        val before = attachments.value
        if (index !in before.indices) return
        val after = before.filterIndexed { i, _ -> i != index }
        // Files already shown in the chat stay "in use", so taking one away does not turn the rest into a new message.
        if (sentFiles.value === before) sentFiles.value = after
        attachments.value = after
        attachError.value = null
    }

    fun removeAttachment() {
        sentFiles.value = emptyList()
        attachments.value = emptyList()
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
        // A new chat starts every time the app opens, so the model begins with a clean slate.
        history.clear()
        autoDownloadModel()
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
            settings.collect {
                speaker.configure(it.ttsVoice, it.ttsRate, it.ttsPitch)
                onDevice.speed = it.speedMode
                onDevice.length = it.replyLength
            }
        }
        // Get ready early: wake the server and load the phone's AI while the person is still opening the app.
        viewModelScope.launch {
            val first = app.settings.settings.first()
            if (!first.preConnect) return@launch
            runCatching { agent.warmUp() }
            onDevice.speed = first.speedMode
            onDevice.length = first.replyLength
            if (offlineReady(first) && com.myassistant.data.Perf.canPreloadModel) onDevice.warmUp(first.onDeviceModelPath)
        }
    }

    /** Opens the connection to the server before it is needed (a sleeping server takes a while to wake). */
    private fun warmConnection() {
        if (app.latestSettings.preConnect) runCatching { agent.warmUp() }
    }

    fun listen() {
        warmConnection()
        val s = app.latestSettings
        if (s.enabled && s.liveDefault && liveRoute(s) != null) startLive() else startCommand(null)
    }

    /** Where a live conversation connects: the owner's server, or Google with the phone's own Gemini key. Null when neither is set. */
    private fun liveRoute(s: Settings): LiveRoute? {
        // The owner's own key goes straight to Google: one hop less, and no sleeping server to wake up.
        val own = app.settings.key(Provider.GEMINI)
        if (own.isNotBlank()) return LiveRoute.Direct(own)
        if (!s.serverMode) return null
        return app.settings.proxyToken().takeIf { it.isNotBlank() }?.let { LiveRoute.Server(s.proxyUrl.trim(), it) }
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
        val session = LiveSession(route, s, tools, ui, { claudeLoop.systemPrompt(it.copy(speedMode = com.myassistant.data.SpeedMode.TURBO)) }, app.packageName, liveHost)
        live = session
        session.start()
    }

    @Volatile private var liveStatus = Status.IDLE

    private val liveHost = object : LiveHost {
        override fun onPhase(phase: LivePhase) {
            val (status, look) = when (phase) {
                // Connecting should feel like listening, not a stuck rainbow.
                LivePhase.CONNECTING -> Status.THINKING to VisualState.LISTENING
                LivePhase.THINKING -> Status.THINKING to VisualState.THINKING
                LivePhase.LISTENING -> Status.LISTENING to VisualState.LISTENING
                LivePhase.SPEAKING -> Status.SPEAKING to VisualState.SPEAKING
            }
            liveStatus = status
            state.update { if (it.status == Status.CONFIRMING) it else it.copy(status = status) }
            visual.setFakeLevel(false)
            visual.setState(look)
            if (phase == LivePhase.LISTENING) {
                visual.setUserLine("")
                visual.setText("")
            }
        }

        override fun onUserText(text: String) {
            val shownText = Lang.roman(text)
            state.update { it.copy(partial = shownText) }
            visual.setUserLine(shownText)
        }

        override fun onReplyText(text: String) {
            visual.setText(shown(text))
        }

        override fun onHands(busy: Boolean) {
            visual.setHandsBusy(busy)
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
        warmConnection()
        if (text.isNotBlank()) startCommand(text.trim())
    }

    /** Text typed into the popup: goes into the live conversation, or replaces what is being listened for. */
    private fun typedFromPopup(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        val session = live
        if (session != null) {
            session.sendText(t)
            visual.setUserLine(t)
            visual.setText("")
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

    /** True while the current command was typed, not spoken (Settings > Replies can keep typed answers silent). */
    private var typedCommand = false

    private fun startCommand(typed: String?) {
        if (job?.isActive == true) return
        typedCommand = typed != null
        voice.stop()
        visual.cancelPreview()
        // A typed message needs no microphone service, so no "Mevora is working" notification appears.
        beginTask(withService = typed == null)
        job = viewModelScope.launch {
            var command = typed.orEmpty()
            val actions = mutableListOf<String>()
            try {
                val current = app.settings.settings.first()
                if (!current.enabled) return@launch say("", "Mevora is off. Turn it on in Settings.", actions)
                var followUps = 0
                var silences = 0
                val hands = typed == null && current.handsFree && attachments.value.isEmpty()
                while (true) {
                    if (typed == null) {
                        state.update { it.copy(status = Status.LISTENING, partial = "") }
                        visual.setState(VisualState.LISTENING)
                        visual.setUserLine("")
                        visual.setText("")
                        visual.setStatusLine("")
                        command = try {
                            speech.listen(
                                current.speechLocale,
                                onPartial = { text ->
                                    state.update { it.copy(partial = Lang.roman(text)) }
                                    visual.setUserLine(Lang.roman(text))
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
                    val feedback = learned.feedback(command, tools.music)
                    if (feedback != null) {
                        say(command, feedback, actions)
                        if (hands) continue
                        break
                    }
                    // What the microphone heard: the owner's own fixes first, then the built-in dictionary (never touching taught words).
                    if (typed == null) {
                        // Taught words, saved contact names and nicknames are never "corrected".
                        val keep = speech.corrections.rightWords().flatMap { it.lowercase().split(' ') }.toMutableSet()
                        runCatching {
                            com.myassistant.data.ContactBook.all.value.forEach { c ->
                                c.names().forEach { n -> n.lowercase().split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }.forEach { keep.add(it) } }
                            }
                        }
                        command = com.myassistant.data.Dictionary.fix(speech.corrections.apply(command), keep)
                    }
                    command = Spelling.fixNames(command)
                    actions.clear()
                    tools.callStarted = false
                    synchronized(tools.recent) { tools.recent.clear() }
                    ui.newCommand(current)
                    tools.disabled = SkillCatalog.disabledTools(current.disabledSkills)
                    state.update { it.copy(status = Status.THINKING, partial = Lang.roman(command), activity = "Understanding your message…", streaming = "") }
                    visual.setLevel(0f)
                    visual.setState(VisualState.THINKING)
                    visual.setUserLine(Lang.roman(command))
                    visual.setText("")
                    visual.setStatusLine("Understanding your message…")
                    // A macro is matched on the exact phrase and then run by the AI with the usual confirmations.
                    val files = attachments.value
                    val file = if (files.isEmpty()) null else Attachment.bundle(files)
                    if (files.isNotEmpty() && files !== sentFiles.value) {
                        sentFiles.value = files
                        state.update { it.copy(files = files) }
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
                    var quickDone = false
                    phoneTask = false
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
                    } else (if (current.quickTasks) (localBrain.answer(command, current.assistantName) ?: fastPath.tryHandle(command) { noteAction(actions, it) } ?: learned.tryHandle(command, tools) { noteAction(actions, it) }) else null)
                        ?.also { quickDone = true }
                        ?: if (current.offlineOnly || !isOnline() || agent.usable(current).isEmpty()) {
                            // The online AI cannot be reached (or has no token): the model on the phone takes over.
                            phoneAi(command, current, actions) ?: unavailableMessage(current)
                        } else {
                            try {
                                agent.run(command, current, ui.foregroundApp()) { noteAction(actions, it) }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                // Every online AI failed before doing anything: the phone's own model answers instead.
                                if (e.message?.startsWith("No model could answer") == true) {
                                    phoneAi(command, current, actions) ?: unavailableMessage(current)
                                } else throw e
                            }
                        }
                    // One example is enough: if the AI ran exactly one safe action, remember the sentence for next time.
                    if (!quickDone && file == null && macro == null) {
                        learned.learnFrom(command, synchronized(tools.recent) { tools.recent.toList() })
                    }
                    if (tools.callStarted) {
                        record(command, reply, actions)
                        break
                    }
                    AssistantAccessibilityService.instance?.hideOverlay()
                    quietNext = (quickDone || phoneTask) && current.quickQuiet
                    backgroundNext = (quickDone || phoneTask) && current.quickBackground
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
            state.update { it.copy(status = Status.IDLE, partial = "", activity = "", streaming = "") }
        }
        job?.invokeOnCompletion { cause -> if (cause == null) endTask() }
    }

    /** Keeps the action list and moves the on-screen stage forward: after a search the model reads and learns. */
    private fun noteAction(actions: MutableList<String>, action: String) {
        actions.add(action)
        val next = if (action.startsWith("web_search")) "Reading sources and learning…" else "Writing your answer…"
        state.update { if (it.status == Status.THINKING) it.copy(activity = next) else it }
    }

    private fun beginTask(withService: Boolean = true) {
        active.value = true
        app.taskActive = true
        if (withService && app.hasPermission(Manifest.permission.RECORD_AUDIO)) {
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
        val savedAt = System.currentTimeMillis()
        val savedCommand = com.myassistant.data.Dictionary.canon(Lang.roman(command))
        val savedReply = shown(reply)
        val savedActions = actions.toList()
        state.update {
            it.copy(
                status = Status.IDLE,
                partial = "",
                activity = "",
                files = emptyList(),
                streaming = "",
                entries = (listOf(Entry(savedCommand, savedReply, savedActions, savedAt, files = it.files, instant = it.streaming.isNotEmpty())) + it.entries).take(300)
            )
        }
        val sid = currentSid
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { chatStore.add(savedCommand, savedReply, savedActions, savedAt, sid) }
            refreshSessions()
        }
    }

    /** True while a quick-task confirmation is shown on screen without being spoken. */
    private var quietNext = false

    /** True when a quick task finishes in the background: only a small toast, no glow and no speaking. */
    private var backgroundNext = false

    private suspend fun say(command: String, reply: String, actions: List<String>) {
        record(command, reply, actions)
        // Nothing to say (for example after controlling an app): stay silent, like Skydive.
        if (reply.isBlank()) {
            visual.setStatusLine("")
            visual.setState(VisualState.IDLE)
            state.update { it.copy(status = Status.IDLE) }
            return
        }
        if (backgroundNext) {
            backgroundNext = false
            quietNext = false
            visual.setStatusLine("")
            visual.setState(VisualState.IDLE)
            state.update { it.copy(status = Status.IDLE) }
            // A typed message already shows its answer in the chat, so no pop-up. A spoken one gets a small note.
            if (!typedCommand) android.widget.Toast.makeText(app, shown(reply), android.widget.Toast.LENGTH_SHORT).show()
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
                // A quick task confirmed quietly is shown for a moment instead of being read out.
                // Spoken out loud only when the owner spoke; a typed message always gets a silent, written answer.
                val mute = typedCommand || app.latestSettings.speakReplies == com.myassistant.data.SpeakReplies.NEVER
                // A silent reply stays on screen for a moment, longer when it is long, instead of being read out.
                if (mute) delay((900 + reply.length * 12L).coerceAtMost(6000L))
                else if (quietNext) delay(1100) else voice.speakAndWait(spoken(reply))
            } finally {
                quietNext = false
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
        state.update { it.copy(status = Status.IDLE, partial = "", question = null, files = emptyList(), streaming = "") }
        visual.flashError()
    }

    fun clearLog() {
        history.clear()
        chatStore.clear()
        removeAttachment()
        currentSid = newSid()
        currentChat.value = currentSid
        state.update { it.copy(entries = emptyList(), streaming = "") }
        refreshSessions()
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

/** Emojis are for the eyes; the voice would read their names out loud, so they are taken out of what is spoken. */
private fun withoutEmoji(text: String): String = buildString {
    var i = 0
    while (i < text.length) {
        val cp = text.codePointAt(i)
        val n = Character.charCount(cp)
        val emoji = cp in 0x1F000..0x1FAFF || cp in 0x2600..0x27BF || cp in 0x2B00..0x2BFF || cp == 0xFE0F || cp == 0x200D || cp in 0x2300..0x23FF
        if (!emoji) append(text, i, i + n)
        i += n
    }
}.replace(Regex("[ \\t]{2,}"), " ")

/** Text for the voice: code is shown on screen, not read out. */
private fun spoken(reply: String) =
    reply.split("```").filterIndexed { i, _ -> i % 2 == 0 }.joinToString(" ").let(::withoutEmoji).trim()
        .ifEmpty { Lang.pick("कोड स्क्रीन पर है।", "The code is on the screen.") }


/** An outgoing message waiting for the owner: read it, copy it, edit it, then send or cancel. */
class MessageDraft(val who: String, val text: String, val result: CompletableDeferred<String?>)

private const val MODEL_NAME = "Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"
private const val MODEL_URL = "https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/resolve/main/$MODEL_NAME"
