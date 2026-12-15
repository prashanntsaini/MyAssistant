package mevora

import android.content.Context
import com.myassistant.device.LifeStore
import com.myassistant.device.SpecialStore
import java.awt.*
import java.time.LocalDate
import javax.swing.*
import javax.swing.border.EmptyBorder
import javax.swing.border.TitledBorder

/** Mevora for Windows (and any desktop with Java): the Today, Special, Mind and Life tabs plus typed commands. */

private val refreshers = mutableListOf<() -> Unit>()
private fun refreshAll() = refreshers.forEach { it() }

private lateinit var life: LifeStore
private lateinit var special: SpecialStore

private fun vbox() = JPanel().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS); alignmentX = 0f; isOpaque = false }

private fun text(s: String) = JTextArea(s).apply {
    isEditable = false; lineWrap = true; wrapStyleWord = true; isOpaque = false; alignmentX = 0f
    border = EmptyBorder(2, 0, 2, 0); font = UIManager.getFont("Label.font")
}

private fun JPanel.section(title: String, body: JPanel.() -> Unit) {
    val p = vbox().apply {
        border = BorderFactory.createCompoundBorder(
            BorderFactory.createTitledBorder(BorderFactory.createLineBorder(Color.GRAY), title, TitledBorder.LEFT, TitledBorder.TOP, UIManager.getFont("Label.font").deriveFont(Font.BOLD, 14f)),
            EmptyBorder(6, 8, 8, 8)
        )
    }
    p.body()
    add(p)
    add(Box.createVerticalStrut(10))
}

/** A block that is rebuilt after every action, so lists and numbers stay current. */
private fun JPanel.dyn(build: JPanel.() -> Unit) {
    val p = vbox()
    fun rebuild() { p.removeAll(); p.build(); p.revalidate(); p.repaint() }
    refreshers.add { rebuild() }
    rebuild()
    add(p)
}

private fun JPanel.label(s: String) = add(text(s))

private fun JPanel.field(label: String): JTextField {
    val f = JTextField()
    val row = JPanel(BorderLayout(8, 0)).apply {
        isOpaque = false; alignmentX = 0f
        add(JLabel(label), BorderLayout.WEST); add(f, BorderLayout.CENTER)
        maximumSize = Dimension(Int.MAX_VALUE, 30)
    }
    add(row); add(Box.createVerticalStrut(4))
    return f
}

private fun JPanel.row(vararg buttons: JButton) {
    val r = JPanel(FlowLayout(FlowLayout.LEFT, 6, 2)).apply { isOpaque = false; alignmentX = 0f }
    buttons.forEach { r.add(it) }
    add(r)
}

private fun btn(label: String, action: () -> Unit) = JButton(label).apply { addActionListener { action(); refreshAll() } }

private fun scroll(build: JPanel.() -> Unit): JComponent {
    val content = vbox().apply { border = EmptyBorder(12, 14, 12, 14); build() }
    val holder = JPanel(BorderLayout()).apply { add(content, BorderLayout.NORTH) }
    return JScrollPane(holder).apply {
        border = null; verticalScrollBar.unitIncrement = 20; horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
        SwingUtilities.invokeLater { verticalScrollBar.value = 0 }
    }
}

private fun money(v: Double) = if (v == Math.floor(v)) "%.0f".format(v) else "%.2f".format(v)

// ---------------- Today ----------------

private fun todayTab() = scroll {
    dyn {
        val late = life.peopleOverdue().joinToString("\n") { life.personLine(it) }
        val worries = life.worryRipe().joinToString("\n") { it.second.getString("text") }
        val habits = life.list("habit2").joinToString("\n") { "${it.getString("name")}: ${life.habitState(it)}" }
        val promises = special.list("promise").filter { special.due(it) }.joinToString("\n") { it.getString("text") }
        val cards = listOf(
            "Safe to spend today" to life.safeToSpend().message,
            "Keep in touch" to late.ifEmpty { "You are in touch with everyone." },
            "Worries ready to check" to worries.ifEmpty { "None." },
            "Habits (never miss twice)" to habits.ifEmpty { "No habits yet." },
            "Promises due" to promises.ifEmpty { "Nothing due." },
            "Wins this week" to "${life.winsThisWeek().size}",
            "Sleep" to life.sleepReport(),
            "Mood" to life.moodInsight()
        )
        cards.forEach { (t, body) -> section(t) { label(body) } }
    }
}

