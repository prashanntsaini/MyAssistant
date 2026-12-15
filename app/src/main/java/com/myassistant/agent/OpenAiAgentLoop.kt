package com.myassistant.agent

import com.myassistant.data.Lang
import com.myassistant.data.Settings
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
        history.forModel().forEach { (user, assistant) ->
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
        var steps = 0
        var screenUsed = false
        val partial = StringBuilder()
        while (steps < MAX_STEPS) {
            val body = JSONObject()
                .put("model", model)
                .put("messages", messages)
                .put("tools", toolDefs)
                .put("tool_choice", "auto")
            val response = client.send(baseUrl, apiKey, body)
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
