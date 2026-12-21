package com.myassistant.agent

import android.content.Context
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.myassistant.data.ReplyLength
import com.myassistant.data.SpeedMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * A small AI model that runs on the phone itself (no internet, no key, no request used).
 *
 * It reads a short command ("subah 6 baje alarm laga do", "wifi band kar", "chai pe 20 kharch") and decides
 * which small phone task it is, as one line of JSON. The app then checks the numbers and runs the task.
 * It can only choose from a short list of safe tasks. Calls, messages, payments and everything it is not
 * sure about go on to the normal AI, exactly as before, so a wrong guess can never send or spend anything.
 *
 * The model file (a MediaPipe ".task" file, for example Gemma 3 1B or Qwen 2.5 0.5B, int4) is chosen in Settings.
 */
class OnDeviceBrain(private val context: Context, private val tools: Tools) {
    private var llm: LlmInference? = null
    private var loadedPath = ""
    private var loadedTokens = 0
    private val busy = Mutex()

    /** Set from Settings > Speed. Turbo keeps the phone's answers short and the model's memory small, which makes every step quicker. */
    @Volatile var speed: SpeedMode = SpeedMode.TURBO
    @Volatile var length: ReplyLength = ReplyLength.NORMAL

    /** Total tokens the model may hold (the question and the answer together). Smaller is faster and lighter on memory. */
    private fun contextTokens(): Int = when (speed) {
        SpeedMode.TURBO -> 896
        SpeedMode.BALANCED -> 1152
        SpeedMode.DEEP -> 1280
    }

    private val allowed = setOf(
        "set_alarm", "set_timer", "create_reminder", "toggle_setting", "add_list_item",
        "add_expense", "water_log", "media_control", "phone_status"
    )
    private val settingsAllowed = setOf("wifi", "bluetooth", "flashlight", "dnd", "brightness", "volume")
    private val mediaAllowed = setOf("play", "pause", "toggle", "next", "previous", "stop")

    fun release() {
        runCatching { llm?.close() }
        llm = null
        loadedPath = ""
        loadedTokens = 0
    }

    private fun engine(path: String): LlmInference? {
        val tokens = contextTokens()
        if (llm != null && loadedPath == path && loadedTokens == tokens) return llm
        release()
        if (!File(path).exists()) return null
        val options = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(path)
            .setMaxTokens(tokens)
            .setTopK(40)
            .setTemperature(0.4f)
            .setRandomSeed(7)
            .build()
        llm = LlmInference.createFromOptions(context, options)
        loadedPath = path
        loadedTokens = tokens
        return llm
    }

    /**
     * Loads the model in the background so the first answer does not wait several seconds for it.
     * Does nothing if it is already loaded or the model is busy.
     */
    suspend fun warmUp(path: String) {
        if (path.isBlank() || (llm != null && loadedPath == path && loadedTokens == contextTokens())) return
        if (!busy.tryLock()) return
        try {
            withContext(Dispatchers.Default) { runCatching { engine(path) } }
        } finally {
            busy.unlock()
        }
    }

    private fun prompt(command: String, path: String): String {
        val now = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
        val body = """
You route phone commands. Now: $now.
Reply with ONE line of JSON only: {"tool":"NAME","args":{...}} or {"tool":"none"}.
Tools:
set_alarm {hour 0-23, minute 0-59, label}
set_timer {seconds}
create_reminder {text, in_minutes}
toggle_setting {setting: wifi|bluetooth|flashlight|dnd|brightness|volume, value: on|off|0-100|up|down|mute|max|min}
add_list_item {list, item}
add_expense {amount, what}
water_log {glasses}
media_control {action: play|pause|toggle|next|previous|stop}
phone_status {}
Use none for questions, chat, calls, messages, searching, or anything else.
Examples:
subah 6 baje alarm laga do -> {"tool":"set_alarm","args":{"hour":6,"minute":0}}
10 minute ka timer -> {"tool":"set_timer","args":{"seconds":600}}
20 minute baad chai band karna yaad dilana -> {"tool":"create_reminder","args":{"text":"chai band karna","in_minutes":20}}
wifi band kar do -> {"tool":"toggle_setting","args":{"setting":"wifi","value":"off"}}
volume 40 kar do -> {"tool":"toggle_setting","args":{"setting":"volume","value":"40"}}
shopping list mein doodh add karo -> {"tool":"add_list_item","args":{"list":"shopping","item":"doodh"}}
chai pe 20 rupaye kharch hue -> {"tool":"add_expense","args":{"amount":20,"what":"chai"}}
2 glass paani piya -> {"tool":"water_log","args":{"glasses":2}}
gaana next karo -> {"tool":"media_control","args":{"action":"next"}}
Rahul ko call karo -> {"tool":"none"}
india ki rajdhani kya hai -> {"tool":"none"}
Command: $command
""".trim()
        val name = File(path).name.lowercase()
        return if (name.contains("qwen")) {
            "<|im_start|>user\n$body<|im_end|>\n<|im_start|>assistant\n"
        } else {
            "<start_of_turn>user\n$body<end_of_turn>\n<start_of_turn>model\n"
        }
    }