// ---------------- Special ----------------

private fun specialTab() = scroll {
    section("Price in work hours") {
        val hourly = field("What you earn per hour (Rs)")
        val price = field("Price of the thing (Rs)")
        if (special.hourly > 0) hourly.text = special.hourly.toLong().toString()
        val out = text("")
        add(out)
        row(btn("Calculate") {
            val h = hourly.text.toDoubleOrNull(); val p = price.text.toDoubleOrNull()
            if (h != null && h > 0) special.hourly = h
            out.text = if (p != null && h != null && h > 0) "This costs %.1f hours of your work.".format(p / h) else "Enter both numbers."
        })
    }
    listOf(
        Triple("capsule", "Time capsule", "Message to your future self"),
        Triple("promise", "Promise tracker", "What did you promise, and to whom?"),
        Triple("decision", "Decision journal", "What did you decide, and what do you expect?")
    ).forEach { (kind, title, hint) ->
        section(title) {
            val t = field(hint)
            val d = field("After how many days?")
            row(btn("Save") {
                val n = d.text.toIntOrNull()
                if (t.text.isNotBlank() && n != null && n in 0..36500) { special.add(kind, t.text, n); t.text = ""; d.text = "" }
            })
            dyn {
                if (kind == "decision") label(special.score())
                special.list(kind).forEachIndexed { i, item ->
                    val open = special.due(item)
                    label(if (kind == "capsule" && !open) "Sealed until ${item.getString("due")}" else "${item.getString("text")} (${item.getString("due")})")
                    val buttons = mutableListOf<JButton>()
                    if (kind == "decision" && open && !item.has("good")) {
                        buttons.add(btn("Went well") { special.judge(i, true) }); buttons.add(btn("Did not") { special.judge(i, false) })
                    }
                    if (open) buttons.add(btn("Delete") { special.remove(kind, i) })
                    if (buttons.isNotEmpty()) row(*buttons.toTypedArray())
                }
            }
        }
    }
}

// ---------------- Mind ----------------

private class Breathing : JPanel() {
    private var start = 0L
    private var running = false
    private val timer = Timer(30) { repaint() }
    init { preferredSize = Dimension(300, 220); minimumSize = preferredSize; maximumSize = preferredSize; alignmentX = 0f; isOpaque = false }
    fun toggle() { running = !running; start = System.currentTimeMillis(); if (running) timer.start() else timer.stop(); repaint() }
    override fun paintComponent(g: Graphics) {
        super.paintComponent(g)
        val g2 = g as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        var scale = 0.5; var word = "Press Start"
        if (running) {
            val t = ((System.currentTimeMillis() - start) / 1000.0) % 19.0
            when {
                t < 4 -> { word = "Breathe in"; scale = 0.5 + 0.5 * t / 4 }
                t < 11 -> { word = "Hold"; scale = 1.0 }
                else -> { word = "Breathe out"; scale = 1.0 - 0.5 * (t - 11) / 8 }
            }
        }
        val d = (190 * scale).toInt()
        g2.color = Color(70, 130, 220, 110)
        g2.fillOval((width - d) / 2, (height - d) / 2, d, d)
        g2.color = foreground
        val fm = g2.fontMetrics
        g2.drawString(word, (width - fm.stringWidth(word)) / 2, height / 2 + fm.ascent / 2)
    }
}

private fun moodButtons(names: List<String>, action: (Int) -> Unit): Array<JButton> =
    names.mapIndexed { i, n -> btn("${i + 1} $n") { action(i + 1) } }.toTypedArray()

