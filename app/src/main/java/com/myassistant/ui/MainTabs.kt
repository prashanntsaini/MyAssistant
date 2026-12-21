package com.myassistant.ui

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.myassistant.data.Lang
import com.myassistant.device.DailyStore
import com.myassistant.device.LifeStore
import com.myassistant.device.MoreTools
import com.myassistant.device.SmartTools
import com.myassistant.device.SpecialStore

/** The home screen with its bottom tabs: Chat, Today, Tools, Mind and Life. Old chats wait in a drawer on the left. */
@Composable
fun MainTabs(viewModel: AssistantViewModel, onSettings: () -> Unit, onPermissions: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val tabs = listOf(
        "Chat" to com.myassistant.R.drawable.ic_nav_chat,
        "Today" to com.myassistant.R.drawable.ic_nav_today,
        "Map" to com.myassistant.R.drawable.ic_nav_map,
        "Tools" to com.myassistant.R.drawable.ic_nav_tools,
        "Mind" to com.myassistant.R.drawable.ic_nav_mind,
        "Life" to com.myassistant.R.drawable.ic_nav_life
    )
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    // The brain can ask for the map ("show map", or a nearby search from voice): bring the Map tab forward.
    val openRequests by com.myassistant.agent.MapState.openRequests.collectAsState()
    var seenOpen by remember { mutableIntStateOf(openRequests) }
    LaunchedEffect(openRequests) {
        if (openRequests != seenOpen) { seenOpen = openRequests; tab = 2 }
    }
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    BackHandler(enabled = tab != 0 && !drawer.isOpen) { tab = 0 }
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = tab == 0,
        drawerContent = {
            ChatDrawer(
                viewModel,
                onClose = { scope.launch { drawer.close() } },
                onSettings = { scope.launch { drawer.close() }; onSettings() }
            )
        }
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).then(if (keyboard) Modifier else Modifier.consumeWindowInsets(WindowInsets.navigationBars))) {
                when (tab) {
                    0 -> HomeScreen(
                        viewModel, onSettings = onSettings, onPermissions = onPermissions,
                        onMenu = { scope.launch { drawer.open() } }
                    )
                    1 -> Page("Today") { TodayTab { viewModel.submit(it); tab = 0 } }
                    2 -> MapTab(onPermissions = onPermissions, onAsk = { viewModel.submit(it); tab = 0 })
                    3 -> Page("Tools") { ToolsTab { viewModel.submit(it); tab = 0 } }
                    4 -> Page("Mind") { MindTab() }
                    else -> Page("Life") { LifeTab() }
                }
            }
            if (!keyboard) FloatingTabs(tabs, tab) { tab = it }
        }
    }
}

