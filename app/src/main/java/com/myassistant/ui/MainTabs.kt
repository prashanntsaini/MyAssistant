package com.myassistant.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.myassistant.data.Lang
import com.myassistant.device.DailyStore
import com.myassistant.device.LifeStore
import com.myassistant.device.MoreTools
import com.myassistant.device.SmartTools
import com.myassistant.device.SpecialStore

/** The home screen with its bottom tabs: Chat, Today, Tools, Special, Mind and Life. */
@Composable
fun MainTabs(viewModel: AssistantViewModel, onSettings: () -> Unit, onPermissions: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val tabs = listOf("Chat" to Icons.Filled.Home, "Today" to Icons.Filled.DateRange, "Tools" to Icons.Filled.Build, "Special" to Icons.Filled.Star, "Mind" to Icons.Filled.Favorite, "Life" to Icons.Filled.Person)
    BackHandler(enabled = tab != 0) { tab = 0 }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).then(if (keyboard) Modifier else Modifier.consumeWindowInsets(WindowInsets.navigationBars))) {
            when (tab) {
                0 -> HomeScreen(viewModel, onSettings = onSettings, onPermissions = onPermissions)
                1 -> Page("Today") { TodayTab() }
                2 -> Page("Tools") { ToolsTab { viewModel.submit(it); tab = 0 } }
                3 -> Page("Special") { SpecialTab() }
                4 -> Page("Mind") { MindTab() }
                else -> Page("Life") { LifeTab() }
            }
        }
        if (!keyboard) NavigationBar {
            tabs.forEachIndexed { i, (name, icon) ->
                NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Icon(icon, null) }, label = { Text(name, maxLines = 1) }, alwaysShowLabel = true)
            }
        }
    }
}

@Composable
internal fun Page(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        content()
    }
}

@Composable
internal fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().popIn(true)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun TodayTab() {
    val context = LocalContext.current.applicationContext
    val cards = remember {
        val smart = SmartTools(context)
        val more = MoreTools(context, smart)
        val special = SpecialStore(context)
        val life = LifeStore(context)
        val late = life.peopleOverdue().joinToString("\n") { life.personLine(it) }
        val worries = life.worryRipe().joinToString("\n") { it.second.getString("text") }
        val habits = life.list("habit2").joinToString("\n") { "${it.getString("name")}: ${life.habitState(it)}" }
        val promises = special.list("promise").filter { special.due(it) }.joinToString("\n") { it.getString("text") }
        listOf(
            "Classes" to more.timetable("today", "").message,
            "Bills" to smart.bills().message,
            "Important dates" to DailyStore(context).upcomingDates().message,
            "Warranty" to more.warranty("", "").message,
            "Focus" to smart.focus("today").message,
            "Promises due" to promises.ifEmpty { "Nothing due." },
            "Keep in touch" to late.ifEmpty { "You are in touch with everyone." },
            "Worries ready to check" to worries.ifEmpty { "None." },
            "Habits (never miss twice)" to habits.ifEmpty { "No habits yet." }
        )
    }
    cards.forEach { (title, text) -> Section(title) { Text(Lang.roman(text)) } }
}

@Composable
private fun ToolsTab(run: (String) -> Unit) {
    val tools = listOf(
        "Today summary" to "aaj ka haal", "Bills" to "bills batao", "Where did I park?" to "where did i park",
        "Strong password" to "password banao", "Start focus" to "focus start", "Stop focus" to "focus stop",
        "Scores" to "score batao", "Riddle" to "paheli pucho", "Maths quiz" to "maths quiz",
        "Number game" to "number guess game", "Tambola number" to "next number", "Truth" to "truth",
        "Dare" to "dare", "Flashcard quiz" to "quiz me", "Motivate me" to "motivate karo", "Torch SOS" to "sos chalao",
        "Safe to spend" to "aaj kitna kharch kar sakta hoon", "Subscription audit" to "subscriptions check karo",
        "Keep in touch" to "kisse baat karni hai", "My habits" to "meri aadatein", "My wins" to "meri jeet batao",
        "Gratitude" to "gratitude jar se ek nikalo", "Mood report" to "mera mood kaisa raha", "Sleep debt" to "neend ka hisaab"
    )
    tools.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            pair.forEach { (title, command) ->
                FilledTonalButton(onClick = { run(command) }, modifier = Modifier.weight(1f).height(64.dp)) { Text(title) }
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

@Composable
private fun SpecialTab() {
    val context = LocalContext.current.applicationContext
    val store = remember { SpecialStore(context) }
    var version by remember { mutableIntStateOf(0) }

    // 1. A price shown as hours of your own work.
    Section("Price in work hours") {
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
    kinds.forEach { (kind, title, hint) ->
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