private fun mindTab() = scroll {
    section("Mood weather") {
        label("How is your inner weather today?")
        row(*moodButtons(listOf("Stormy", "Cloudy", "Okay", "Sunny", "Great")) { life.mood(it) })
        dyn { label(life.moodInsight()) }
    }
    section("Worry box") {
        label("Write the worry, seal it, and check later whether it really happened.")
        val w = field("What are you worried about?")
        val d = field("Check after how many days (default 3)")
        row(btn("Seal it") { if (w.text.isNotBlank()) { life.worryAdd(w.text, d.text.toIntOrNull() ?: 3); w.text = "" } })
        dyn {
            label(life.worryStat())
            life.worryRipe().forEach { (index, item) ->
                label("Did this happen? ${item.getString("text")}")
                row(btn("Yes, it did") { life.worryResolve(index, true) }, btn("No, it did not") { life.worryResolve(index, false) })
            }
        }
    }
    section("Gratitude jar") {
        val g = field("One thing you are grateful for")
        val shown = text("")
        row(btn("Add") { if (g.text.isNotBlank()) { life.gratitude(g.text); g.text = "" } }, btn("Pull a memory") { shown.text = life.gratitude("").message })
        dyn { label("${life.list("gratitude").size} things in the jar.") }
        add(shown)
    }
    section("Breathing guide (4-7-8)") {
        val b = Breathing()
        add(b)
        row(JButton("Start / Stop").apply { addActionListener { b.toggle() } })
    }
    section("Sleep debt") {
        val target = field("Hours you need a night")
        target.text = money(life.sleepTarget)
        val hours = field("Hours you slept last night")
        row(btn("Save") {
            target.text.toDoubleOrNull()?.let { life.sleepTarget = it }
            hours.text.toDoubleOrNull()?.let { if (it in 0.5..16.0) life.sleep(it) }
            hours.text = ""
        })
        dyn { label(life.sleepReport()) }
    }
    section("Energy map") {
        label("Click how your energy feels right now. After a few days I find your peak hour.")
        row(*(1..5).map { v -> btn("$v") { life.energy(v) } }.toTypedArray())
        dyn { label(life.energyInsight()) }
    }
}

// ---------------- Life ----------------

private class WeeksGrid : JPanel() {
    init { preferredSize = Dimension(52 * 9 + 2, 80 * 9 + 2); minimumSize = preferredSize; maximumSize = preferredSize; alignmentX = 0f; isOpaque = false }
    override fun paintComponent(g: Graphics) {
        super.paintComponent(g)
        val lived = life.weeksLived()
        for (w in 0 until LifeStore.LIFE_WEEKS) {
            g.color = if (w < lived) Color(70, 130, 220) else Color(200, 200, 205)
            g.fillRect((w % 52) * 9, (w / 52) * 9, 7, 7)
        }
    }
}

