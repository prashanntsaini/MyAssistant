package com.myassistant.agent

import com.myassistant.data.Provider
import com.myassistant.data.Settings
import com.myassistant.data.SettingsStore
import com.myassistant.data.SpeedMode
import kotlinx.coroutines.CancellationException

/**
 * Tries the AI providers in the owner's order. When one hits a limit, a bad key or an outage, the next one
 * takes over. It never switches after a tool that changes something has run, so a call or message
 * cannot be repeated by a second provider.
 */
class FailoverAgent(
    private val store: SettingsStore,
    private val claude: AgentLoop,
    private val openAi: OpenAiAgentLoop
) {
    private val coolUntil = mutableMapOf<Provider, Long>()

    /** Recent average wait for one request to each model, in ms. Turbo mode asks the fastest model first. */
    private val speedMs = mutableMapOf<Provider, Long>()

    /** A model not measured yet is assumed quick, so each one gets tried once and then the real numbers decide. */
    private val untriedGuessMs = 600L

    private fun learn(provider: Provider, avgMs: Long) {
        val old = speedMs[provider]
        speedMs[provider] = if (old == null) avgMs else (old * 6 + avgMs * 4) / 10
    }

    /** A model that timed out or failed is remembered as slow for a while, so Turbo moves on to a quicker one. */
    private fun punish(provider: Provider, ms: Long) {
        learn(provider, ms)
    }

    private val harmless = setOf("search_contact", "read_screen", "wait_for_text", "remember", "recall", "web_search", "weather", "nearby_places", "where_am_i", "task_plan", "show_list", "expense_summary", "phone_status", "expense_report", "udhaar_list", "upcoming_dates", "diary_read", "split_bill", "emi_calculator", "days_until", "pick_one")

    /** Opens the connection to the server early so the first answer does not wait for it. */
    fun warmUp() = openAi.warmUp()

    fun setImages(images: List<String>) {
        openAi.images = images
    }

    /** Providers that are switched on and have a key, in order. */
    fun usable(settings: Settings): List<Provider> =
        settings.orderedProviders().filter {
            it.name !in settings.disabledProviders &&
                (settings.serverMode || store.key(it).isNotBlank())
        }

    suspend fun run(command: String, settings: Settings, foregroundApp: String, onAction: (String) -> Unit): String {
        val all = usable(settings)
        if (all.isEmpty()) return "Add your token in Settings > Server."
        val now = System.currentTimeMillis()
        // Only the Gemini based models can look at pictures.
        val able = if (openAi.images.isEmpty()) all else all.filter { it == Provider.GEMINI || it == Provider.ULTRA }
        if (able.isEmpty()) return "Turn on Mevora Flash or Ultra to read photos and PDFs."
        val ready = able.filter { (coolUntil[it] ?: 0L) <= now }.ifEmpty { able }
        // Turbo: the fastest model first (stable order for ties). Balanced and Deep keep the owner's own order.
        val candidates = if (settings.speedMode == SpeedMode.TURBO) ready.sortedBy { speedMs[it] ?: untriedGuessMs } else ready

        var changedSomething = false
        val track: (String) -> Unit = {
            if (it.substringBefore(":") !in harmless) changedSomething = true
            onAction(it)
        }
        val failures = mutableListOf<String>()
        for (provider in candidates) {
            try {
                val key = store.key(provider)
                val reply = openAi.run(provider.baseUrl!!, key, settings.modelFor(provider), command, settings, foregroundApp, track)
                if (openAi.requests > 0) learn(provider, openAi.waitedMs / openAi.requests)
                onAction("AI: ${provider.label}")
                return reply
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is ApiException && e.status == 429) coolUntil[provider] = System.currentTimeMillis() + 60_000
                else if (e is ApiException) coolUntil[provider] = System.currentTimeMillis() + 15_000
                // A timeout is not an ApiException: mark the model slow so Turbo does not ask it first next time.
                else punish(provider, settings.speedMode.timeoutSec * 1000L)
                if (changedSomething) {
                    throw IllegalStateException(
                        "${provider.label} stopped midway (${e.message?.take(80)}). The task may be incomplete, please check."
                    )
                }
                failures.add("${provider.label}: ${e.message?.take(100) ?: e.javaClass.simpleName}")
            }
        }
        throw IllegalStateException("No model could answer. " + failures.joinToString(" | "))
    }
}
