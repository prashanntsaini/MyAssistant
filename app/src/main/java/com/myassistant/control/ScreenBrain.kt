package com.myassistant.control

import java.util.Locale

/**
 * Reads the STRUCTURE of a screen, not just a flat list of buttons: what kind of screen it is (video player, music player,
 * open chat, chat list, search results, login, pop-up ...), where its parts are (top bar, content, bottom bar), which
 * known controls are on it, who said what in a chat, and what the sensible next step is.
 *
 * Pure Kotlin on a plain [Snap] list (the app converts accessibility nodes to snaps), so it runs without a phone.
 * It works for a normal app and for a website in a browser (pass the page address, or the address-bar text, as [url]).
 */
object ScreenBrain {

    /** One visible element. [index] is the node number the tools use in click / type_text. */
    class Snap(
        val index: Int,
        val text: String = "",
        val desc: String = "",
        val id: String = "",
        val clickable: Boolean = false,
        val editable: Boolean = false,
        val scrollable: Boolean = false,
        val password: Boolean = false,
        val top: Int = 0,
        val bottom: Int = 0,
        val left: Int = 0,
        val right: Int = 0
    ) {
        val label: String get() = (desc.ifBlank { text }).trim()
        val midY: Int get() = (top + bottom) / 2
    }

    enum class Kind {
        VIDEO_PLAYER, MUSIC_PLAYER, CHAT, CHAT_LIST, SEARCH_RESULTS, LOGIN, POPUP, FEED, LIST, FORM, EMPTY, OTHER
    }

    class Reading(
        val app: String,
        val site: String?,
        val kind: Kind,
        val headline: String,
        /** Rows of the screen's parts: "top", "middle", "bottom" -> how many useful elements are there. */
        val regions: Map<String, Int>,
        /** Known controls on the screen: move id -> node number. */
        val controls: Map<String, Int>,
        /** For a chat: the last few messages, oldest first, and who they are from when it can be told. */
        val messages: List<String>,
        val composer: Int?,
        val unread: Int,
        val blockers: List<String>,
        val next: List<String>
    ) {
        fun toMap(): Map<String, Any?> {
            val m = linkedMapOf<String, Any?>()
            m["kind"] = kind.name.lowercase(Locale.ROOT)
            m["headline"] = headline
            if (site != null) m["site"] = site
            m["regions"] = regions
            if (controls.isNotEmpty()) m["controls"] = controls
            if (composer != null) m["composer"] = composer
            if (messages.isNotEmpty()) m["messages"] = messages
            if (unread > 0) m["unread"] = unread
            if (blockers.isNotEmpty()) m["blockers"] = blockers
            if (next.isNotEmpty()) m["next"] = next
            return m
        }
    }