private fun lifeTab() = scroll {
    section("Safe to spend today") {
        dyn { label(life.safeToSpend().message) }
        label("Uses the monthly budget and expenses saved in the Android app on this phone, or the budget you set below.")
        val b = field("Monthly budget (Rs)")
        row(btn("Set budget") { b.text.toDoubleOrNull()?.let { life.setBudget(it) } },
            btn("Add expense") { val a = JOptionPane.showInputDialog("Amount spent today (Rs)")?.toDoubleOrNull(); if (a != null && a > 0) life.addExpense(a, "desktop") })
    }
    section("Cooling-off wishlist") {
        label("Want something? Wait first. Most wants fade.")
        val item = field("What do you want to buy?")
        val price = field("Price (Rs)")
        val days = field("Wait how many days (default 7)")
        row(btn("Start waiting") {
            val p = price.text.toDoubleOrNull()
            if (item.text.isNotBlank() && p != null && p > 0) { life.wishAdd(item.text, p, days.text.toIntOrNull() ?: 7); item.text = ""; price.text = ""; days.text = "" }
        })
        dyn {
            label("Money saved by not buying: Rs ${money(life.wishSaved())}")
            life.list("wish").forEachIndexed { i, o ->
                label("${o.getString("item")}, Rs ${money(o.getDouble("price"))}: ${life.wishHours(o)} (${life.wishState(o)})")
                if (life.wishState(o) == "ready to decide") row(btn("Still want it") { life.wishDecide(i, true) }, btn("Drop it") { life.wishDecide(i, false) })
            }
        }
    }
    section("Keep-in-touch pulse") {
        val n = field("Person")
        val e = field("Talk every how many days (default 14)")
        row(btn("Add") { if (n.text.isNotBlank()) { life.personAdd(n.text, e.text.toIntOrNull() ?: 14); n.text = ""; e.text = "" } })
        dyn {
            life.list("person").forEachIndexed { i, o ->
                label(life.personLine(o))
                row(btn("We talked") { life.personTouch(o.getString("name")) }, btn("Delete") { life.remove("person", i) })
            }
        }
    }
    section("Subscription audit") {
        val n = field("Subscription (Netflix, gym...)")
        val c = field("Cost per month (Rs)")
        row(btn("Add") {
            val cost = c.text.toDoubleOrNull()
            if (n.text.isNotBlank() && cost != null && cost > 0) { life.subAdd(n.text, cost); n.text = ""; c.text = "" }
        })
        dyn {
            label(life.subAudit())
            life.list("sub").forEachIndexed { i, o ->
                label("${o.getString("name")}: Rs ${money(o.getDouble("cost"))}/month, last used ${life.subUnusedDays(o)} days ago")
                row(btn("Used today") { life.subUsed(o.getString("name")) }, btn("Cancelled") { life.remove("sub", i) })
            }
        }
    }
    section("Never miss twice") {
        label("One missed day never breaks your streak. Two in a row does.")
        val n = field("New habit")
        row(btn("Add habit") { if (n.text.isNotBlank()) { life.habitAdd(n.text); n.text = "" } })
        dyn {
            life.list("habit2").forEachIndexed { i, o ->
                label("${o.getString("name")}: streak ${life.habitStreak(o)}, ${life.habitState(o)}")
                row(btn("Done today") { life.habitDone(o.getString("name")) }, btn("Delete") { life.remove("habit2", i) })
            }
        }
    }
    section("Decide with numbers") {
        val c = field("Criteria: price 5, quality 4, brand 2")
        val o = field("Options: Phone A: 7,8,5; Phone B: 9,6,6")
        val out = text("")
        add(out)
        row(JButton("Compare").apply { addActionListener { out.text = life.decide(c.text, o.text) } })
    }
    section("Wins list") {
        label("A to-do list in reverse: write what you finished.")
        val w = field("What did you get done?")
        row(btn("Save win") { if (w.text.isNotBlank()) { life.win(w.text); w.text = "" } })
        dyn {
            val week = life.winsThisWeek()
            label("${week.size} win${if (week.size == 1) "" else "s"} this week.")
            week.takeLast(6).reversed().forEach { label("${it.getString("d")}: ${it.getString("text")}") }
        }
    }
    section("Life in weeks") {
        val b = field("Birth date (yyyy-MM-dd)")
        b.text = life.birth
        val grid = WeeksGrid()
        val info = text(life.weeksText())
        add(info)
        row(JButton("Show").apply { addActionListener { life.birth = b.text.trim(); info.text = life.weeksText(); grid.repaint() } })
        add(grid)
    }
}

// ---------------- Typed commands ----------------

