package com.myassistant.agent

import com.myassistant.control.WebSites
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Year
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import java.util.Locale

/**
 * What the on-phone brain knows by heart, with no internet and no AI call:
 * 1. How the apps and websites the owner uses are built (Spotify, Telegram, WhatsApp, YouTube: app and browser versions),
 *    so questions like "spotify web ka structure batao" are answered at once, and the same text feeds the AI prompt.
 * 2. Calendar arithmetic ("10 din baad kya date hogi", "naye saal mein kitne din", "leap year").
 * 3. What the brain itself can do ("tum browser mein kya kar sakte ho").
 * Pure Kotlin (java.time only), so it can be tested on a computer. Returns null for anything it does not know.
 */
object BrainKnowledge {

    private val appNotes = mapOf(
        "spotify" to "Spotify app: bottom tabs Home, Search, Your Library, Create. Search has a box at the top; results show Top result, Songs, Artists, " +
            "Albums, Playlists. The mini player sits above the tabs (song, artist, Play/Pause); tap it for the full player with Previous, Play/Pause, " +
            "Next, Shuffle, Repeat, a progress bar and the Queue. I start songs by name, press Play when needed, and learn the real title.",
        "telegram" to "Telegram app: a chat list with a search icon at the top and a pencil button for new chats. Each row shows the photo, name, last " +
            "message, time and an unread badge. Inside a chat: the header (name, last seen), messages from old to new, and at the bottom attach, " +
            "the message box and Send (a microphone when empty). I open a chat by username or number, type, ask you, then tap Send.",
        "whatsapp" to "WhatsApp app: tabs Chats, Updates, Communities, Calls. The Chats tab lists people and groups with the last message, time and an unread " +
            "count; filters All, Unread, Favourites, Groups. Inside a chat: header with call buttons, messages (yours on the right), and at the bottom " +
            "emoji, the box \"Message\", attach, camera and Send (a microphone when empty). I open chats by number, type, ask you, then send.",
        "youtube" to "YouTube app: bottom tabs Home, Shorts, Create, Subscriptions, You. Search icon at the top. A result is a video card with thumbnail, " +
            "title, channel, views; Sponsored cards and Shorts are skipped. A video page has the player on top (tap once for Play/Pause, Full screen, " +
            "Captions), then Like, Share, Save, Subscribe, description, comments, Up next. I play the first real result and can skip ads."
    )

    private val siteWords = mapOf(
        "spotify" to "spotify|स्पॉटिफाई|स्पॉटिफ़ाई",
        "telegram" to "telegram|tg|टेलीग्राम",
        "whatsapp" to "whatsapp|whats app|wa|व्हाट्सएप|वाट्सएप",
        "youtube" to "youtube|you tube|yt|यूट्यूब"
    )

    private val webWord = Regex("\\b(web|website|browser|chrome|online|site|player)\\b|ब्राउज़र|वेब")
    private val structureWord = Regex(
        "structure|layout|design|kaise (?:chalta|dikhta|dikhti|bana|kaam karta)|kaisa dikhta|samjhao|samjha do|explain|how (?:does|is)|" +
            "what does .* look like|kya kya hota hai|ka dhancha|ki banawat|padho|padh ke batao"
    )

    /** The structure text for [key] ("spotify" ...), app version or browser version. Null for an unknown name. */
    fun structure(key: String, web: Boolean): String? {
        val k = key.lowercase(Locale.ROOT)
        return if (web) WebSites.byKey(k)?.structure else appNotes[k]
    }

    private fun siteIn(t: String): String? =
        siteWords.entries.firstOrNull { Regex("(?:^|\\s)(?:${it.value})(?:\\s|$)").containsMatchIn(t) }?.key

