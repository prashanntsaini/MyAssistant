package com.myassistant.agent

import android.content.Context
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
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
    private val busy = Mutex()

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
    }

    private fun engine(path: String): LlmInference? {
        if (llm != null && loadedPath == path) return llm
        release()
        if (!File(path).exists()) return null
        val options = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(path)
            .setMaxTokens(1280)
            .build()
        llm = LlmInference.createFromOptions(context, options)
        loadedPath = path
        return llm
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

    private fun chatPrompt(command: String, path: String, name: String, history: List<Pair<String, String>>): String {
        val system = "You are $name, a warm, honest personal assistant running offline on the owner's phone. " +
            "You have no internet, so you cannot search the web or know recent news, prices or scores; say so plainly if the question needs that. " +
            "Answer in the owner's language (English, or Hindi written in roman letters/Hinglish if they use it). " +
            "Give a thorough, well organised answer in plain paragraphs, no markdown symbols: start with the direct answer, then the key facts, " +
            "examples, steps or trade-offs, and end with a one-line takeaway. Aim for 200 to 350 words unless the question is tiny. " +
            "Never invent facts, numbers or quotes; if you are unsure, say so."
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
    suspend fun chat(raw: String, modelPath: String, name: String, history: List<Pair<String, String>>): String? {
        if (raw.isBlank() || modelPath.isBlank()) return null
        busy.lock()
        try {
            val out = withContext(Dispatchers.Default) {
                runCatching { engine(modelPath)?.generateResponse(chatPrompt(raw.trim(), modelPath, name, history)) }.getOrNull()
            } ?: return null
            return out.trim().takeIf { it.length > 20 }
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
