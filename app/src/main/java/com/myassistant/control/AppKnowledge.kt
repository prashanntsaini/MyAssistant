package com.myassistant.control

import android.content.Context
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Built-in knowledge of what the common buttons are called, so "full screen karo" needs no AI call
 * and no screenshot. Matching uses the accessibility tree (view ids, labels), not pixels.
 *
 * Order of trust: (1) what worked last time in this app, (2) known view ids of this app,
 * (3) generic view ids, (4) labels in English and Hindi. App ids can change between app versions;
 * labels are the safety net, and a successful match is remembered for next time.
 */
object AppKnowledge {

    /** One thing a person may ask for: "fullscreen", "like", ... */
    class Move(
        val id: String,
        /** Words in a view id that mean this control (generic, any app). */
        val ids: List<String>,
        /** Matches the visible text or content description. */
        val label: Regex,
        /** If this matches, the node is the opposite control (for example "Exit fullscreen"). */
        val not: Regex? = null,
        /** Controls that hide themselves: tap the video area once to show them, then look again. */
        val wakeControls: Boolean = false
    )

    private fun r(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    val moves: Map<String, Move> = listOf(
        Move("fullscreen", listOf("fullscreen", "full_screen", "maximize", "enter_fullscreen"),
            r("^(enter )?(full ?screen( mode)?|maximi[sz]e|expand)$|फ़?ुल ?स्क्रीन|पूर्ण स्क्रीन"),
            not = r("exit|minimi|collapse|close|बाहर|छोटा"), wakeControls = true),
        Move("exit_fullscreen", listOf("exit_fullscreen", "minimize", "collapse"),
            r("^(exit |leave )?(full ?screen)( mode)?$|exit full ?screen|minimi[sz]e|collapse|छोटा|बाहर"),
            not = r("^(enter|open|go) ?full|^enter"), wakeControls = true),
        Move("like", listOf("like_button", "like_btn", "btn_like", "button_like", "row_feed_button_like", "heart"),
            r("^(like|लाइक|like this video|like reel)\\b"),
            not = r("unlike|dislike|liked|comment|likes$|\\d+ likes?")),
        Move("yt_comment", emptyList(), r("^(view )?comments?\\b|^टिप्पणि"), not = r("add a|reply|like")),
        Move("yt_subscribe", listOf("subscribe_button"), r("^subscribe( to .*)?$|^सदस्यता लें"), not = r("unsubscribe|subscribed")),
        Move("yt_dislike", listOf("dislike_button"), r("^dislike\\b|^नापसंद")),
        Move("yt_share", emptyList(), r("^share( this video)?$|^send post$|^शेयर करें$")),
        Move("yt_save", emptyList(), r("^save( to playlist)?$|^सेव करें$")),
        Move("yt_home", emptyList(), r("^(home|होम)$")),
        Move("yt_subscriptions", emptyList(), r("^(subscriptions|सदस्यताएं)\\b")),
        Move("yt_shorts", emptyList(), r("^shorts$")),
        Move("reels", emptyList(), r("^reels?$")),
        Move("play", listOf("play_pause_button", "play_button", "btn_play", "player_play", "play_pause"),
            r("^(play|resume|चलाएं|चलाओ)$"), not = r("pause|playing|playlist|play next|रोकें")),
        Move("pause", listOf("pause_button", "btn_pause", "player_pause"),
            r("^(pause|रोकें|रोको|पॉज़?)( .{1,60})?$"), not = r("^(un|pause menu|play|resume|चलाएं|चलाओ)")),
        Move("next", listOf("next_button", "btn_next", "skip_next", "player_next"),
            r("^(next|next track|next song|next video|skip next|अगला)( .{1,40})?$"), not = r("^next (page|step|slide|episode list)")),
        Move("previous", listOf("previous_button", "btn_prev", "btn_previous", "skip_previous", "player_prev"),
            r("^(previous|previous track|previous song|prev|पिछला)( .{1,40})?$")),
        Move("shuffle", listOf("shuffle_button", "btn_shuffle", "shuffle"),
            r("^(enable |disable )?shuffle( .{1,30})?$|^शफ़?ल$")),
        Move("skip_ad", listOf("skip_ad", "skip_button", "skip_ads"),
            r("^(skip( ads?)?|विज्ञापन छोड़ें|ऐड छोड़ें)$")),
        Move("mute", listOf("mute", "volume_button", "audio_toggle"),
            r("^(mute|unmute|mute video|sound|आवाज़ बंद|म्यूट)$")),
        Move("captions", listOf("captions", "subtitles", "closed_caption", "cc_button"),
            r("^(captions?|subtitles?|cc|सबटाइटल|कैप्शन)( \\(.*\\))?$")),
        Move("search", listOf("search_button", "menu_item_search", "action_search", "search_icon", "search_bar"),
            r("^(search|find|खोजें|सर्च)$|^search ")),
        Move("close", listOf("close_button", "btn_close", "dismiss", "close_icon"),
            r("^(close|dismiss|not now|no thanks|later|बंद करें|अभी नहीं)$")),
        Move("more", listOf("more_options", "overflow", "menu_more", "more_button"),
            r("^(more options|more|menu|और विकल्प|अधिक)$"))
    ).associateBy { it.id }

    /** Known view ids per app. Best guesses from the apps' public UI; the label match covers anything that moved. */
    private val perApp: Map<String, Map<String, List<String>>> = mapOf(
        "com.google.android.youtube" to mapOf(
            "fullscreen" to listOf("fullscreen_button"),
            "exit_fullscreen" to listOf("fullscreen_button"),
            "like" to listOf("like_button"),
            "skip_ad" to listOf("skip_ad_button", "skip_button"),
            "captions" to listOf("captions"),
            "search" to listOf("menu_item_search", "search_button")
        ),
        "com.spotify.music" to mapOf(
            "play" to listOf("play_pause_button", "button_play_and_pause"),
            "pause" to listOf("play_pause_button", "button_play_and_pause"),
            "next" to listOf("next_button", "button_next"),
            "previous" to listOf("previous_button", "button_previous"),
            "shuffle" to listOf("shuffle_button", "button_shuffle"),
            "search" to listOf("search_tab", "search_field")
        ),
        "org.telegram.messenger" to mapOf(
            "search" to listOf("search_item", "search_button"),
            "close" to listOf("close_button")
        ),
        "com.instagram.android" to mapOf(
            "like" to listOf("row_feed_button_like", "like_button"),
            "mute" to listOf("audio_toggle_button", "mute_button"),
            "search" to listOf("search_tab", "action_bar_search_edit_text")
        ),
        "com.whatsapp" to mapOf(
            "search" to listOf("menuitem_search", "search_button")
        ),
        "com.netflix.mediaclient" to mapOf(
            "skip_ad" to listOf("skip_intro", "skip_button"),
            "fullscreen" to listOf("fullscreen")
        ),
        "in.startv.hotstar" to mapOf("fullscreen" to listOf("fullscreen", "full_screen"))
    )

    /** Spoken words (Hinglish, Hindi, English) that mean each move. Used by FastPath. */
    fun moveFor(text: String): String? = phrases.firstOrNull { it.first.matches(text) }?.second

    private val phrases: List<Pair<Regex, String>> = listOf(
        Regex("^(?:youtube )?shorts(?: (?:kholo|chalao|dikhao|lagao))?$") to "yt_shorts",
        Regex("^reels?(?: (?:kholo|chalao|dikhao))?$") to "reels",
        Regex("^(?:next|agla|agli)(?: (?:short|shorts|reel))(?: (?:dikhao|chalao))?$") to "next_short",
        Regex("^(?:previous|pichla|pichli)(?: (?:short|shorts|reel))(?: (?:dikhao|chalao))?$") to "prev_short",
        Regex("^(?:comments?|कमेंट)(?: (?:kholo|dikhao|खोलो|दिखाओ))?$") to "yt_comment",
        Regex("^(?:channel )?(?:ko )?(?:subscribe|सब्सक्राइब)(?: (?:karo|kro|kar do|करो))?$") to "yt_subscribe",
        Regex("^(?:video )?(?:ko )?dislike(?: (?:karo|kro|kar do))?$") to "yt_dislike",
        Regex("^(?:video )?share(?: (?:karo|kro|kar do))?$") to "yt_share",
        Regex("^(?:video )?save(?: (?:karo|kro|kar do))?$") to "yt_save",
        Regex("^youtube (?:ka |ke |pe |par )?home(?: (?:kholo|dikhao|pe jao|par jao))?$") to "yt_home",
        Regex("^(?:youtube (?:ka |ke |pe |par )?)?subscriptions?(?: (?:kholo|dikhao))?$") to "yt_subscriptions",
        Regex("^(?:exit |leave )full ?screen$|^full ?screen (?:band|hatao|off|se bahar)(?: karo| kar do)?$|^(?:छोटा|मिनिमाइज़?) करो$|^minimi[sz]e(?: karo)?$") to "exit_fullscreen",
        Regex("^(?:(?:ye |yeh |is |isko |ise |video )?(?:full ?screen|फुल स्क्रीन|फ़ुल स्क्रीन)(?: me| mein| में)?(?: karo| kar do| chalao| on karo| करो| कर दो)?|(?:video )?(?:ko )?(?:bada|big) karo)$") to "fullscreen",
        Regex("^(?:(?:ye |yeh |is |isko |ise )?(?:post |video |reel )?(?:ko )?like(?: karo| kar do| करो| कर दो)?|लाइक करो)$") to "like",
        Regex("^(?:ad skip(?: karo| kar do)?|skip (?:the )?ads?|ad hatao|skip karo|विज्ञापन छोड़ो)$") to "skip_ad",
        Regex("^(?:mute|unmute)(?: karo| kar do)?$|^awaz (?:band|on) karo$") to "mute",
        Regex("^(?:captions?|subtitles?|subtitle|cc) (?:on|off|chalu|band)?(?: karo| kar do)?$") to "captions"
    )

    // ---- Matching ----

    class Hit(val node: AccessibilityNodeInfo, val score: Int, val how: String)

    private fun idTail(node: AccessibilityNodeInfo) =
        node.viewIdResourceName?.substringAfterLast('/')?.lowercase().orEmpty()

    private fun labelOf(node: AccessibilityNodeInfo) =
        (node.contentDescription?.toString() ?: node.text?.toString()).orEmpty().trim()

    /**
     * The key knowledge is stored under: the package name for an app, or "web:spotify" / "web:telegram" ... when a browser
     * is in front and the page address belongs to a site the assistant knows (see [WebSites]).
     */
    fun keyFor(packageName: String, url: String?): String {
        if (!WebSites.isBrowser(packageName)) return packageName
        val site = WebSites.siteOf(url) ?: return packageName
        return "web:" + site.key
    }

    /** Scores one node for a move. 0 means no match. [packageName] may also be a "web:<site>" key from [keyFor]. */
    fun score(move: Move, packageName: String, node: AccessibilityNodeInfo, learned: String?): Pair<Int, String> {
        val id = idTail(node)
        val label = labelOf(node)
        if (move.not != null && label.isNotEmpty() && move.not.containsMatchIn(label)) return 0 to ""
        if (packageName.startsWith("web:") && label.isNotEmpty() && label.length <= 90) {
            val rx = WebSites.label(packageName.removePrefix("web:"), move.id)
            if (rx != null && rx.containsMatchIn(label)) return 85 to "site label"
        }
        if (id.isNotEmpty()) {
            if (learned != null && id == learned) return 100 to "learned"
            if (perApp[packageName]?.get(move.id)?.any { id.contains(it) } == true) return 90 to "app id"
            if (move.ids.any { id.contains(it) }) return 70 to "id"
        }
        if (label.isNotEmpty() && label.length <= 40 && move.label.containsMatchIn(label)) return 60 to "label"
        return 0 to ""
    }

    /** The best clickable-looking node for [move] in the given visible nodes, or null. */
    fun find(
        moveId: String, packageName: String, nodes: List<AccessibilityNodeInfo>, learned: String?
    ): Hit? {
        val move = moves[moveId] ?: return null
        var best: Hit? = null
        for (node in nodes) {
            val (s, how) = score(move, packageName, node, learned)
            if (s > 0 && (best == null || s > best.score)) best = Hit(node, s, how)
        }
        return best
    }

    /** For read_screen: which known moves are on this screen and at which node number, so the AI need not guess. */
    fun hints(packageName: String, nodes: List<AccessibilityNodeInfo>): Map<String, Int> {
        val out = linkedMapOf<String, Int>()
        for (move in moves.values) {
            var bestIndex = -1
            var bestScore = 0
            nodes.forEachIndexed { i, node ->
                val s = score(move, packageName, node, null).first
                if (s > bestScore) { bestScore = s; bestIndex = i }
            }
            if (bestIndex >= 0) out[move.id] = bestIndex
        }
        return out
    }

    // ---- Remembering what worked ----

    private fun prefs(context: Context) = context.getSharedPreferences("app_knowledge", Context.MODE_PRIVATE)

    fun learned(context: Context, packageName: String, moveId: String): String? =
        prefs(context).getString("$packageName|$moveId", null)

    fun remember(context: Context, packageName: String, moveId: String, node: AccessibilityNodeInfo) {
        val id = idTail(node)
        if (id.isNotEmpty()) prefs(context).edit().putString("$packageName|$moveId", id).apply()
    }
}
