package com.myassistant.control

import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import com.myassistant.actions.ActionResult
import com.myassistant.actions.PLAY_STORE
import com.myassistant.actions.PhoneActions
import com.myassistant.agent.Confirmer
import com.myassistant.data.ActionSpeed
import com.myassistant.data.Settings
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import kotlin.random.Random

private const val MAX_NODES = 90
private const val NOT_ENABLED =
    "Screen control is off. The owner must enable the assistant under Accessibility (Permissions wizard)."

class UiController(
    private val context: Context,
    private val phone: PhoneActions,
    private val caps: ActionCaps,
    private val confirmer: Confirmer
) {
    private var settings = Settings()
    private var nodes = listOf<AccessibilityNodeInfo>()
    private var snapshotPackage = ""
    private var socialActionDone = false

    /** True once screen content has been sent to the model in this command. */
    var screenWasRead = false
        private set

    /** Name of the app the owner asked to install. While set, the Play Store (and only then) may be controlled. */
    var installTarget: String? = null
        private set

    fun newCommand(current: Settings) {
        settings = current
        nodes = emptyList()
        socialActionDone = false
        screenWasRead = false
        installTarget = null
    }

    fun beginInstall(appName: String) {
        installTarget = appName
    }

    /** True when the Accessibility service is running. */
    val screenControlOn: Boolean get() = service != null

    /** Text from outside (notifications, calendar) reached the model, so links need the owner's OK like after a screen read. */
    fun markExternalContent() {
        screenWasRead = true
    }

    private val service get() = AssistantAccessibilityService.instance

    fun foregroundApp(): String = service?.lastPackage?.takeIf { it.isNotEmpty() }?.let { label(it) }.orEmpty()

    private fun label(packageName: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault(packageName)

    private fun blockedApp(packageName: String): String? = when {
        UiPolicy.neverAllowed(packageName, context.packageName) ->
            "Screen control is never allowed in ${label(packageName)}."
        packageName == PLAY_STORE && installTarget != null -> null
        settings.controlAll && !com.myassistant.device.SensitiveApps.blockedForControlAll(packageName) -> null
        packageName !in settings.allowedApps ->
            "Screen control is not allowed in ${label(packageName)}. The owner can allow it in Settings."
        else -> null
    }

    /** Native app of each website the assistant knows. Allowing the app also allows its website in a browser. */
    private val nativeOfSite = mapOf(
        "spotify" to "com.spotify.music", "telegram" to "org.telegram.messenger",
        "youtube" to "com.google.android.youtube", "whatsapp" to "com.whatsapp"
    )

    /**
     * Why screen control is refused in [packageName], or null. In a browser the page decides: banking, payment, tax, ID and
     * account-login pages are never controlled; Spotify, Telegram, YouTube and WhatsApp on the web follow the same switch as
     * their apps (or the browser's own switch); any other page follows the browser's switch.
     * [urlHint] is the address about to be opened, when the page is not in front yet.
     */
    private fun blocked(packageName: String, urlHint: String? = null): String? {
        if (!WebSites.isBrowser(packageName)) return blockedApp(packageName)
        val url = urlHint ?: root()?.takeIf { it.packageName?.toString() == packageName }?.let { urlOf(it) }
        if (WebSites.isSensitiveUrl(url)) {
            return "This page looks like banking, payment, tax or an account login. It is never read or controlled."
        }
        val site = WebSites.siteOf(url)
        if (site != null && !UiPolicy.neverAllowed(packageName, context.packageName)) {
            val ok = settings.controlAll || packageName in settings.allowedApps || nativeOfSite[site.key] in settings.allowedApps
            return if (ok) null else "Screen control is not allowed for ${site.name}. The owner can allow ${label(nativeOfSite[site.key] ?: packageName)} or ${label(packageName)} in Settings."
        }
        return blockedApp(packageName)
    }

    /** The page address shown in a browser's address bar, or null when it cannot be read. */
    private fun urlOf(top: AccessibilityNodeInfo): String? {
        var found: String? = null
        walk(top) { n ->
            if (found == null && n.viewIdResourceName?.substringAfterLast('/') in WebSites.urlBarIds) {
                found = n.text?.toString()?.takeIf { it.isNotBlank() }
            }
        }
        return found
    }

    /** The phone's default browser (or the first known one that is installed), or null. */
    fun browserPackage(): String? {
        val pm = context.packageManager
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
        val default = runCatching { pm.resolveActivity(probe, 0)?.activityInfo?.packageName }.getOrNull()
        if (default != null && WebSites.isBrowser(default)) return default
        return WebSites.browserPackages.firstOrNull { runCatching { pm.getPackageInfo(it, 0) }.isSuccess }
    }

    private fun root(): AccessibilityNodeInfo? = service?.rootInActiveWindow

    private fun walk(node: AccessibilityNodeInfo, visit: (AccessibilityNodeInfo) -> Unit) {
        visit(node)
        for (i in 0 until node.childCount) node.getChild(i)?.let { walk(it, visit) }
    }

    private fun visibleNodes(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> =
        mutableListOf<AccessibilityNodeInfo>().also { list -> walk(root) { if (it.isVisibleToUser) list.add(it) } }

    fun readScreen(): ActionResult {
        if (service == null) return ActionResult(false, NOT_ENABLED)
        val root = root() ?: return ActionResult(false, "The screen cannot be read right now.")
        val packageName = root.packageName?.toString().orEmpty()
        nodes = emptyList()
        blocked(packageName)?.let { return ActionResult(false, it) }
        service?.showOverlay("Mevora is using the phone: ${label(packageName)}")
        val useful = visibleNodes(root).filter {
            !it.text.isNullOrBlank() || !it.contentDescription.isNullOrBlank() || it.isClickable || it.isEditable || it.isScrollable
        }.take(MAX_NODES)
        nodes = useful
        marks = useful.map { mark(it) }
        snapshotPackage = packageName
        screenWasRead = true
        val array = JSONArray()
        useful.forEachIndexed { index, node ->
            val bounds = Rect().also { node.getBoundsInScreen(it) }
            val flags = listOfNotNull(
                "click".takeIf { node.isClickable },
                "edit".takeIf { node.isEditable },
                "scroll".takeIf { node.isScrollable },
                "password".takeIf { node.isPassword }
            )
            val item = JSONObject().put("i", index)
            if (!node.isPassword) node.text?.let { item.put("text", UiPolicy.redact(it.toString()).take(120)) }
            node.contentDescription?.let { item.put("desc", UiPolicy.redact(it.toString()).take(120)) }
            node.viewIdResourceName?.let { item.put("id", it.substringAfterLast('/')) }
            if (flags.isNotEmpty()) item.put("can", flags.joinToString(","))
            item.put("at", "${bounds.centerX()},${bounds.centerY()}")
            array.put(item)
        }
        val url = if (WebSites.isBrowser(packageName)) urlOf(root) else null
        val key = AppKnowledge.keyFor(packageName, url)
        val out = JSONObject().put("app", WebSites.siteOf(url)?.takeIf { key.startsWith("web:") }?.name ?: label(packageName)).put("nodes", array)
        // Controls the assistant already knows for this app, by node number: tap these, do not guess.
        val known = AppKnowledge.hints(key, useful)
        if (known.isNotEmpty()) out.put("known", JSONObject(known as Map<*, *>))
        // The structure of the screen: what kind of screen, its parts, the chat so far, and the sensible next step.
        runCatching {
            val snaps = useful.mapIndexed { i, n ->
                val b = Rect().also { n.getBoundsInScreen(it) }
                ScreenBrain.Snap(
                    index = i,
                    text = if (n.isPassword) "" else UiPolicy.redact(n.text?.toString().orEmpty()).take(160),
                    desc = UiPolicy.redact(n.contentDescription?.toString().orEmpty()).take(160),
                    id = n.viewIdResourceName?.substringAfterLast('/').orEmpty(),
                    clickable = n.isClickable, editable = n.isEditable, scrollable = n.isScrollable, password = n.isPassword,
                    top = b.top, bottom = b.bottom, left = b.left, right = b.right
                )
            }
            val reading = ScreenBrain.analyze(packageName, snaps, context.resources.displayMetrics.heightPixels, known, url)
            out.put("screen", JSONObject(reading.toMap()))
        }
        return ActionResult(true, out.toString())
    }

    /** Checks that node [index] still belongs to an allowed app in front. */
    private fun target(index: Int): Pair<AccessibilityNodeInfo?, ActionResult?> {
        if (service == null) return null to ActionResult(false, NOT_ENABLED)
        val node = nodes.getOrNull(index) ?: return null to ActionResult(false, "No such node. Call read_screen again.")
        val current = root()?.packageName?.toString().orEmpty()
        if (current != snapshotPackage || !node.refresh()) {
            return null to ActionResult(false, "The screen changed. Call read_screen again.")
        }
        // Lists reuse their rows: the same node can now show something else, so never tap on an old reading.
        if (marks.getOrNull(index) != mark(node)) {
            return null to ActionResult(false, "That item changed. Call read_screen again, or use tap_text.")
        }
        blocked(current)?.let { return null to ActionResult(false, it) }
        return node to null
    }

    /** What each node showed when it was read, to confirm it is still the same control before touching it. */
    private var marks = emptyList<String>()

    /** Makes [node] the one node [click] will use. Keeps nodes, marks and package together so [target] accepts it. */
    private fun select(node: AccessibilityNodeInfo, packageName: String) {
        nodes = listOf(node)
        marks = listOf(mark(node))
        snapshotPackage = packageName
    }

    private fun mark(n: AccessibilityNodeInfo) =
        "${n.viewIdResourceName}|${n.className}|${if (n.isEditable) "" else n.text}|${n.contentDescription}"

    /** A fingerprint of what is on screen. It stays on the phone and only tells whether something changed. */
    private fun signature(): Int {
        val top = root() ?: return 0
        var hash = top.packageName?.toString().hashCode()
        val r = Rect()
        visibleNodes(top).forEach {
            it.getBoundsInScreen(r)
            hash = 31 * hash + "${it.text}|${it.contentDescription}|${it.isChecked}|${it.isSelected}|${r.left},${r.top}".hashCode()
        }
        return hash
    }

    /** Returns as soon as the screen has changed and stopped moving. False when nothing visibly changed.
     *  The waits scale with Settings > Action speed, so the Rapid lane does not sit out the full human-paced window. */
    private suspend fun settle(before: Int): Boolean {
        val f = settings.actionSpeed.factor.coerceIn(0.4f, 1.5f)
        val maxMs = (700 * f).toLong()
        val quietMs = (450 * f).toLong()
        val poll = if (rapid) 20L else 50L
        val start = SystemClock.uptimeMillis()
        var last = before
        var changed = false
        while (SystemClock.uptimeMillis() - start < maxMs) {
            delay(poll)
            val now = signature()
            if (now != before) changed = true
            if (changed && now == last) return true
            if (!changed && SystemClock.uptimeMillis() - start >= quietMs) return false
            last = now
        }
        return changed
    }

    /** Taps the one control showing exactly this text or description. Several matches: taps nothing and lists them. */
    suspend fun tapText(wanted: String): ActionResult {
        if (service == null) return ActionResult(false, NOT_ENABLED)
        val text = wanted.trim()
        if (text.isEmpty()) return ActionResult(false, "Missing argument: text")
        val top = root() ?: return ActionResult(false, "The screen cannot be read right now.")
        val packageName = top.packageName?.toString().orEmpty()
        blocked(packageName)?.let { return ActionResult(false, it) }
        val all = visibleNodes(top)
        fun matches(exact: Boolean) = all.filter { n ->
            listOfNotNull(n.text?.toString(), n.contentDescription?.toString()).any {
                if (exact) it.trim().equals(text, ignoreCase = true) else it.contains(text, ignoreCase = true)
            }
        }.distinctBy { n -> Rect().also { (clickableAncestor(n, false) ?: n).getBoundsInScreen(it) } }
        val found = matches(true).ifEmpty { matches(false) }
        if (found.isEmpty()) return ActionResult(false, "'$text' is not on the screen. Call read_screen or scroll.")
        if (found.size > 1) {
            return ActionResult(false, "${found.size} controls match '$text', so nothing was tapped. Call read_screen and click the right node.")
        }
        nodes = found
        marks = found.map { mark(it) }
        snapshotPackage = packageName
        return click(0, long = false)
    }

    private fun labels(node: AccessibilityNodeInfo): List<String> {
        val result = mutableListOf<String>()
        walk(node) { child ->
            if (result.size < 6) {
                child.text?.let { result.add(it.toString()) }
                child.contentDescription?.let { result.add(it.toString()) }
            }
        }
        return result
    }

    private fun clickableAncestor(node: AccessibilityNodeInfo, long: Boolean): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        repeat(5) {
            val c = current ?: return null
            if (if (long) c.isLongClickable else c.isClickable) return c
            current = c.parent
        }
        return null
    }

    /** Cap and one-per-command checks, then the owner's confirmation. Null means go ahead. */
    private suspend fun gate(
        packageName: String, risk: UiPolicy.Risk, hindi: String, english: String, ask: Boolean = true
    ): ActionResult? {
        if (risk == UiPolicy.Risk.NONE) return null
        val counted = packageName in UiPolicy.socialApps && (risk == UiPolicy.Risk.SEND || risk == UiPolicy.Risk.FOLLOW)
        if (counted) {
            if (socialActionDone) {
                return ActionResult(false, "Only one message or follow per command. Bulk actions are not allowed.")
            }
            val cap = if (risk == UiPolicy.Risk.SEND) settings.dmCap else settings.followCap
            if (caps.used(packageName, risk) >= cap) {
                return ActionResult(false, "Daily limit of $cap reached for ${label(packageName)}. Warn the owner and stop.")
            }
        }
        if (ask) {
            if (!confirmer.confirm(hindi, english)) {
                return ActionResult(false, "The owner did not confirm. Do not retry.")
            }
            service?.showOverlay("Mevora is using the phone: ${label(packageName)}")
            // The stop chip must not become the window we are about to tap.
            pause(280)
        }
        return null
    }

    private fun record(packageName: String, risk: UiPolicy.Risk) {
        if (packageName in UiPolicy.socialApps && (risk == UiPolicy.Risk.SEND || risk == UiPolicy.Risk.FOLLOW)) {
            socialActionDone = true
            caps.add(packageName, risk)
        }
    }

    /** Waits, scaled by Settings > Action speed. */
    private suspend fun pause(ms: Long) = delay((ms * settings.actionSpeed.factor).toLong())

    /** Rapid lane (Settings > Screen control > Action speed): no human-like waits, the screen is checked every 40 ms. */
    private val rapid get() = settings.actionSpeed == ActionSpeed.RAPID

    private suspend fun humanDelay(packageName: String) {
        if (rapid) return
        if (packageName in UiPolicy.socialApps) delay(Random.nextLong(1500, 6000))
    }

    private suspend fun afterAction(done: String, before: Int): ActionResult {
        val note = if (settle(before)) "" else " Nothing visibly changed, so do not assume it worked; check the screen."
        val screen = readScreen()
        return ActionResult(true, "$done$note Screen now: ${screen.message}")
    }

    suspend fun click(index: Int, long: Boolean, quick: Boolean = false): ActionResult {
        val (node, problem) = target(index)
        if (node == null) return problem!!
        val packageName = snapshotPackage
        val clickable = clickableAncestor(node, long)
        val labels = labels(node) + clickable?.let { labels(it) }.orEmpty()
        val viewId = listOfNotNull(node.viewIdResourceName, clickable?.viewIdResourceName).joinToString("_") { it.substringAfterLast('/') }
        var risk = UiPolicy.classify(labels, viewId)
        // An unlabelled button in a social app could be anything, so ask.
        if (risk == UiPolicy.Risk.NONE && packageName in UiPolicy.socialApps && labels.isEmpty() && viewId.isEmpty()) {
            risk = UiPolicy.Risk.OTHER
        }
        val name = labels.firstOrNull()?.take(60) ?: viewId.ifEmpty { "unnamed button" }
        val typed = typedText()
        val extra = if (risk == UiPolicy.Risk.SEND && typed.isNotEmpty()) " Message: $typed" else ""
        val installing = packageName == PLAY_STORE && installTarget != null
        // A price on the button means money. That is never done by the assistant.
        if (installing && labels.any { UiPolicy.looksLikePrice(it) }) {
            return ActionResult(false, "This button shows a price, so it would buy something. The assistant never buys. " +
                "Do not tap it; tell the owner the app is paid.")
        }
        val wantedHindi = if (installing) " आपने माँगा: $installTarget। स्क्रीन पर नाम देख लो।" else ""
        val wantedEnglish = if (installing) " You asked for: $installTarget. Check the name on screen." else ""
        gate(
            packageName, risk,
            "${label(packageName)} में '$name' दबाऊँ?$extra$wantedHindi",
            "Tap '$name' in ${label(packageName)}?$extra$wantedEnglish"
        )?.let { return it }
        humanDelay(packageName)
        // Re-check: the screen may have moved while we waited.
        val (again, changed) = target(index)
        if (again == null) return changed!!
        if (risk == UiPolicy.Risk.SEND && typedText() != typed) {
            return ActionResult(false, "The message box changed after confirmation. Nothing was sent.")
        }
        val action = if (long) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK
        run {
            val r = Rect().also { again.getBoundsInScreen(it) }
            service?.showTapRing(r.exactCenterX(), r.exactCenterY())
        }
        val before = signature()
        var ok = clickableAncestor(again, long)?.performAction(action) == true
        if (!ok) {
            val b = Rect().also { again.getBoundsInScreen(it) }
            val path = Path().apply { moveTo(b.exactCenterX(), b.exactCenterY()) }
            ok = service?.gesture(path, if (long) 800 else 60) == true
        }
        if (!ok) return ActionResult(false, "The tap did not work.")
        record(packageName, risk)
        if (quick) {
            return ActionResult(true, if (settle(before)) "Tapped." else "Tapped, but nothing visibly changed.")
        }
        return afterAction("Tapped.", before)
    }

    private fun typedText(): String {
        val root = root() ?: return ""
        val box = visibleNodes(root).firstOrNull { it.isEditable && !it.isPassword } ?: return ""
        return if (box.isShowingHintText) "" else box.text?.toString().orEmpty()
    }

    private fun setText(node: AccessibilityNodeInfo, text: String): Boolean {
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun isSecret(node: AccessibilityNodeInfo) = node.isPassword ||
        UiPolicy.isSecretField("${node.hintText ?: ""} ${node.contentDescription ?: ""}", node.viewIdResourceName.orEmpty())

    /**
     * Sets the text and checks that it really landed. Some apps redraw their box and drop the first attempt, which showed up as
     * missing or wrong words. Tries up to three times, focusing the box between tries.
     */
    private suspend fun writeText(node: AccessibilityNodeInfo, text: String): Boolean {
        val want = text.trim()
        repeat(3) { attempt ->
            if (attempt > 0) {
                node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                delay(if (rapid) 30 else 80)
            }
            if (setText(node, text)) {
                if (!node.refresh()) return true
                val now = node.text?.toString().orEmpty().trim()
                if (now == want || now.contains(want)) return true
            }
        }
        return false
    }

    suspend fun typeText(index: Int, text: String): ActionResult {
        val (node, problem) = target(index)
        if (node == null) return problem!!
        if (!node.isEditable) return ActionResult(false, "That element does not accept text.")
        if (isSecret(node)) return ActionResult(false, "The assistant never types passwords, PINs or OTPs.")
        humanDelay(snapshotPackage)
        val before = signature()
        return if (writeText(node, text)) afterAction("Typed.", before) else ActionResult(false, "The text did not stay in the box. Call read_screen and try again.")
    }

    /** Presses the keyboard's enter or send key on a text box. */
    suspend fun pressEnter(index: Int): ActionResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return ActionResult(false, "press_enter needs Android 11.")
        val (node, problem) = target(index)
        if (node == null) return problem!!
        if (isSecret(node)) return ActionResult(false, "The assistant never submits passwords, PINs or OTPs.")
        val packageName = snapshotPackage
        val search = "${node.hintText ?: ""} ${node.viewIdResourceName ?: ""}".contains("search", ignoreCase = true)
        val risk = when {
            search -> UiPolicy.Risk.NONE
            packageName in UiPolicy.socialApps -> UiPolicy.Risk.SEND
            else -> UiPolicy.Risk.OTHER
        }
        val typed = node.text?.toString().orEmpty()
        gate(packageName, risk, "${label(packageName)} में यह भेजूँ: $typed", "Submit in ${label(packageName)}: $typed")
            ?.let { return it }
        humanDelay(packageName)
        val (again, changed) = target(index)
        if (again == null) return changed!!
        if (again.text?.toString().orEmpty() != typed) return ActionResult(false, "The text changed. Nothing was sent.")
        val before = signature()
        if (!again.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) {
            return ActionResult(false, "Enter did not work here.")
        }
        record(packageName, risk)
        return afterAction("Pressed enter.", before)
    }

    /** Swipes inside the middle of the screen, so the notification shade is never pulled down. */
    /** A long, smooth scroll of the screen. "down" means further down the page. */
    suspend fun smoothScroll(direction: String, times: Int): ActionResult {
        val s = service ?: return ActionResult(false, NOT_ENABLED)
        val w = context.resources.displayMetrics.widthPixels.toFloat()
        val h = context.resources.displayMetrics.heightPixels.toFloat()
        val down = direction != "up"
        repeat(times.coerceIn(1, 10)) {
            val packageName = root()?.packageName?.toString().orEmpty()
            blocked(packageName)?.let { return ActionResult(false, it) }
            val path = Path()
            path.moveTo(w / 2, h * if (down) 0.78f else 0.25f)
            path.lineTo(w / 2, h * if (down) 0.25f else 0.78f)
            if (!s.gesture(path, 450)) return ActionResult(false, "Scroll failed.")
            pause(700)
        }
        return ActionResult(true, "Scrolled $direction.")
    }

    /**
     * Does a well-known thing ("fullscreen", "like", "skip_ad"...) using what the assistant knows about the app in front.
     * No screen listing and no AI call: it finds the control by view id or label and taps it. The usual safety checks
     * (allowed apps, confirmations for send/pay/follow) still apply because the tap goes through [click].
     */
    suspend fun appAction(moveId: String): ActionResult {
        if (service == null) return ActionResult(false, NOT_ENABLED)
        val swipe = moveId.lowercase().trim()
        if (swipe == "next_short" || swipe == "prev_short") {
            val screen = root() ?: return ActionResult(false, "The screen cannot be read right now.")
            val shorts = Regex("(?i)reel|clips_|remix")
            if (visibleNodes(screen).none { shorts.containsMatchIn("${it.viewIdResourceName} ${it.contentDescription}") })
                return ActionResult(false, "Shorts or Reels is not open, so I did not swipe.")
            val m = context.resources.displayMetrics
            val x = m.widthPixels / 2f
            val low = m.heightPixels * 0.75f
            val high = m.heightPixels * 0.25f
            service?.gesture(Path().apply {
                moveTo(x, if (swipe == "next_short") low else high)
                lineTo(x, if (swipe == "next_short") high else low)
            }, 250)
            return ActionResult(true, "Swiped.")
        }
        val move = AppKnowledge.moves[moveId.lowercase().trim()]
            ?: return ActionResult(false, "Unknown action '$moveId'. Known: ${AppKnowledge.moves.keys.joinToString()}.")
        var top = root() ?: return ActionResult(false, "The screen cannot be read right now.")
        val packageName = top.packageName?.toString().orEmpty()
        blocked(packageName)?.let { return ActionResult(false, it) }
        service?.showOverlay("Mevora is using the phone: ${label(packageName)}")
        val key = AppKnowledge.keyFor(packageName, if (WebSites.isBrowser(packageName)) urlOf(top) else null)
        val learned = AppKnowledge.learned(context, key, move.id)
        var hit = AppKnowledge.find(move.id, key, visibleNodes(top), learned)
        if (hit == null && move.wakeControls) {
            // Video controls hide themselves. One tap on the player shows them, then look again.
            val w = context.resources.displayMetrics.widthPixels.toFloat()
            val h = context.resources.displayMetrics.heightPixels.toFloat()
            val y = if (w > h) h / 2 else h * 0.25f
            service?.gesture(Path().apply { moveTo(w / 2, y) }, 50)
            pause(450)
            top = root() ?: return ActionResult(false, "The screen cannot be read right now.")
            if (top.packageName?.toString().orEmpty() != packageName) return ActionResult(false, "The app changed. Try again.")
            hit = AppKnowledge.find(move.id, key, visibleNodes(top), learned)
        }
        if (hit == null) {
            return ActionResult(false, "No '${move.id}' control found in ${label(packageName)}. Use read_screen and click the right node.")
        }
        select(hit.node, packageName)
        val result = click(0, long = false, quick = true)
        if (result.ok) AppKnowledge.remember(context, key, move.id, hit.node)
        return result
    }

    // ------------------------------------------------------------------ YouTube: pick the right video

    private class YtCard(val node: AccessibilityNodeInfo, val desc: String, val rect: Rect, val index: Int)

    /** Words that say nothing about WHICH video it is. */
    private val ytNoise = setOf(
        "song", "songs", "video", "videos", "full", "official", "lyrics", "lyrical", "audio", "hd", "new", "latest", "gaana",
        "gana", "ka", "ki", "ke", "ko", "the", "of", "by", "play", "youtube", "on", "par", "pe", "wala", "wali", "mp3", "version"
    )

    /** Versions a person rarely means unless they say so. */
    private val ytSideVersions = setOf("remix", "reaction", "cover", "slowed", "reverb", "karaoke", "status", "shorts", "mashup", "parody", "tutorial")

    private fun ytWords(text: String): List<String> =
        text.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim().split(' ').filter { it.length >= 2 }

    private fun ytWanted(query: String): List<String> {
        val all = ytWords(query)
        return all.filter { it !in ytNoise }.ifEmpty { all }
    }

    /** How many of the wanted words the card's title/channel text contains (small spelling endings are allowed). */
    private fun ytMatches(wanted: List<String>, desc: String): Int {
        val have = ytWords(desc)
        return wanted.count { w -> have.any { it == w || (w.length >= 4 && (it.startsWith(w) || w.startsWith(it) && it.length >= 4)) } }
    }

    private val ytAdWords = Regex("(?i)\\b(sponsored|promoted)\\b|(^|\\s)ad\\s*[·•:|-]|^ad$|^ad\\s|विज्ञापन|visit advertiser|\\bshorts?\\b")

    /** True when this result card, or the row around it, is an ad or a Short. */
    private fun ytIsAd(node: AccessibilityNodeInfo, desc: String): Boolean {
        if (ytAdWords.containsMatchIn(desc)) return true
        var parent = node.parent
        val own = Rect().also { node.getBoundsInScreen(it) }
        repeat(3) {
            val p = parent ?: return false
            val r = Rect().also { p.getBoundsInScreen(it) }
            // Stop once the parent is more than one card tall: it holds other results too.
            if (r.height() > own.height() * 1.8f + 40) return false
            var hit = false
            walk(p) { n ->
                if (!hit && n !== node) {
                    val t = "${n.text ?: ""} ${n.contentDescription ?: ""}"
                    if (t.length < 80 && ytAdWords.containsMatchIn(t.trim())) hit = true
                }
            }
            if (hit) return true
            parent = p.parent
        }
        return false
    }

    private fun ytCards(top: AccessibilityNodeInfo): List<YtCard> {
        val h = context.resources.displayMetrics.heightPixels
        val playLabel = Regex("(?i)(play video|वीडियो चलाएं|वीडियो चलाएँ)")
        val out = mutableListOf<YtCard>()
        for (node in visibleNodes(top)) {
            val d = node.contentDescription?.toString().orEmpty()
            if (d.isEmpty() || !playLabel.containsMatchIn(d)) continue
            val r = Rect().also { node.getBoundsInScreen(it) }
            // Fully on screen, below the search bar, and not hidden under the mini player at the bottom.
            if (r.height() < 40 || r.top < h * 0.10f || r.bottom > h * 0.97f) continue
            if (ytIsAd(node, d)) continue
            out.add(YtCard(node, d, r, 0))
        }
        out.sortBy { it.rect.top }
        return out.mapIndexed { i, c -> YtCard(c.node, c.desc, c.rect, i) }
    }

    private suspend fun ytScroll(forward: Boolean, pkg: String): Boolean {
        val top = root() ?: return false
        val before = signature()
        val box = visibleNodes(top).filter { it.isScrollable }
            .maxByOrNull { n -> Rect().also { n.getBoundsInScreen(it) }.let { it.width() * it.height() } }
        var ok = box?.performAction(
            if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        ) == true
        if (!ok) {
            val m = context.resources.displayMetrics
            val x = m.widthPixels / 2f
            val low = m.heightPixels * 0.78f
            val high = m.heightPixels * 0.28f
            ok = service?.gesture(Path().apply {
                moveTo(x, if (forward) low else high)
                lineTo(x, if (forward) high else low)
            }, 350) == true
        }
        if (!ok) return false
        delay(750)
        return signature() != before
    }

    /** Taps a result card. [useGesture] taps the thumbnail by position instead of asking the view to click itself. */
    private suspend fun ytTap(card: YtCard, useGesture: Boolean): Boolean {
        val r = Rect().also { card.node.getBoundsInScreen(it) }
        service?.showTapRing(r.exactCenterX(), r.top + r.height() * 0.3f)
        if (!useGesture) {
            val c = clickableAncestor(card.node, false)
            if (c != null && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        }
        val path = Path().apply { moveTo(r.exactCenterX(), r.top + r.height() * 0.3f) }
        return service?.gesture(path, 60) == true
    }

    private fun ytStillThere(desc: String, top: Int): Boolean {
        val now = root() ?: return false
        return visibleNodes(now).any {
            it.contentDescription?.toString() == desc && Rect().also { r -> it.getBoundsInScreen(r) }.top in (top - 10)..(top + 10)
        }
    }

    /**
     * Searches YouTube for [query] and plays the video that really matches it.
     * - Reads every result's title and channel and picks the one that contains the words asked for; ads, sponsored results
     *   and Shorts are never picked, and remixes, covers and reactions only when asked for.
     * - Scrolls down the results when the right one is not on the first screen.
     * - A tap that did nothing is repeated the other way (view click, then a tap by position); a tap that opened an ad or
     *   another app is undone and the next result is tried.
     * - A video ad in front of the video is skipped as soon as the Skip button appears.
     */
    suspend fun playYoutubeVideo(query: String): ActionResult {
        val svc = service ?: return ActionResult(false, NOT_ENABLED)
        val pkg = "com.google.android.youtube"
        blocked(pkg)?.let { return ActionResult(false, it) }
        val url = "https://www.youtube.com/results?search_query=" + URLEncoder.encode(query.trim(), "UTF-8")
        val opened = openInApp(url, pkg)
        if (!opened.ok) return opened
        service?.showOverlay("Mevora is using the phone: YouTube")
        val wanted = ytWanted(query)
        val need = maxOf(1, Math.ceil(wanted.size * 0.6).toInt())
        val queryWords = ytWords(query).toSet()
        val rejected = HashSet<String>()
        // Everything seen while scrolling: description -> value, so the best one can be found again if nothing matched well.
        val seen = LinkedHashMap<String, Double>()
        var scrolls = 0
        var waits = 0
        var stuck = 0
        var wrongTaps = 0
        var chosen: YtCard? = null
        while (true) {
            val top = root()
            if (top == null || top.packageName?.toString() != pkg) {
                if (++waits > 80) return ActionResult(false, "YouTube did not open.")
                delay(250); continue
            }
            val cards = ytCards(top).filter { it.desc !in rejected }
            if (cards.isEmpty()) {
                if (scrolls == 0 && ++waits <= 60) { svc.skipAdNow(); delay(250); continue }
                if (scrolls >= 7 || stuck >= 2) break
                if (ytScroll(true, pkg)) { scrolls++; stuck = 0 } else stuck++
                continue
            }
            var best: YtCard? = null
            var bestValue = -1e9
            var bestMatches = 0
            for (c in cards) {
                val m = ytMatches(wanted, c.desc)
                val bad = ytWords(c.desc).count { it in ytSideVersions && it !in queryWords }
                val value = m * 10.0 - bad * 4.0 - (scrolls * 6 + c.index) * 0.5
                seen.merge(c.desc, value) { a, b -> maxOf(a, b) }
                if (value > bestValue) { bestValue = value; best = c; bestMatches = m }
            }
            if (best != null && bestMatches >= need) { chosen = best; break }
            // Not here: the results list is probably still filling in, or the right video is further down.
            if (scrolls == 0 && waits < 6) { waits++; delay(350); continue }
            if (scrolls >= 7 || stuck >= 2) break
            if (ytScroll(true, pkg)) { scrolls++; stuck = 0 } else stuck++
        }
        if (chosen == null) {
            // Nothing matched well. Go back up and take the best result seen (the first normal result when nothing matched at all).
            val target = seen.entries.maxByOrNull { it.value }?.key
                ?: return ActionResult(false, "No video result appeared on YouTube.")
            var back = 0
            while (back <= scrolls + 2) {
                val top = root()
                val card = top?.takeIf { it.packageName?.toString() == pkg }?.let { t -> ytCards(t).firstOrNull { it.desc == target } }
                if (card != null) { chosen = card; break }
                ytScroll(false, pkg)
                back++
            }
        }
        var card = chosen ?: return ActionResult(false, "I could not find the video again on the results screen.")
        var attempt = 0
        while (attempt < 5) {
            val tapTop = card.rect.top
            if (!ytTap(card, useGesture = attempt % 2 == 1)) { attempt++; delay(300); continue }
            delay(1000)
            val now = root()
            val front = now?.packageName?.toString().orEmpty()
            if (now != null && front != pkg) {
                // An ad opened a website or the Play Store. Undo it and take the next result.
                svc.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                delay(900)
                rejected.add(card.desc)
                if (++wrongTaps >= 3) return ActionResult(false, "A result opened outside YouTube. I stopped.")
                val next = root()?.let { t -> ytCards(t).firstOrNull { it.desc !in rejected } }
                    ?: return ActionResult(false, "No other video result was found.")
                card = next
                attempt = 0
                continue
            }
            if (!ytStillThere(card.desc, tapTop)) break // the results screen is gone: the video page is open
            attempt++
            delay(300)
        }
        if (attempt >= 5) return ActionResult(false, "The video did not open after several taps.")
        skipAdsAfterStart(svc)
        return ActionResult(true, "Playing ${card.desc.substringBefore(" - ").ifBlank { query }} on YouTube.")
    }

    /** After a video starts: skip any ad before it, for as long as one keeps showing up (up to about 10 seconds). */
    private suspend fun skipAdsAfterStart(svc: AssistantAccessibilityService) {
        val start = SystemClock.uptimeMillis()
        var lastAdSeen = 0L
        while (SystemClock.uptimeMillis() - start < 10_000) {
            if (svc.skipAdNow()) lastAdSeen = SystemClock.uptimeMillis()
            else if (svc.adOnScreen()) lastAdSeen = SystemClock.uptimeMillis()
            val quietFor = SystemClock.uptimeMillis() - maxOf(lastAdSeen, start)
            if (SystemClock.uptimeMillis() - start > 2_500 && quietFor > 1_800) return
            delay(350)
        }
    }

    /**
     * Spotify Web Player in the phone's browser, for when the Spotify app is missing or will not start: opens the search page,
     * dismisses "Get the app" banners, and taps the first Play (the Top result). Never logs in: if Spotify asks for a login
     * the owner is told. Banking-style pages are refused by [blocked].
     */
    suspend fun playSpotifyWeb(query: String): ActionResult {
        if (service == null) return ActionResult(false, NOT_ENABLED)
        val pkg = browserPackage() ?: return ActionResult(false, "No browser was found on this phone.")
        val url = WebSites.spotifySearchUrl(query)
        blocked(pkg, url)?.let { return ActionResult(false, it) }
        val opened = phone.start(Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg), "Opened.")
        if (!opened.ok) return opened
        service?.showOverlay("Mevora is using the phone: Spotify on the web")
        val site = WebSites.spotify
        val screenH = context.resources.displayMetrics.heightPixels
        var withoutPlay = 0
        var loginSeen = false
        for (attempt in 0 until 70) {
            val top = root()
            if (top == null || top.packageName?.toString() != pkg) { delay(250); continue }
            val shown = urlOf(top)
            if (shown != null && WebSites.siteOf(shown)?.key != "spotify") { delay(250); continue }
            val visible = visibleNodes(top)
            fun labelOf(n: AccessibilityNodeInfo) = (n.contentDescription ?: n.text)?.toString()?.trim().orEmpty()
            // A banner ("Get the app", cookies) is in the way: dismiss it with its own safe button, then look again.
            val banner = visible.firstOrNull { n ->
                val l = labelOf(n); l.isNotEmpty() && l.length <= 30 && site.dismiss.containsMatchIn(l) && (n.isClickable || clickableAncestor(n, false) != null)
            }
            val playNode = visible
                .filter { n ->
                    val l = labelOf(n)
                    l.isNotEmpty() && site.labels.getValue("play").containsMatchIn(l) &&
                        !Regex("(?i)^play (on|queue)\\b").containsMatchIn(l) && Rect().also { n.getBoundsInScreen(it) }.top > screenH * 0.12
                }
                .minByOrNull { n -> Rect().also { n.getBoundsInScreen(it) }.top }
            if (playNode != null) {
                select(playNode, pkg)
                val tapped = click(0, long = false, quick = true)
                return if (tapped.ok) ActionResult(true, "Playing $query on Spotify (web).") else tapped
            }
            if (banner != null) {
                (if (banner.isClickable) banner else clickableAncestor(banner, false))?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                delay(500)
                continue
            }
            if (visible.any { n -> labelOf(n).let { it.isNotEmpty() && site.loginWall.containsMatchIn(it) } }) loginSeen = true
            withoutPlay++
            if (loginSeen && withoutPlay >= 14) {
                return ActionResult(false, "Spotify on the web wants the owner to log in first. Ask the owner to log in once in the browser, then try again.")
            }
            delay(300)
        }
        return ActionResult(false, "No Play button appeared on Spotify (web). The page may still be loading or needs a login.")
    }

    /** Taps the first video or play button visible on the screen. */
    suspend fun playOnScreen(): ActionResult {
        service ?: return ActionResult(false, NOT_ENABLED)
        val top = root() ?: return ActionResult(false, "The screen cannot be read right now.")
        blocked(top.packageName?.toString().orEmpty())?.let { return ActionResult(false, it) }
        val play = Regex("(^(play|play video|watch video|वीडियो चलाएं|चलाएं)$)|(play video$)", RegexOption.IGNORE_CASE)
        var found: AccessibilityNodeInfo? = null
        walk(top) { node ->
            val label = (node.contentDescription ?: node.text)?.toString()?.trim().orEmpty()
            if (found == null && node.isVisibleToUser && play.containsMatchIn(label)) found = clickableAncestor(node, false)
        }
        val tapped = found?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        return ActionResult(tapped, if (tapped) "Playing the video on the screen." else "No play button is visible.")
    }

    suspend fun swipe(direction: String): ActionResult {
        val s = service ?: return ActionResult(false, NOT_ENABLED)
        val packageName = root()?.packageName?.toString().orEmpty()
        blocked(packageName)?.let { return ActionResult(false, it) }
        val w = context.resources.displayMetrics.widthPixels.toFloat()
        val h = context.resources.displayMetrics.heightPixels.toFloat()
        val path = Path()
        when (direction) {
            "up" -> { path.moveTo(w / 2, h * 0.7f); path.lineTo(w / 2, h * 0.3f) }
            "down" -> { path.moveTo(w / 2, h * 0.3f); path.lineTo(w / 2, h * 0.7f) }
            "left" -> { path.moveTo(w * 0.8f, h / 2); path.lineTo(w * 0.2f, h / 2) }
            "right" -> { path.moveTo(w * 0.2f, h / 2); path.lineTo(w * 0.8f, h / 2) }
            else -> return ActionResult(false, "direction must be up, down, left or right")
        }
        humanDelay(packageName)
        val before = signature()
        return if (s.gesture(path, 300)) afterAction("Swiped $direction.", before) else ActionResult(false, "Swipe failed.")
    }

    suspend fun scroll(index: Int, forward: Boolean): ActionResult {
        val (node, problem) = target(index)
        if (node == null) return problem!!
        humanDelay(snapshotPackage)
        val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        val before = signature()
        return if (node.performAction(action)) afterAction("Scrolled.", before) else ActionResult(false, "It cannot scroll further.")
    }

    suspend fun global(action: Int, done: String): ActionResult {
        val s = service ?: return ActionResult(false, NOT_ENABLED)
        if (!s.performGlobalAction(action)) return ActionResult(false, "That did not work.")
        pause(900)
        return ActionResult(true, done)
    }

    suspend fun waitForText(text: String, seconds: Int): ActionResult {
        if (service == null) return ActionResult(false, NOT_ENABLED)
        repeat(seconds.coerceIn(1, 20) * 2) {
            val root = root()
            val packageName = root?.packageName?.toString().orEmpty()
            if (root != null && blocked(packageName) == null && visibleNodes(root).any {
                    "${it.text ?: ""} ${it.contentDescription ?: ""}".contains(text, ignoreCase = true)
                }
            ) return readScreen()
            pause(500)
        }
        return ActionResult(false, "'$text' did not appear.")
    }

    private fun openInApp(url: String, packageName: String): ActionResult =
        phone.start(Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(packageName), "Opened.")

    suspend fun openProfile(app: String, user: String): ActionResult {
        val name = user.trim().removePrefix("@")
        val encoded = URLEncoder.encode(name, "UTF-8")
        val (packageName, url) = when (app) {
            "instagram" -> "com.instagram.android" to "https://www.instagram.com/$encoded/"
            "telegram" -> "org.telegram.messenger" to "tg://resolve?domain=$encoded"
            "snapchat" -> "com.snapchat.android" to "https://www.snapchat.com/add/$encoded"
            "linkedin" -> "com.linkedin.android" to
                if (UiPolicy.isUsername(name)) "https://www.linkedin.com/in/$encoded/"
                else "https://www.linkedin.com/search/results/people/?keywords=$encoded"
            else -> return ActionResult(false, "app must be instagram, telegram, snapchat or linkedin")
        }
        if (app != "linkedin" && !UiPolicy.isUsername(name)) {
            return ActionResult(false, "Need the exact $app username, not '$user'. Ask the owner.")
        }
        blocked(packageName)?.let { return ActionResult(false, it) }
        val opened = openInApp(url, packageName)
        if (!opened.ok) return opened
        pause(2500)
        return if (service == null) ActionResult(true, "Opened the profile. $NOT_ENABLED") else readScreen()
    }

    /** Looks for a node until it shows up: every 40 ms in the rapid lane, every half second (scaled) otherwise. */
    private suspend fun waitFor(packageName: String, find: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        val deadline = SystemClock.uptimeMillis() + (10_000 * settings.actionSpeed.factor.coerceAtLeast(1f)).toLong()
        while (SystemClock.uptimeMillis() < deadline) {
            val root = root()
            if (root?.packageName?.toString() == packageName) visibleNodes(root).firstOrNull(find)?.let { return it }
            if (rapid) delay(40) else pause(500)
        }
        return null
    }

    /**
     * Opens the chat, types, asks the owner, then taps Send.
     * [fromSavedContact] is true when the person came from Settings > Contacts; with "Send without asking" on,
     * the Yes / No question is skipped for them. The one-message-per-command rule and the daily cap always apply.
     * In the rapid lane (Action speed: Rapid) nothing waits longer than 40 ms, so a chat that is already loaded
     * is typed and sent in well under a second.
     */
    suspend fun sendMessage(app: String, to: String, text: String, fromSavedContact: Boolean = false): ActionResult {
        if (service == null) return ActionResult(false, NOT_ENABLED)
        val started = SystemClock.uptimeMillis()
        val business = app.contains("business", ignoreCase = true)
        val app = if (business) "whatsapp" else app
        var (packageName, url) = when (app) {
            "whatsapp" -> {
                val digits = UiPolicy.whatsAppDigits(to)
                    ?: return ActionResult(false, "For WhatsApp, 'to' must be a phone number from search_contact.")
                (if (business) "com.whatsapp.w4b" else "com.whatsapp") to "https://wa.me/$digits?text=" + URLEncoder.encode(text, "UTF-8").replace("+", "%20")
            }
            "telegram", "instagram" -> {
                val user = to.trim().removePrefix("@")
                // A Telegram contact saved as a phone number opens by number instead of by username.
                val phoneOnly = app == "telegram" && user.isNotEmpty() && user.all { it.isDigit() || it in "+ -" }
                val digits = if (phoneOnly) UiPolicy.whatsAppDigits(user) else null
                when {
                    digits != null -> "org.telegram.messenger" to "tg://resolve?phone=$digits"
                    !UiPolicy.isUsername(user) -> return ActionResult(false, "Need the exact $app username. Ask the owner.")
                    app == "telegram" -> "org.telegram.messenger" to "tg://resolve?domain=$user"
                    else -> "com.instagram.android" to "https://ig.me/m/$user"
                }
            }
            else -> return ActionResult(false, "send_message supports whatsapp, telegram and instagram.")
        }
        blocked(packageName)?.let { return ActionResult(false, it) }
        if (socialActionDone) return ActionResult(false, "Only one message or follow per command.")
        if (caps.used(packageName, UiPolicy.Risk.SEND) >= settings.dmCap) {
            return ActionResult(false, "Daily message limit of ${settings.dmCap} reached for $app. Warn the owner.")
        }
        var opened = openInApp(url, packageName)
        // The Telegram app is not installed: use Telegram Web in the phone's browser (public usernames only).
        var web = false
        if (!opened.ok && app == "telegram") {
            val webUrl = WebSites.telegramChatUrl(to)
            val browser = browserPackage()
            if (webUrl != null && browser != null) {
                blocked(browser, webUrl)?.let { return ActionResult(false, it) }
                opened = phone.start(Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)).setPackage(browser), "Opened.")
                if (opened.ok) { packageName = browser; web = true }
            }
        }
        if (!opened.ok) return opened
        service?.showOverlay("Mevora is using the phone: opening $app chat" + if (web) " (web)" else "")
        // In a browser the address bar is also a text box: only the page's own message box counts.
        val messageBox = Regex("(?i)message|write a|type a|संदेश|मैसेज")
        val isBox: (AccessibilityNodeInfo) -> Boolean = { n ->
            n.isEditable && !n.isPassword && (!web || (
                n.viewIdResourceName?.substringAfterLast('/') !in WebSites.urlBarIds &&
                    messageBox.containsMatchIn("${n.hintText ?: ""} ${n.contentDescription ?: ""} ${n.text ?: ""}")))
        }
        var box = waitFor(packageName, isBox)
            ?: return ActionResult(false, if (web) "Telegram Web did not show a message box. It may need the owner to log in (QR or phone code) first." else "No message box appeared. Use read_screen to see what is there.")
        humanDelay(packageName)
        // The chat can redraw right after it opens, so the first box may already be stale: look again a few times.
        // wa.me already put the text in the box: typing it a second time only costs time.
        var typed = (box.text?.toString() == text && !box.isShowingHintText) || setText(box, text)
        var tries = 0
        while (!typed && tries < 4) {
            delay(60)
            box = waitFor(packageName, isBox) ?: break
            typed = setText(box, text)
            tries++
        }
        if (!typed) return ActionResult(false, "Could not type the message.")
        val who = if (app == "whatsapp") phone.contactName(to) ?: to else to
        val ask = !(settings.fastSend && fromSavedContact)
        gate(
            packageName, UiPolicy.Risk.SEND,
            "स्क्रीन पर चैट देख लो। $who को $app पर भेज दूँ: $text",
            "Check the chat on screen. Send to $who on $app: $text",
            ask
        )?.let { return it }
        humanDelay(packageName)
        if (root()?.packageName?.toString() != packageName || !box.refresh() || box.text?.toString() != text) {
            return ActionResult(false, "The chat changed after confirmation. Nothing was sent.")
        }
        val button = waitFor(packageName) {
            it.isClickable && UiPolicy.classify(labels(it), it.viewIdResourceName.orEmpty()) == UiPolicy.Risk.SEND
        } ?: return ActionResult(false, "Send button not found. The message is typed but not sent.")
        val tapAt = SystemClock.uptimeMillis()
        if (!button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return ActionResult(false, "Send could not be tapped. The message is typed but not sent.")
        }
        record(packageName, UiPolicy.Risk.SEND)
        // The box empties once the message has left. Check often instead of waiting a fixed 1.2 seconds.
        val verifyUntil = tapAt + (1500 * settings.actionSpeed.factor.coerceAtLeast(0.5f)).toLong()
        var cleared = false
        while (SystemClock.uptimeMillis() < verifyUntil) {
            cleared = !box.refresh() || box.isShowingHintText || box.text?.toString() != text
            if (cleared) break
            delay(if (rapid) 40 else 100)
        }
        val seconds = (SystemClock.uptimeMillis() - started) / 1000.0
        val took = " (%.1f s in total)".format(seconds)
        return ActionResult(true, if (cleared) "Message sent.$took" else "Tapped Send, but could not verify it left.$took")
    }
}
