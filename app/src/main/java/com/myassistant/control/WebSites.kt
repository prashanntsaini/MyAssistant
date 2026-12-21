package com.myassistant.control

import java.net.URLEncoder
import java.util.Locale

/**
 * What the assistant knows about websites opened in a phone browser (Chrome, Firefox, Brave, Edge, Samsung Internet...).
 *
 * Inside a browser the accessibility tree has no app view ids, only the page's own labels (aria-label, button text), so the
 * knowledge here is: how to open each site straight to what is wanted (URLs), what the page is made of (structure), and
 * which words the page uses for each control. Pure Kotlin: no Android classes, so it can be tested on a computer.
 *
 * Sites: Spotify Web Player, Telegram Web, YouTube, WhatsApp Web.
 */
object WebSites {
    /** Browsers the assistant recognises. A site is only "in front" when one of these is in front. */
    val browserPackages = setOf(
        "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary", "org.mozilla.firefox",
        "org.mozilla.firefox_beta", "org.mozilla.fenix", "com.brave.browser", "com.microsoft.emmx",
        "com.sec.android.app.sbrowser", "com.opera.browser", "com.opera.mini.native", "com.kiwibrowser.browser",
        "com.duckduckgo.mobile.android", "com.vivaldi.browser", "com.mi.globalbrowser", "com.android.browser"
    )

    fun isBrowser(packageName: String) = packageName in browserPackages

    /** View ids of the address bar in the common browsers (the last part after "id/"). */
    val urlBarIds = setOf(
        "url_bar", "mozac_browser_toolbar_url_view", "url_bar_title", "location_bar_edit_text", "url_field",
        "addressbarEdit", "toolbar_url", "url", "omnibox_text"
    )