private fun runCommand(raw: String): String {
    val t = raw.lowercase().trim().trimEnd('.', '!', '?').replace(Regex("\\s+"), " ")
    fun m(p: String) = Regex(p).matchEntire(t)?.groupValues
    m("(?:aaj kitna kharch kar sakta hoon|safe to spend|how much can i spend(?: today)?|what can i spend today)")?.let { return life.safeToSpend().message }
    m("(?:subscriptions? (?:check karo|batao|audit)|audit my subscriptions)")?.let { return life.subscription("", 0.0, false).message }
    m("(?:kisse baat karni hai|who should i call)")?.let { return life.person("", 0, false).message }
    m("(.+?) se baat (?:ho gayi|ho gai|kar li)")?.let { return life.person(it[1], 0, true).message }
    m("(?:meri aadatein|my habits)")?.let { return life.habit("", false).message }
    m("habit (.+)")?.let { return life.habit(it[1], false).message }
    m("(.+?) (?:kar liya|kar li|done)")?.let { g -> if (life.list("habit2").any { it.getString("name").equals(g[1], true) }) return life.habit(g[1], true).message }
    m("(?:meri jeet batao|my wins|show my wins)")?.let { return life.win("").message }
    m("(?:aaj ki jeet|win|meri jeet) (.+)")?.let { return life.win(it[1]).message }
    m("(?:gratitude jar se ek nikalo|gratitude jar|pull a memory from my gratitude jar)")?.let { return life.gratitude("").message }
    m("(?:gratitude|shukriya) (.+)")?.let { return life.gratitude(it[1]).message }
    m("(?:mera mood kaisa raha|mood report|how was my mood(?: this week)?)")?.let { return life.mood(0).message }
    m("(?:mera )?mood (\\d)")?.let { return life.mood(it[1].toInt()).message }
    m("(?:neend ka hisaab|sleep debt|how is my sleep debt)")?.let { return life.sleep(0.0).message }
    m("(?:main )?(\\d{1,2}(?:\\.\\d)?) (?:ghante|hours?) soya(?: tha)?")?.let { return life.sleep(it[1].toDouble()).message }
    m("(?:meri )?energy (\\d)")?.let { return life.energy(it[1].toInt()).message }
    m("(?:meri )?peak (?:time|hour) batao")?.let { return life.energy(0).message }
    m("(?:chinta|worry) (.+)")?.let { return life.worry("add", it[1], 3).message }
    m("(?:meri )?wishlist (?:batao|dikhao)")?.let { return life.wishList() }
    return "I did not understand that. Try: mood 4, 7 ghante soya, chinta kal ka interview, Rahul se baat ho gayi, subscriptions check karo, aaj kitna kharch kar sakta hoon, meri aadatein, win gym gaya, gratitude chai."
}

private fun commandsTab(): JComponent {
    val log = JTextArea().apply { isEditable = false; lineWrap = true; wrapStyleWord = true; margin = Insets(8, 8, 8, 8) }
    val input = JTextField()
    fun send() {
        val c = input.text.trim()
        if (c.isEmpty()) return
        log.append("You: $c\nMevora: ${runCatching { runCommand(c) }.getOrElse { "Something went wrong: ${it.message}" }}\n\n")
        input.text = ""
        log.caretPosition = log.document.length
        refreshAll()
    }
    input.addActionListener { send() }
    return JPanel(BorderLayout(0, 6)).apply {
        border = EmptyBorder(12, 14, 12, 14)
        add(JLabel("Type a command in Hindi, Hinglish or English. The same phrases work as on the phone."), BorderLayout.NORTH)
        add(JScrollPane(log), BorderLayout.CENTER)
        add(JPanel(BorderLayout(6, 0)).apply { add(input, BorderLayout.CENTER); add(JButton("Send").apply { addActionListener { send() } }, BorderLayout.EAST) }, BorderLayout.SOUTH)
    }
}

fun main() {
    try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) } catch (_: Exception) {}
    val context = Context()
    life = LifeStore(context)
    special = SpecialStore(context)
    SwingUtilities.invokeLater {
        val tabs = JTabbedPane().apply {
            addTab("Commands", commandsTab())
            addTab("Today", todayTab())
            addTab("Special", specialTab())
            addTab("Mind", mindTab())
            addTab("Life", lifeTab())
        }
        JFrame("Mevora").apply {
            defaultCloseOperation = JFrame.EXIT_ON_CLOSE
            contentPane.add(tabs)
            size = Dimension(720, 820)
            setLocationRelativeTo(null)
            isVisible = true
            // Developer check: -Dmevora.shot=<folder> saves a picture of every tab and exits.
            System.getProperty("mevora.shot")?.let { dir ->
                Timer(1500) {
                    for (i in 0 until tabs.tabCount) {
                        tabs.selectedIndex = i
                        tabs.paintImmediately(tabs.bounds)
                        val img = java.awt.image.BufferedImage(tabs.width, tabs.height, java.awt.image.BufferedImage.TYPE_INT_RGB)
                        tabs.paint(img.createGraphics())
                        javax.imageio.ImageIO.write(img, "png", java.io.File(dir, "tab$i.png"))
                    }
                    dispose()
                }.apply { isRepeats = false; start() }
            }
        }
    }
}
