package com.myassistant.agent

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.myassistant.data.Dictionary
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.random.Random

/**
 * The small helper that lives on the phone. It needs no internet, no key and no download.
 *
 * It does two things:
 * 1. Understands: the dictionary fixes typing and speech mistakes ("batary kitni hai", "krdo", "tomorow"), then short
 *    sentences are matched by meaning, so many ways of asking the same thing reach the same answer.
 * 2. Answers small things by itself, when asked: time, date, day, battery, a coin, a dice, hello, thanks, who are you.
 *
 * Anything it does not know returns null and goes on to the quick tasks and then to the AI model, as before.
 * This is a rule-based helper, not a neural network, so it is instant and uses almost no battery.
 */
class LocalBrain(private val context: Context) {
    private val timeAsk = Regex("^(?:what(?:'s| is)? (?:the )?time(?: is it)?(?: now| right now)?|what time is it(?: now)?|time (?:kya|kitna) (?:hai|hua|ho raha hai)|abhi (?:kya time|kitne baje)(?: hain?| hua)?|kitne baje(?: hain?| hue)?(?: abhi)?|samay kya hai|time batao|time bata do|current time)$")
    private val dateAsk = Regex("^(?:what(?:'s| is)? (?:the )?(?:date|today'?s date)(?: today)?|today'?s date|aaj (?:ki|ka) (?:date|tarikh)(?: kya hai| batao| bata do)?|aaj kya (?:date|tarikh) hai|date kya hai|date batao|tarikh batao)$")
    private val dayAsk = Regex("^(?:what day is (?:it|today)|which day is (?:it|today)|aaj (?:kaun ?sa|konsa|kya) (?:din|day) hai|aaj kaun ?sa din hai|aaj kya din hai|day batao)$")
    private val batteryAsk = Regex("^(?:(?:how much )?battery(?: level| percent(?:age)?| left| remaining)?(?: is left| is there)?|battery (?:kitni|kitna|kitne percent) (?:hai|bachi hai|bacha hai|bachi|bacha)|kitni battery (?:hai|bachi hai|bacha hai|bachi)|battery bachi hai|battery check(?: karo)?|battery batao|battery status)$")
    private val coinAsk = Regex("^(?:flip a coin|toss a coin|coin flip|coin toss|heads or tails|sikka uchalo|sikka uchhalo|toss karo|toss kar do|coin uchalo)$")
    private val diceAsk = Regex("^(?:roll (?:a |the )?dice|dice roll|throw (?:a |the )?dice|dice phenko|dice pheko|pasa phenko|dice daalo|dice kholo)$")
    private val hello = Regex("^(?:hi+|hello+|hey+|hii+|namaste|namaskar|salam|assalamualaikum|good (?:morning|afternoon|evening|night)|suprabhat|shubh (?:prabhat|ratri))(?: there)?(?: (?:mevora|jarvis|assistant))?$")
    private val thanks = Regex("^(?:thanks?|thank you(?: so much| very much)?|thanks a lot|shukriya|dhanyavaad|dhanyawad|bahut shukriya|thank u|thx|tysm)(?: (?:mevora|jarvis))?$")
    private val whoAsk = Regex("^(?:who are you|what is your name|what'?s your name|tum kaun ho|aap kaun hain?|tumhara naam kya hai|aapka naam kya hai|tera naam kya hai|apna naam batao|introduce yourself)$")
    private val howAsk = Regex("^(?:how are you(?: doing)?|how do you do|kaise ho|kaisi ho|kaise hain aap|kya haal hai|kya hal hai|aap kaise hain|tum kaise ho)$")
    private val bye = Regex("^(?:bye+|goodbye|good bye|see you|see you later|alvida|chalo bye|tata|ok bye|okay bye|phir milte hain)$")

    private fun clean(raw: String): String {
        // Dictionary first: fixes the way people mistype and the microphone mishears, then plain lower case.
        val fixed = Dictionary.fix(raw)
        return fixed.lowercase(Locale.ROOT).trim().trimEnd('.', '!', '?', ',', '।').replace(Regex("\\s+"), " ")
    }

    /** The reply when this device can answer by itself, or null so the next step handles it. */
    fun answer(raw: String, assistantName: String = "Mevora"): String? {
        val t = clean(raw)
        if (t.isEmpty() || t.length > 60) return null
        val now = LocalDateTime.now()
        return when {
            timeAsk.matches(t) -> "It is ${now.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))}."
            dateAsk.matches(t) -> "Today is ${now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH))}."
            dayAsk.matches(t) -> "Today is ${now.format(DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH))}."
            batteryAsk.matches(t) -> battery()
            coinAsk.matches(t) -> if (Random.nextBoolean()) "Heads." else "Tails."
            diceAsk.matches(t) -> "You rolled a ${Random.nextInt(1, 7)}."
            hello.matches(t) -> "Hi! What can I do for you?"
            thanks.matches(t) -> "You are welcome!"
            whoAsk.matches(t) -> "I am $assistantName, your assistant on this phone."
            howAsk.matches(t) -> "I am good, thank you. What can I do for you?"
            bye.matches(t) -> "Bye! Call me any time."
            else -> null
        }
    }

    private fun battery(): String {
        val status = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return "I could not read the battery."
        val level = status.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = status.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level < 0 || scale <= 0) return "I could not read the battery."
        val percent = level * 100 / scale
        val state = status.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = state == BatteryManager.BATTERY_STATUS_CHARGING || state == BatteryManager.BATTERY_STATUS_FULL
        return "Battery is at $percent percent" + if (charging) " and charging." else "."
    }
}
