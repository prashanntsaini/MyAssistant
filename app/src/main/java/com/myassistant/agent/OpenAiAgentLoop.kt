package com.myassistant.agent

import com.myassistant.data.Lang
import com.myassistant.data.ReplyLength
import com.myassistant.data.Settings
import com.myassistant.data.SpeedMode
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The same tool-calling loop as AgentLoop, in the OpenAI chat format used by Gemini, Groq and OpenRouter. */
class OpenAiAgentLoop(
    private val client: OpenAiClient,
    private val tools: Tools,
    private val history: ChatHistory,
    private val systemPrompt: (Settings) -> String
) {
    /** Pictures that go with the current command. */
    var images: List<String> = emptyList()

    fun warmUp() = client.warmUp()

    /** Requests sent and time spent waiting for the AI in the last run. FailoverAgent uses them to learn which model is fastest. */
    @Volatile var requests = 0
    @Volatile var waitedMs = 0L

    suspend fun run(
        baseUrl: String,
        apiKey: String,
        model: String,
        command: String,
        settings: Settings,
        foregroundApp: String,
        onAction: (String) -> Unit
    ): String {
        val messages = JSONArray()
        messages.put(message("system", systemPrompt(settings) + "\nCall tools only through the tool-calling interface; never write tool calls or JSON in your reply."))
        requests = 0
        waitedMs = 0L
        history.forModel(settings.speedMode.recentChats).forEach { (user, assistant) ->
            messages.put(message("user", user))
            messages.put(message("assistant", assistant))
        }
        val now = SimpleDateFormat("EEEE, d MMMM yyyy, HH:mm z", Locale.ENGLISH).format(Date())
        val front = if (foregroundApp.isEmpty()) "" else "\n[Last app in front: $foregroundApp]"
        val asked = "[Current time: $now]$front${tools.contextLine()}\n$command"
        if (images.isEmpty()) {
            messages.put(message("user", asked))
        } else {
            val parts = JSONArray().put(JSONObject().put("type", "text").put("text", asked))
            images.forEach { url ->
                parts.put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", url)))
            }
            messages.put(JSONObject().put("role", "user").put("content", parts))
        }

        val toolDefs = openAiTools(tools.definitions())
        // Only Google's models take a "thinking level"; if one rejects it the request is repeated without it.
        var effort: String? = if (baseUrl.contains("generativelanguage")) settings.speedMode.effort else null
        val cap = tokenCap(settings)
        var steps = 0
        var screenUsed = false
        val partial = StringBuilder()
        while (steps < MAX_STEPS) {
            trimOldToolMessages(messages)
            val body = JSONObject()
                .put("model", model)
                .put("messages", messages)
                .put("tools", toolDefs)
                .put("tool_choice", "auto")
            if (cap > 0) body.put("max_tokens", cap)
            if (effort != null) body.put("reasoning_effort", effort)
            val started = System.nanoTime()
            val response = try {
                client.send(baseUrl, apiKey, body, settings.speedMode.timeoutSec)
            } catch (e: ApiException) {
                if (effort != null && e.status == 400) {
                    effort = null
                    continue
                }
                throw e
            }
            requests++
            waitedMs += (System.nanoTime() - started) / 1_000_000L
            steps++

            val choices = response.optJSONArray("choices")
            if (choices == null || choices.length() == 0) return Lang.pick("जवाब खाली आया, दोबारा कोशिश करो।", "Empty reply. Please try again.")
            val choice = choices.getJSONObject(0)
            val reply = choice.getJSONObject("message")
            val calls = reply.optJSONArray("tool_calls")

            if (calls != null && calls.length() > 0) {
                // Echo the calls back exactly as received (Gemini needs its hidden fields kept).
                val content = if (reply.isNull("content")) "" else reply.optString("content", "")
                messages.put(JSONObject().put("role", "assistant").put("content", content).put("tool_calls", calls))
                val parsed = (0 until calls.length()).map { i ->
                    val call = calls.getJSONObject(i)
                    val function = call.getJSONObject("function")
                    val input = runCatching { JSONObject(function.optString("arguments", "{}").ifBlank { "{}" }) }
                        .getOrDefault(JSONObject())
                    Triple(call, function.getString("name"), input)
                }
                if (parsed.any { it.second in SCREEN_TOOLS }) screenUsed = true
                val outcomes = runToolBatch(tools, parsed.map { it.second to it.third })
                for (i in parsed.indices) {
                    val (call, name, _) = parsed[i]
                    val result = outcomes[i]
                    onAction("$name: ${if (result.ok) "done" else "failed"}")
                    messages.put(
                        JSONObject()
                            .put("role", "tool")
                            .put("tool_call_id", call.optString("id"))
                            .put("name", name)
                            .put("content", result.message)
                    )
                }
                continue
            }

            val piece = if (reply.isNull("content")) "" else reply.optString("content", "")
            partial.append(piece)
            if (choice.optString("finish_reason") == "length") {
                messages.put(message("assistant", piece))
                messages.put(message("user", "Continue exactly where you stopped and finish every remaining part."))
                continue
            }
            val text = partial.toString().trim()
            history.add(command, text.ifEmpty { "Done." })
            return if (text.isEmpty() && screenUsed) "" else text.ifEmpty { "Done." }
        }
        return Lang.pick("इतने स्टेप में यह पूरा नहीं हो पाया।", "I could not finish this within $MAX_STEPS steps.")
    }

    /** A safety cap on the length of one answer. Deep mode has none. Thinking models count their thinking in it, so it stays generous. */
    private fun tokenCap(s: Settings): Int = when {
        s.speedMode == SpeedMode.DEEP -> 0
        s.replyLength == ReplyLength.DETAILED -> 3500
        s.speedMode == SpeedMode.TURBO -> 2000
        else -> 3000
    }

    private fun message(role: String, text: String) = JSONObject().put("role", role).put("content", text)

    /** Converts the Claude-style tool list. Tools without parameters omit them: some services reject empty schemas. */
    private fun openAiTools(defs: JSONArray): JSONArray {
        val out = JSONArray()
        for (i in 0 until defs.length()) {
            val d = defs.getJSONObject(i)
            val schema = d.getJSONObject("input_schema")
            val properties = schema.getJSONObject("properties")
            val function = JSONObject().put("name", d.getString("name")).put("description", d.getString("description"))
            if (properties.length() > 0) {
                val parameters = JSONObject().put("type", "object").put("properties", properties)
                val required = schema.optJSONArray("required")
                if (required != null && required.length() > 0) parameters.put("required", required)
                function.put("parameters", parameters)
            }
            out.put(JSONObject().put("type", "function").put("function", function))
        }
        return out
    }
}