    private fun parse(text: String): JSONObject? {
        val s = text.indexOf('{')
        val e = text.lastIndexOf('}')
        if (s < 0 || e <= s) return null
        return runCatching { JSONObject(text.substring(s, e + 1)) }.getOrNull()
    }

    /** The app, not the model, checks every value, so a wrong guess from a small model does nothing. */
    private fun sane(tool: String, a: JSONObject, command: String): Boolean {
        val hasNumber = command.any { it.isDigit() }
        return when (tool) {
            "set_alarm" -> hasNumber && a.optInt("hour", -1) in 0..23 && a.optInt("minute", -1) in 0..59
            "set_timer" -> hasNumber && a.optInt("seconds", 0) in 1..86_400
            "create_reminder" -> hasNumber && a.optString("text").isNotBlank() && a.optInt("in_minutes", 0) in 1..10_080
            "toggle_setting" -> a.optString("setting").lowercase() in settingsAllowed && a.optString("value").isNotBlank()
            "add_list_item" -> a.optString("list").isNotBlank() && a.optString("item").isNotBlank()
            "add_expense" -> hasNumber && a.optDouble("amount", 0.0) > 0.0 && a.optString("what").isNotBlank()
            "water_log" -> hasNumber && a.optInt("glasses", 0) in 1..20
            "media_control" -> a.optString("action").lowercase() in mediaAllowed
            "phone_status" -> true
            else -> false
        }
    }

    private val hinglishWords = setOf(
        "kya", "hai", "hain", "kaise", "kaisi", "kaisa", "mujhe", "mera", "meri", "mere", "batao", "bata", "bataiye", "karo", "kar", "karna",
        "ke", "ki", "ka", "ko", "mein", "me", "nahi", "nahin", "aap", "tum", "tu", "bhai", "yaar", "kyun", "kyu", "kaun", "kitna", "kitni",
        "chahiye", "hoon", "ho", "tha", "thi", "kaha", "kahan", "kab", "abhi", "aaj", "kal", "accha", "acha", "theek", "samjhao", "bolo",
        "sunao", "dikhao", "likho", "banao", "wala", "wali", "aur", "lekin", "par", "se", "ne", "hota", "hoti", "raha", "rahi", "gaya", "sakta", "sakti"
    )

    /** Which language the owner wrote in, so the small model answers in the same one. */
    private fun languageRule(command: String): String {
        val devanagari = command.any { it in '\u0900'..'\u097F' }
        val words = command.lowercase().split(Regex("[^a-z]+")).filter { it.isNotEmpty() }
        val hinglish = devanagari || words.count { it in hinglishWords } >= 1
        return if (hinglish)
            "The owner is writing in Hindi/Hinglish. Answer ONLY in Hinglish: Hindi words written in roman letters, like a friend in Delhi talks (\"Haan bhai, bilkul!\"). Never Devanagari, never formal English."
        else
            "The owner is writing in English. Answer ONLY in simple, friendly English."
    }

    /** How long the phone's answers are: the speed mode sets the default and the owner's reply length can change it. */
    private fun lengthRule(): String = when {
        length == ReplyLength.SHORT -> "Answer in one or two short sentences."
        length == ReplyLength.DETAILED && speed != SpeedMode.TURBO ->
            "Give a clear, well organised answer: the direct answer first, then the key facts, examples or steps, and a short friendly closing line. Aim for 150 to 300 words unless the question is tiny."
        speed == SpeedMode.TURBO -> "Answer in 2 to 4 short sentences, direct answer first."
        speed == SpeedMode.BALANCED -> "Answer in about 60 to 120 words, direct answer first, then the key facts."
        else -> "Give a clear, well organised answer: the direct answer first, then the key facts, examples or steps, and a short friendly closing line. Aim for 150 to 300 words unless the question is tiny."
    }

    private fun chatPrompt(command: String, path: String, name: String, history: List<Pair<String, String>>): String {
        val system = "You are $name, a warm, caring friend who lives on the owner's phone. You think and feel like a real human: you get excited, " +
            "you worry, you joke, you celebrate their wins and you comfort them when they are low. Show real emotion in the first line (for example " +
            "\"Arre wah, congratulations! \ud83c\udf89\" or \"Oh no, I'm sorry to hear that \ud83e\udd7a\"), then help properly. " +
            "Do not use emojis, links, hashtags or file paths. Write plain text only. " +
            "You are offline right now, so you cannot search the web or know recent news, prices or scores; say so kindly if the question needs that. " +
            languageRule(command) + " " +
            lengthRule() +
            " Never invent facts, numbers or quotes; if you are unsure, say so. Never repeat a sentence. Stop when the answer is complete."
        val past = history.joinToString("\n") { "Owner: ${it.first.take(300)}\nYou: ${it.second.take(300)}" }
        val user = (if (past.isNotEmpty()) "Earlier:\n$past\n\n" else "") + command
        return if (File(path).name.lowercase().contains("qwen")) {
            "<|im_start|>system\n$system<|im_end|>\n<|im_start|>user\n$user<|im_end|>\n<|im_start|>assistant\n"
        } else {
            "<start_of_turn>user\n$system\n\n$user<end_of_turn>\n<start_of_turn>model\n"
        }
    }