    private fun r(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    private val chatApps = setOf("com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram", "com.instagram.android", "com.snapchat.android")
    private val videoApps = setOf("com.google.android.youtube", "in.startv.hotstar", "com.netflix.mediaclient", "com.amazon.avod.thirdpartyclient")
    private val musicApps = setOf("com.spotify.music", "com.google.android.apps.youtube.music", "com.jio.media.jiobeats", "com.gaana", "in.startv.hotstar.music")

    private val passwordWords = r("password|passcode|\\bpin\\b|otp|one[- ]time|verification code|enter code|पासवर्ड|ओटीपी")
    private val loginWords = r("^(log ?in|sign ?in|sign ?up|continue with .+|use phone number|phone number|लॉग ?इन|साइन ?इन)$|scan (this )?qr|your phone number")
    private val popupWords = r("^(not now|no thanks|maybe later|later|dismiss|got it|allow|deny|don'?t allow|while using the app|only this time|accept|reject|agree|continue in browser|skip|अभी नहीं|बाद में)$")
    private val timeLike = Regex("^(\\d{1,2}:\\d{2}( ?[ap]m)?|yesterday|today|mon|tue|wed|thu|fri|sat|sun|\\d{1,2}/\\d{1,2}(/\\d{2,4})?)$", RegexOption.IGNORE_CASE)
    private val badge = Regex("^\\d{1,3}\\+?$")
    private val messageHint = r("(type a message|write a message|^message$|message\\.\\.\\.|message…|मैसेज|संदेश)")
    private val playerWords = r("^(pause|play|seek|progress|rewind|forward|settings|full ?screen|captions?|subtitles?|mute|unmute|next|previous|shuffle|repeat)")
    private val musicWords = r("^(previous|next|shuffle|repeat|now playing|queue|enable shuffle|play|pause|devices?)")
    private val resultWords = r("^(top result|songs?|artists?|albums?|playlists?|videos?|shorts|channels?|people|results|all|best match)$")

    private fun appName(packageName: String, site: WebSites.Site?): String = when {
        site != null -> site.name
        else -> packageName.substringAfterLast('.')
    }

    /**
     * @param snaps useful elements of the screen in reading order
     * @param screenHeight height of the screen in pixels, to find the top bar and the bottom bar
     * @param knownControls controls AppKnowledge already found (move id -> node number)
     * @param url the page address when a browser is in front, or null
     */
    fun analyze(
        packageName: String,
        snaps: List<Snap>,
        screenHeight: Int,
        knownControls: Map<String, Int> = emptyMap(),
        url: String? = null
    ): Reading {
        val site = if (WebSites.isBrowser(packageName)) WebSites.siteOf(url) else null
        val h = if (screenHeight > 0) screenHeight else (snaps.maxOfOrNull { it.bottom } ?: 1).coerceAtLeast(1)
        val topLine = h * 0.14
        val bottomLine = h * 0.86
        val topS = snaps.filter { it.midY < topLine }
        val bottomS = snaps.filter { it.midY > bottomLine }
        val middle = snaps.filter { it.midY in topLine.toInt()..bottomLine.toInt() }
        val regions = linkedMapOf("top" to topS.size, "middle" to middle.size, "bottom" to bottomS.size)

        val labels = snaps.map { it.label }.filter { it.isNotEmpty() && it.length <= 60 }
        val hasPassword = snaps.any { it.password } || snaps.any { it.editable && passwordWords.containsMatchIn(it.label + " " + it.id) }
        val loginSite = site?.loginWall
        val loginHits = labels.count { loginWords.containsMatchIn(it) || (loginSite != null && loginSite.containsMatchIn(it)) }
        val popupHits = snaps.filter { it.clickable && popupWords.containsMatchIn(it.label) }
        val composer = snaps.firstOrNull { it.editable && !it.password && (messageHint.containsMatchIn(it.label) || messageHint.containsMatchIn(it.id)) }
            ?: snaps.firstOrNull { it.editable && !it.password && it.midY > bottomLine && it.id.contains("entry", true) }
        val playerHits = labels.count { playerWords.containsMatchIn(it) }
        val musicHits = labels.count { musicWords.containsMatchIn(it) }
        val resultHits = labels.count { resultWords.containsMatchIn(it) }
        val times = snaps.count { !it.clickable && timeLike.matches(it.text.trim()) || timeLike.matches(it.desc.trim()) }
        val badges = snaps.filter { badge.matches(it.text.trim()) && it.midY > topLine }
        val isChatApp = packageName in chatApps || site?.key in setOf("telegram", "whatsapp")

        val kind = when {
            snaps.isEmpty() -> Kind.EMPTY
            hasPassword || loginHits >= 2 || (loginHits >= 1 && snaps.size < 14 && popupHits.isEmpty()) -> Kind.LOGIN
            popupHits.size >= 2 && snaps.size <= 18 -> Kind.POPUP
            composer != null && (isChatApp || times >= 2) -> Kind.CHAT
            isChatApp && times >= 3 && badges.size + times >= 4 -> Kind.CHAT_LIST
            (packageName in musicApps || site?.key == "spotify") && musicHits >= 3 && resultHits < 3 -> Kind.MUSIC_PLAYER
            (packageName in videoApps || site?.key == "youtube") && playerHits >= 3 && resultHits < 2 -> Kind.VIDEO_PLAYER
            resultHits >= 2 -> Kind.SEARCH_RESULTS
            snaps.count { it.editable } >= 2 -> Kind.FORM
            snaps.any { it.scrollable } && middle.count { it.clickable } >= 6 -> if (packageName in videoApps || packageName in chatApps) Kind.FEED else Kind.LIST
            popupHits.isNotEmpty() && snaps.size <= 12 -> Kind.POPUP
            else -> Kind.OTHER
        }

        // Who said what: text elements in the middle of a chat that are not buttons, not times, not the composer.
        val messages = if (kind == Kind.CHAT) {
            middle.filter { !it.clickable || it.text.length > 24 }
                .map { it.text.trim().ifEmpty { it.desc.trim() } }
                .filter { it.length >= 2 && !timeLike.matches(it) && !badge.matches(it) }
                .takeLast(6).map { it.take(160) }
        } else emptyList()

        val blockers = mutableListOf<String>()
        val next = mutableListOf<String>()
        when (kind) {
            Kind.LOGIN -> {
                blockers += "Login or code screen: only the owner can do this. Never read or type a password, OTP or Telegram code."
                next += "Tell the owner to log in themselves, then continue."
            }
            Kind.POPUP -> {
                val p = popupHits.firstOrNull { Regex("not now|no thanks|later|dismiss|got it|skip|continue in browser|अभी नहीं|बाद में", RegexOption.IGNORE_CASE).containsMatchIn(it.label) }
                if (p != null) next += "Dismiss the pop-up: click node ${p.index} (\"${p.label.take(30)}\")."
                else next += "A permission or consent pop-up: ask the owner before tapping Allow or Accept."
            }
            Kind.CHAT -> {
                next += "Type in node ${composer?.index}; sending is confirmed by the app. Read messages first if the owner asked what was said."
            }
            Kind.CHAT_LIST -> next += "Open the chat by clicking its row, or use search. Unread rows have a number badge."
            Kind.MUSIC_PLAYER -> next += "Use controls: ${knownControls.keys.filter { it in setOf("play", "pause", "next", "previous", "shuffle") }.joinToString().ifEmpty { "play, next, previous" }}."
            Kind.VIDEO_PLAYER -> next += "Video is on screen. If it is paused use the play control; tap the player once to show hidden controls."
            Kind.SEARCH_RESULTS -> next += "Pick the first real result (not an ad, not Sponsored) and click its play or open control."
            Kind.EMPTY -> blockers += "Nothing is visible yet: the page may still be loading. Wait a moment and read again."
            else -> {}
        }
        if (site != null && kind != Kind.LOGIN && labels.any { site.loginWall.containsMatchIn(it) }) {
            blockers += "${site.name} may need the owner to log in before it works."
        }

        val headline = when (kind) {
            Kind.VIDEO_PLAYER -> "A video player is open."
            Kind.MUSIC_PLAYER -> "A music player is open."
            Kind.CHAT -> "A chat is open" + if (messages.isNotEmpty()) " with ${messages.size} recent messages." else "."
            Kind.CHAT_LIST -> "A chat list" + if (badges.isNotEmpty()) " with ${badges.size} unread." else "."
            Kind.SEARCH_RESULTS -> "Search results."
            Kind.LOGIN -> "A login or code screen."
            Kind.POPUP -> "A pop-up or permission question is covering the screen."
            Kind.FEED -> "A scrolling feed."
            Kind.LIST -> "A scrolling list."
            Kind.FORM -> "A form with ${snaps.count { it.editable }} text fields."
            Kind.EMPTY -> "The screen is empty or still loading."
            Kind.OTHER -> "A normal screen."
        }

        return Reading(
            app = appName(packageName, site), site = site?.key, kind = kind, headline = headline,
            regions = regions, controls = knownControls, messages = messages, composer = composer?.index,
            unread = if (kind == Kind.CHAT_LIST) badges.size else 0, blockers = blockers, next = next
        )
    }
}