    private val fmtDate = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH)
    private fun fmt(d: LocalDate) = d.format(fmtDate)

    private val relDay = Regex("^(?:(kal|tomorrow|parso|parson|day after tomorrow|yesterday|beete kal|pichle kal))(?: ki| ka| ke)? (?:date|tarikh|din|day)(?: kya (?:hai|hoga|tha))?(?: batao| bata do)?$")
    private val relDayEn = Regex("^what(?:'s| is) (?:the )?(?:date|day)(?: is it)? (tomorrow|yesterday|the day after tomorrow|day after tomorrow)$")
    private val offsetDay = Regex("^(\\d{1,4}) (?:din|days?) (baad|later|after|pehle|before|ago)(?: ki| ka)?(?: date| tarikh| din)?(?: kya (?:hogi|hoga|hai|thi|tha))?(?: batao)?$")
    private val newYear = Regex("^(?:naye saal|naya saal|new year)(?: mein| me| tak| ko)? (?:kitne din|how many days)(?: bache| baki| hain?| left)?$|^days (?:left )?(?:to|until) new year$")
    private val yearLeft = Regex("^(?:is saal|this year) (?:ke |mein |me )?(?:kitne din|how many days)(?: bache| baki| hain?| left)?$")
    private val leap = Regex("^(?:(\\d{4}) leap year (?:hai|tha|hoga)(?: kya)?|is (\\d{4}) a leap year)$")
    private val weekNo = Regex("^(?:abhi |aaj )?(?:kaun ?sa|konsa|which) (?:week|hafta)(?: hai| chal raha hai)?$|^week number$")
    private val monthNow = Regex("^(?:aaj )?(?:kaun ?sa|konsa|which) (?:mahina|month)(?: hai| chal raha hai)?$")
    private val weekend = Regex("^(?:weekend|chhutti|sunday) (?:kab|kitne din)(?: hai| baad| bache)?$|^days (?:left )?(?:to|until) (?:the )?weekend$")
    private val brainAsk = Regex("^(?:tumhara |tera |your )?(?:brain|dimaag) (?:kitna|kya|status|batao|kaisa)(?: bada| hai| kya kya jaanta)?(?: hai| batao)?$|^(?:tum )?(?:kya kya|what) (?:jaante|jante|know|sites? jaante) (?:ho|hai|do you)?(?: browser mein| browser me)?$|^(?:tum )?(?:browser|web) (?:mein|me) (?:kya kya|what) (?:kar sakte ho|can you do)$|^what sites do you know$")

    /** The answer, or null so the next step (quick tasks, then the AI) handles it. [t] is already cleaned and lower case. */
    fun answer(t: String, today: LocalDate = LocalDate.now()): String? {
        if (t.isEmpty() || t.length > 80) return null
        if (YtCommand.parse(t) != null) return null   // a command, not a question

        // ---- structure of the apps and sites ----
        val site = siteIn(t)
        if (site != null && structureWord.containsMatchIn(t)) {
            val web = webWord.containsMatchIn(t)
            val text = structure(site, web) ?: return null
            val other = if (web) "Say \"$site ka app structure\" for the phone app version." else "Say \"$site web ka structure\" for the browser version."
            return "$text\n$other"
        }
        if (brainAsk.matches(t)) return summary()

        // ---- calendar ----
        relDay.matchEntire(t)?.let { m ->
            val d = today.plusDays(offsetOf(m.groupValues[1]))
            return "${label(m.groupValues[1])} is ${fmt(d)}."
        }
        relDayEn.matchEntire(t)?.let { m ->
            val d = today.plusDays(offsetOf(m.groupValues[1]))
            return "${label(m.groupValues[1])} is ${fmt(d)}."
        }
        offsetDay.matchEntire(t)?.let { m ->
            val n = m.groupValues[1].toLong()
            val past = m.groupValues[2] in setOf("pehle", "before", "ago")
            val d = if (past) today.minusDays(n) else today.plusDays(n)
            return "${if (past) "$n days ago" else "$n days later"} is ${fmt(d)}."
        }
        if (newYear.matches(t)) {
            val next = LocalDate.of(today.year + 1, 1, 1)
            return "${ChronoUnit.DAYS.between(today, next)} days to New Year (1 January ${next.year})."
        }
        if (yearLeft.matches(t)) {
            val end = LocalDate.of(today.year, 12, 31)
            return "${ChronoUnit.DAYS.between(today, end)} days left in ${today.year} after today."
        }
        leap.matchEntire(t)?.let { m ->
            val y = (m.groupValues[1].ifEmpty { m.groupValues[2] }).toInt()
            return if (Year.isLeap(y.toLong())) "Yes, $y is a leap year (366 days)." else "No, $y is not a leap year (365 days)."
        }
        if (weekNo.matches(t)) return "This is week ${today.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)} of ${today.get(IsoFields.WEEK_BASED_YEAR)}."
        if (monthNow.matches(t)) return "It is ${today.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)} ${today.year}."
        if (weekend.matches(t)) {
            val days = (DayOfWeek.SATURDAY.value - today.dayOfWeek.value + 7) % 7
            return when {
                today.dayOfWeek == DayOfWeek.SATURDAY || today.dayOfWeek == DayOfWeek.SUNDAY -> "It is the weekend already."
                else -> "The weekend starts in $days day${if (days == 1) "" else "s"} (Saturday)."
            }
        }
        return null
    }

    private fun offsetOf(word: String): Long = when (word) {
        "yesterday", "beete kal", "pichle kal" -> -1
        "parso", "parson", "day after tomorrow", "the day after tomorrow" -> 2
        else -> 1
    }

    private fun label(word: String): String = when (word) {
        "yesterday", "beete kal", "pichle kal" -> "Yesterday"
        "parso", "parson", "day after tomorrow", "the day after tomorrow" -> "The day after tomorrow"
        else -> "Tomorrow"
    }

    /** What the brain knows, in a few lines, for "brain kitna bada hai" and the help screen. */
    fun summary(): String =
        "I know how ${appNotes.size} apps are built (${appNotes.keys.joinToString()}) and how ${WebSites.all.size} websites look in a browser " +
            "(${WebSites.all.joinToString { it.name }}). I read each screen by its structure: chat, chat list, music player, video player, " +
            "search results, login, pop-up. I play songs on the Spotify app, then Spotify Web, then YouTube if needed; I message on WhatsApp, " +
            "Telegram and Instagram (Telegram Web when the app is missing). Ask \"spotify web ka structure\" or \"telegram app kaise dikhta hai\"."
}