/** A slim floating pill. The bubble slides to the tapped tab, or follows a finger dragged along the bar. */
@Composable
private fun FloatingTabs(
    tabs: List<Pair<String, Int>>,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    var finger by remember { mutableStateOf<Float?>(null) }
    val select by androidx.compose.runtime.rememberUpdatedState(onSelect)
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.navigationBarsPadding().padding(horizontal = 24.dp, vertical = 6.dp)
            .fillMaxWidth().height(54.dp).glass(RoundedCornerShape(27.dp), strong = true).padding(3.dp)
    ) {
        val item = maxWidth / tabs.size
        val px = with(LocalDensity.current) { item.toPx() }
        val last = tabs.size - 1
        val target = finger?.let { (it / px - 0.5f).coerceIn(0f, last.toFloat()) } ?: selected.toFloat()
        val position by animateFloatAsState(target, spring(dampingRatio = 0.7f, stiffness = 500f), label = "bubble")
        val scale by animateFloatAsState(if (finger != null) 1.1f else 1f, label = "swell")
        Box(
            Modifier.offset(x = item * position).width(item).fillMaxHeight()
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f), RoundedCornerShape(24.dp))
        )
        Row(
            Modifier.fillMaxSize().pointerInput(px) {
                detectHorizontalDragGestures(
                    onDragStart = { finger = it.x },
                    onDragEnd = { finger?.let { x -> select((x / px).toInt().coerceIn(0, last)) }; finger = null },
                    onDragCancel = { finger = null }
                ) { change, _ -> finger = change.position.x }
            }
        ) {
            tabs.forEachIndexed { i, (name, icon) ->
                val on = i == selected
                val tint = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(24.dp)).clickable { select(i) },
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(androidx.compose.ui.res.painterResource(icon), null, Modifier.size(21.dp), tint = tint)
                    Text(name, maxLines = 1, style = MaterialTheme.typography.labelSmall, color = tint,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
internal fun Page(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@Composable
internal fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        Modifier.fillMaxWidth().popIn(true).glass(RoundedCornerShape(20.dp)),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

/** What needs you first, then the rest of the day. Cards with nothing to say are left out. */
@Composable
private fun TodayTab(ask: (String) -> Unit) {
    val context = LocalContext.current.applicationContext
    val data = remember {
        val smart = SmartTools(context)
        val more = MoreTools(context, smart)
        val special = SpecialStore(context)
        val life = LifeStore(context)
        val late = life.peopleOverdue().joinToString("\n") { life.personLine(it) }
        val worries = life.worryRipe().joinToString("\n") { it.second.getString("text") }
        val habits = life.list("habit2").filter { !life.habitState(it).startsWith("done") }
            .joinToString("\n") { "${it.getString("name")}: ${life.habitState(it)}" }
        val promises = special.list("promise").filter { special.due(it) }.joinToString("\n") { it.getString("text") }
        // First: things that need you. The command is what a tap on the card asks.
        val attention = listOf(
            Triple("Keep in touch", late, "Who should I call?"),
            Triple("Habits waiting", habits, "My habits"),
            Triple("Worries ready to check", worries, "Which of my worries are ready to check?"),
            Triple("Promises due", promises, "What promises are due?")
        ).filter { it.second.isNotBlank() }
        val day = listOf(
            "Classes" to more.timetable("today", "").message,
            "Bills" to smart.bills().message,
            "Important dates" to DailyStore(context).upcomingDates().message,
            "Warranty" to more.warranty("", "").message
        )
        attention to day
    }
    val (attention, day) = data
    val life = remember { LifeStore(context) }
    val greeting = when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }
    Text(
        if (attention.isEmpty()) "$greeting. Nothing needs you right now." else "$greeting. ${attention.size} thing${if (attention.size == 1) "" else "s"} need you.",
        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    GlanceRow(listOf(
        Triple("Spend", life.spendValue(), life.spendHint()),
        Triple("Sleep", life.sleepValue(), life.sleepHint()),
        Triple("Mood", life.moodValue(), life.moodHint())
    ))
    attention.forEach { (title, text, command) ->
        Section(title) {
            Text(Lang.roman(text))
            TextButton(onClick = { ask(command) }, contentPadding = PaddingValues(0.dp)) { Text("Ask Mevora about this") }
        }
    }
    day.forEach { (title, text) ->
        Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(Lang.roman(text), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun GlanceRow(items: List<Triple<String, String, String>>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (title, value, hint) ->
            Card(
                Modifier.weight(1f).glass(RoundedCornerShape(18.dp)),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                }
            }
        }
    }
}

@Composable
private fun ToolsTab(run: (String) -> Unit) {
    val groups = listOf(
        "Day" to listOf(
            "Summarise my day" to "Summarise my day", "Show my bills" to "Show my bills", "Where did I park?" to "Where did I park?",
            "Make a strong password" to "Make a strong password", "Start focus mode" to "Start focus mode", "Stop focus mode" to "Stop focus mode"
        ),
        "Money and people" to listOf(
            "What can I spend today?" to "How much can I spend today?", "Audit my subscriptions" to "Audit my subscriptions",
            "Who should I call?" to "Who should I call?", "My habits" to "My habits", "My wins" to "My wins"
        ),
        "Mind" to listOf(
            "Pull a gratitude memory" to "Pull a memory from my gratitude jar", "Mood report" to "How was my mood this week?",
            "Sleep debt" to "How is my sleep debt?", "Motivate me" to "Motivate me"
        ),
        "Games" to listOf(
            "Scoreboard" to "Show the scoreboard", "Riddle" to "Ask me a riddle", "Maths quiz" to "Start a maths quiz",
            "Number game" to "Play the number guessing game", "Tambola number" to "Next tambola number", "Truth" to "Truth",
            "Dare" to "Dare", "Flashcard quiz" to "Quiz me with my flashcards", "Torch SOS" to "Start the SOS torch"
        )
    )
    groups.forEach { (group, items) ->
        Text(group, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        items.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { (title, command) ->
                    OutlinedButton(onClick = { run(command) }, modifier = Modifier.weight(1f).height(56.dp), shape = RoundedCornerShape(14.dp)) {
                        Text(title, maxLines = 2, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun Field(value: String, label: String, number: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(), label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text)
    )
}

/** The Special features, shown inside the Life tab. [only] picks which: price, capsule, promise, decision. */
@Composable
internal fun SpecialSections(only: Set<String>) {
    val context = LocalContext.current.applicationContext
    val store = remember { SpecialStore(context) }
    var version by remember { mutableIntStateOf(0) }

    // 1. A price shown as hours of your own work.
    if ("price" in only) Section("Price in work hours") {
        var price by remember { mutableStateOf("") }
        var hourly by remember { mutableStateOf(if (store.hourly > 0) store.hourly.toLong().toString() else "") }
        Field(hourly, "What you earn per hour (Rs)", true) { hourly = it; store.hourly = it.toDoubleOrNull() ?: 0.0 }
        Field(price, "Price of the thing (Rs)", true) { price = it }
        val p = price.toDoubleOrNull()
        val h = hourly.toDoubleOrNull()
        if (p != null && h != null && h > 0) Text("This costs %.1f hours of your work.".format(p / h))
    }

    // 2 to 4: saved items that open or come up for review on a later date.
    val kinds = listOf(
        Triple("capsule", "Time capsule", "Message to your future self"),
        Triple("promise", "Promise tracker", "What did you promise, and to whom?"),
        Triple("decision", "Decision journal", "What did you decide, and what do you expect?")
    )
    kinds.filter { it.first in only }.forEach { (kind, title, hint) ->
        Section(title) {
            var text by remember { mutableStateOf("") }
            var days by remember { mutableStateOf("") }
            Field(text, hint) { text = it }
            Field(days, "After how many days?", true) { days = it }
            val d = days.toIntOrNull()
            Button(
                onClick = { store.add(kind, text, d ?: 0); text = ""; days = ""; version++ },
                enabled = text.isNotBlank() && d != null && d in 0..36500
            ) { Text("Save") }
            if (kind == "decision") key(version) { Text(store.score()) }
            key(version) {
                store.list(kind).forEachIndexed { i, item ->
                    val open = store.due(item)
                    HorizontalDivider()
                    // A capsule stays sealed until its date.
                    Text(if (kind == "capsule" && !open) "Sealed until ${item.getString("due")}"
                        else "${item.getString("text")} (${item.getString("due")})")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (kind == "decision" && open && !item.has("good")) {
                            TextButton(onClick = { store.judge(i, true); version++ }) { Text("Went well") }
                            TextButton(onClick = { store.judge(i, false); version++ }) { Text("Did not") }
                        }
                        if (open) TextButton(onClick = { store.remove(kind, i); version++ }) { Text("Delete") }
                    }
                }
            }
        }
    }
}