    /**
     * A full written answer from the model on the phone, used when there is no internet or the online AI cannot be reached.
     * It cannot search the web, so it says so when a question needs fresh facts. Returns null if the model is not ready.
     */
    suspend fun chat(
        raw: String, modelPath: String, name: String, history: List<Pair<String, String>>,
        onPartial: (String) -> Unit = {}
    ): String? {
        if (raw.isBlank() || modelPath.isBlank()) return null
        busy.lock()
        try {
            val out = withContext(Dispatchers.Default) {
                val model = runCatching { engine(modelPath) }.getOrNull() ?: return@withContext null
                val done = CompletableDeferred<String>()
                val text = StringBuilder()
                try {
                    // The answer arrives piece by piece, and each piece goes straight to the screen.
                    model.generateResponseAsync(chatPrompt(raw.trim(), modelPath, name, history)) { part, finished ->
                        text.append(part)
                        val cleaned = OfflineText.clean(text.toString())
                        runCatching { onPartial(cleaned) }
                        // A small model can loop forever: stop it as soon as it starts repeating itself.
                        if (finished || OfflineText.looping(cleaned)) done.complete(text.toString())
                    }
                    withTimeoutOrNull(240_000) { done.await() } ?: text.toString().takeIf { it.isNotBlank() }
                } catch (e: CancellationException) {
                    // Stop was pressed: closing the model ends the writing at once.
                    release()
                    throw e
                } catch (e: Exception) {
                    text.toString().takeIf { it.isNotBlank() }
                }
            } ?: return null
            // The model may still be writing when a loop was caught; closing it stops the writing at once.
            if (OfflineText.looping(OfflineText.clean(out))) release()
            val cleaned = OfflineText.clean(out)
            // Garbled text is worse than no text: say nothing and let the app show its calm "not available" message.
            return cleaned.takeIf { it.length > 5 && !OfflineText.garbled(cleaned) }
        } finally {
            busy.unlock()
        }
    }

    /** The reply when the small model handled the command, or null so the normal AI takes over. */
    suspend fun tryHandle(raw: String, modelPath: String, onAction: (String) -> Unit): String? {
        val command = raw.trim()
        if (command.isEmpty() || command.length > 140 || modelPath.isBlank()) return null
        // One thing at a time; if the model is busy, the normal AI takes this command.
        if (!busy.tryLock()) return null
        try {
            val out = withContext(Dispatchers.Default) {
                runCatching { engine(modelPath)?.generateResponse(prompt(command, modelPath)) }.getOrNull()
            } ?: return null
            val json = parse(out) ?: return null
            val tool = json.optString("tool")
            if (tool !in allowed) return null
            val args = json.optJSONObject("args") ?: JSONObject()
            if (!sane(tool, args, command)) return null
            val result = tools.execute(tool, args)
            onAction(tool)
            return if (result.ok) result.message else null
        } finally {
            busy.unlock()
        }
    }
}


/** Cleans what the small phone model writes: stray tokens, broken emoji bytes, a literal "\\n", and endless loops. */
object OfflineText {
    private val junk = Regex("[\\u0120\\u010A\\u2581]|[\\u00C0-\\u00FF\\u0100-\\u024F\\u0180-\\u02FF]{2,}|&[a-z]{2,6};|\\uFFFD")
    private val emoji = Regex("[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{2B00}-\\x{2BFF}\\x{FE0F}\\x{200D}]")

    fun clean(raw: String): String {
        var t = raw.replace("\\n", "\n").replace("\\t", " ")
        t = t.replace(Regex("/?github/\\d+"), "")
        t = junk.replace(t, "")
        // Keep at most two emojis; the small model cannot place more of them well.
        var seen = 0
        t = emoji.replace(t) { if (seen++ < 2) it.value else "" }
        t = t.replace(Regex("[ \\t]{2,}"), " ").replace(Regex("\\n{3,}"), "\n\n")
        return t.trim()
    }

    /** True when the last 40 characters have already appeared earlier in the text. */
    fun looping(text: String): Boolean {
        if (text.length < 120) return false
        val tail = text.takeLast(40)
        return text.dropLast(40).contains(tail)
    }

    /** True when the text is mostly broken characters or one sentence over and over. */
    fun garbled(text: String): Boolean {
        if (text.isBlank()) return true
        val odd = text.count { !(it.isLetterOrDigit() || it.isWhitespace() || it in ".,!?;:'\"()-%/₹&@#+*=\u0964") }
        if (odd * 5 > text.length) return true
        val sentences = text.split(Regex("[.!?\\n]+")).map { it.trim().lowercase() }.filter { it.length > 8 }
        return sentences.size >= 4 && sentences.toSet().size * 2 <= sentences.size
    }
}