    private fun r(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    class Site(
        val key: String,
        val name: String,
        val hosts: List<String>,
        /** One plain paragraph of how the page is built, in the order a person reads it. Sent to the brain. */
        val structure: String,
        /** Words the page uses for each control: move id -> regex on the button label. */
        val labels: Map<String, Regex>,
        /** Labels that mean "the site wants the owner to do something" (log in, enter a code, QR). */
        val loginWall: Regex,
        /** Labels of banners and pop-ups that are safe to dismiss. */
        val dismiss: Regex
    )

    val spotify = Site(
        key = "spotify", name = "Spotify Web Player", hosts = listOf("open.spotify.com", "play.spotify.com", "accounts.spotify.com"),
        structure = "Spotify Web Player (open.spotify.com). Top bar: Home, a search box (\"What do you want to play?\"), Browse, profile. " +
            "Left side: Your Library (playlists, artists, albums). Centre: the page. A search page (/search/<words>) shows a Top result card with a round " +
            "green Play button, then a Songs list (each row: number or cover, title, artist, album, length; the row's Play button shows on hover), then Artists, " +
            "Albums, Playlists. Bottom: the now-playing bar with the song and artist on the left, centre controls Shuffle, Previous, Play/Pause, Next, Repeat " +
            "and a progress bar, right side Queue, Devices, Volume. On a phone browser it may show \"Open in app\" or \"Get the app\": choose \"Continue in browser\" " +
            "or \"Not now\" if shown. Playing needs a logged-in account; a free account plays with ads.",
        labels = mapOf(
            "play" to r("^(play( .{1,80})?)$"),
            "pause" to r("^pause( .{1,80})?$"),
            "next" to r("^(next|skip forward|next track)$"),
            "previous" to r("^(previous|skip back|previous track)$"),
            "shuffle" to r("^(enable )?shuffle$|^disable shuffle$"),
            "search" to r("^(search|what do you want to play\\??)$"),
            "close" to r("^(not now|continue in browser|close|dismiss|no thanks|got it)$")
        ),
        loginWall = r("^(log ?in|sign ?up|continue with (google|facebook|apple)|log in to spotify)$"),
        dismiss = r("^(not now|continue in browser|play in browser|no thanks|close|dismiss|got it|maybe later)$")
    )

    val telegram = Site(
        key = "telegram", name = "Telegram Web", hosts = listOf("web.telegram.org", "t.me", "telegram.org"),
        structure = "Telegram Web (web.telegram.org/k or /a). Left column: a search box and the chat list; each row has a round photo, the name, the last message, " +
            "the time and, when something is unread, a small number badge (muted chats are grey). Right side: the open chat. Its header has the name and " +
            "\"last seen\" or \"online\", then the message bubbles from old (top) to new (bottom) with time and read ticks, then the composer at the bottom: " +
            "attach (paperclip), a text box (\"Message\" or \"Write a message...\"), emoji, and Send (a paper plane that appears once something is typed; a " +
            "microphone while empty). A chat opens directly with web.telegram.org/k/#@username. First visit shows a QR code or a phone-number and code screen: " +
            "only the owner can do that. Telegram codes and passwords are never read or typed by the assistant.",
        labels = mapOf(
            "search" to r("^search$"),
            "close" to r("^(close|cancel|not now|dismiss)$"),
            "more" to r("^(more actions|more|menu)$")
        ),
        loginWall = r("(log in by phone number|log in to telegram|scan from mobile|your phone number|enter code|keep me signed in|next)$"),
        dismiss = r("^(not now|close|dismiss|ok|got it)$")
    )

    val youtube = Site(
        key = "youtube", name = "YouTube (web)", hosts = listOf("www.youtube.com", "m.youtube.com", "youtube.com", "youtu.be", "music.youtube.com"),
        structure = "YouTube in a browser. Search page (/results?search_query=): a list of video cards, each with a thumbnail (with length), the title, channel, " +
            "views and age; the first cards can be Sponsored ads or a Shorts shelf, which are skipped. A watch page (/watch): the video player on top (tap once " +
            "to show Play/Pause, Next, Captions, Settings, Full screen), then the title, Like, Share, Save, the channel with Subscribe, the description, " +
            "comments and Up next. An ad shows \"Skip\" or \"Skip ads\" after a few seconds. Subscribe, Share and comments are not done without the owner.",
        labels = mapOf(
            "play" to r("^(play|play \\(k\\)|play video)$"),
            "pause" to r("^(pause|pause \\(k\\))$"),
            "next" to r("^next( video)?( \\(shift\\+n\\))?$"),
            "fullscreen" to r("^(full ?screen|full screen \\(f\\))$"),
            "skip_ad" to r("^skip( ads?)?$"),
            "mute" to r("^(mute|unmute)( \\(m\\))?$"),
            "captions" to r("^(subtitles?/closed captions?|captions?)( \\(c\\))?$"),
            "like" to r("^like this video( along with .*)?$|^like$"),
            "search" to r("^search$"),
            "close" to r("^(no thanks|not now|dismiss|close)$")
        ),
        loginWall = r("^sign in$"),
        dismiss = r("^(no thanks|not now|dismiss|close|skip trial)$")
    )

    val whatsapp = Site(
        key = "whatsapp", name = "WhatsApp Web", hosts = listOf("web.whatsapp.com", "wa.me", "api.whatsapp.com"),
        structure = "WhatsApp Web (web.whatsapp.com). Left column: a search box, filters (All, Unread, Favourites, Groups) and the chat list with name, last " +
            "message, time and an unread count. Right side: the open chat: header (name, online / last seen, call buttons), the messages (own on the right, " +
            "the other person on the left, with time and tick marks), and at the bottom the composer: emoji, attach (+), the box \"Type a message\", and a Send " +
            "arrow (a microphone while empty). First visit shows a QR code to scan from the phone's WhatsApp: only the owner can do that. " +
            "wa.me/<number>?text= opens a chat with the text typed.",
        labels = mapOf(
            "search" to r("^(search|search or start new chat|search input textbox)$"),
            "close" to r("^(close|dismiss|not now|ok)$")
        ),
        loginWall = r("(scan this qr code|use whatsapp on your computer|link with phone number|log in)"),
        dismiss = r("^(not now|close|dismiss|ok|got it)$")
    )

    val all: List<Site> = listOf(spotify, telegram, youtube, whatsapp)

    fun byKey(key: String?): Site? = all.firstOrNull { it.key == key }

    /** The site for a page address ("https://open.spotify.com/search/x" -> spotify), or null for any other page. */
    fun siteOf(url: String?): Site? {
        if (url.isNullOrBlank()) return null
        val host = hostOf(url) ?: return null
        return all.firstOrNull { s -> s.hosts.any { host == it || host.endsWith(".$it") } }
    }

    /** Host of an address as typed in a browser bar, which often has no "https://" and may be cut ("open.spotify.com/sea..."). */
    fun hostOf(url: String): String? {
        var u = url.trim().lowercase(Locale.ROOT)
        u = u.removePrefix("https://").removePrefix("http://").removePrefix("www.").trimStart('/')
        val host = u.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
        return host.takeIf { it.contains('.') && it.none { c -> c.isWhitespace() } }
    }

    /** Control label for [moveId] on [siteKey], or null. */
    fun label(siteKey: String, moveId: String): Regex? = byKey(siteKey)?.labels?.get(moveId)

    // ---- addresses that open a site straight to the point ----

    private fun enc(s: String) = URLEncoder.encode(s.trim(), "UTF-8").replace("+", "%20")

    fun spotifySearchUrl(query: String) = "https://open.spotify.com/search/${enc(query)}/tracks"

    fun youtubeSearchUrl(query: String) = "https://www.youtube.com/results?search_query=" + URLEncoder.encode(query.trim(), "UTF-8")

    /** Telegram Web chat with a public username (letters, digits, underscore). Null when [user] is not one. */
    fun telegramChatUrl(user: String): String? {
        val u = user.trim().removePrefix("@")
        return if (Regex("[A-Za-z][A-Za-z0-9_]{3,31}").matches(u)) "https://web.telegram.org/k/#@$u" else null
    }

    fun whatsappChatUrl(digits: String, text: String) = "https://wa.me/$digits?text=" + enc(text)

    // ---- safety for pages ----

    private val sensitiveHosts = Regex(
        "(bank|paytm|phonepe|upi|bhim|netbanking|payment|pay\\.|wallet|sbi\\.|hdfc|icici|axis|kotak|razorpay|paypal|stripe|checkout|" +
            "binance|coinbase|wazirx|zerodha|groww|trading|insurance|incometax|uidai|digilocker|login\\.|accounts\\.google|signin|password)"
    )

    /** Banking, payment, tax, ID and account-login pages: the assistant neither reads nor controls them in a browser. */
    fun isSensitiveUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val host = hostOf(url) ?: return false
        if (siteOf(url) != null && !host.startsWith("accounts.")) return false
        return sensitiveHosts.containsMatchIn(host)
    }

    /** One paragraph per known site, for the brain's prompt. */
    fun structureNotes(): String = all.joinToString("\n") { "- ${it.structure}" }
}
