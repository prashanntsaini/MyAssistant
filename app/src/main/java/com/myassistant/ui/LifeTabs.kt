package com.myassistant.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.myassistant.device.LifeStore
import kotlinx.coroutines.delay

/** Mevora 3.5 tab "Mind": feelings, worries, sleep, energy and calm. */
@Composable
fun MindTab() {
    val context = LocalContext.current.applicationContext
    val life = remember { LifeStore(context) }
    var version by remember { mutableIntStateOf(0) }
    var group by rememberSaveable { mutableStateOf("Check-in") }
    GroupChips(listOf("Check-in", "Calm"), group) { group = it }

    // 1. Mood weather
    if (group == "Check-in") {
        Section("Mood weather") {
            Text("How is your inner weather today?")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..5).forEach { v ->
                    FilledTonalButton(onClick = { life.mood(v); version++ }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(0.dp)) { Text(life.moodIcon(v), maxLines = 1, style = MaterialTheme.typography.labelMedium) }
                }
            }
            key(version) { Text(life.moodInsight()) }
        }
    }

    // 2. Worry box
    if (group == "Calm") {
        Section("Worry box") {
            var text by remember { mutableStateOf("") }
            var days by remember { mutableStateOf("3") }
            Text("Write the worry, seal it, and check later whether it really happened.")
            Field(text, "What are you worried about?") { text = it }
            Field(days, "Check after how many days?", true) { days = it }
            Button(
                onClick = { life.worryAdd(text, days.toIntOrNull() ?: 3); text = ""; version++ },
                enabled = text.isNotBlank() && (days.toIntOrNull() ?: 0) in 1..365
            ) { Text("Seal it") }
            key(version) {
                Text(life.worryStat())
                life.worryRipe().forEach { (index, item) ->
                    HorizontalDivider()
                    Text("Did this happen? ${item.getString("text")}")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { life.worryResolve(index, true); version++ }) { Text("Yes, it did") }
                        TextButton(onClick = { life.worryResolve(index, false); version++ }) { Text("No, it did not") }
                    }
                }
            }
        }
    }

    // 3. Gratitude jar
    if (group == "Calm") {
        Section("Gratitude jar") {
            var text by remember { mutableStateOf("") }
            var shown by remember { mutableStateOf("") }
            Field(text, "One thing you are grateful for") { text = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { life.gratitude(text); text = ""; version++ }, enabled = text.isNotBlank()) { Text("Add") }
                OutlinedButton(onClick = { shown = life.gratitude("").message }) { Text("Pull a memory") }
            }
            key(version) { Text("${life.list("gratitude").size} things in the jar.") }
            if (shown.isNotEmpty()) Text(shown)
        }
    }

    // 4. Breathing guide
    if (group == "Calm") {
        Section("Breathing guide (4-7-8)") { BreathingGuide() }
    }

    // 5. Sleep debt
    if (group == "Check-in") {
        Section("Sleep debt") {
            var hours by remember { mutableStateOf("") }
            var target by remember { mutableStateOf(life.sleepTarget.toString().removeSuffix(".0")) }
            Field(target, "Hours you need a night", true) { target = it; it.toDoubleOrNull()?.let { t -> life.sleepTarget = t } }
            Field(hours, "Hours you slept last night", true) { hours = it }
            Button(onClick = { life.sleep(hours.toDoubleOrNull() ?: 0.0); hours = ""; version++ }, enabled = (hours.toDoubleOrNull() ?: 0.0) in 0.5..16.0) { Text("Save") }
            key(version) { Text(life.sleepReport()) }
        }
    }

    // 6. Energy map
    if (group == "Check-in") {
        Section("Energy map") {
            Text("Tap how your energy feels right now. After a few days I find your peak hour.")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..5).forEach { v ->
                    FilledTonalButton(onClick = { life.energy(v); version++ }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(0.dp)) { Text("$v") }
                }
            }
            key(version) { Text(life.energyInsight()) }
        }
    }
}

@Composable
private fun BreathingGuide() {
    var running by remember { mutableStateOf(false) }
    var label by remember { mutableStateOf("Tap start") }
    val scale = remember { Animatable(0.5f) }
    LaunchedEffect(running) {
        if (!running) {
            scale.snapTo(0.5f)
            label = "Tap start"
            return@LaunchedEffect
        }
        while (true) {
            label = "Breathe in"
            scale.animateTo(1f, tween(4000, easing = LinearEasing))
            label = "Hold"
            delay(7000)
            label = "Breathe out"
            scale.animateTo(0.5f, tween(8000, easing = LinearEasing))
        }
    }
    Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(180.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value }
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), CircleShape)
        )
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
    Button(onClick = { running = !running }) { Text(if (running) "Stop" else "Start") }
}

/** Mevora 3.5 tab "Life": money, people, habits and decisions. */
@Composable
fun LifeTab() {
    val context = LocalContext.current.applicationContext
    val life = remember { LifeStore(context) }
    var version by remember { mutableIntStateOf(0) }
    var group by rememberSaveable { mutableStateOf("Money") }
    GroupChips(listOf("Money", "People", "Habits", "Decide"), group) { group = it }

    // 7. Safe to spend
    if (group == "Money") {
        Section("Safe to spend today") {
            key(version) { Text(life.safeToSpend().message) }
            Text("Uses the monthly budget and your saved expenses.", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { version++ }) { Text("Refresh") }
        }
    }

    // 8. Cooling-off wishlist
    if (group == "Money") {
        Section("Cooling-off wishlist") {
            var item by remember { mutableStateOf("") }
            var price by remember { mutableStateOf("") }
            var days by remember { mutableStateOf("7") }
            Text("Want something? Wait first. Most wants fade.")
            Field(item, "What do you want to buy?") { item = it }
            Field(price, "Price (Rs)", true) { price = it }
            Field(days, "Wait how many days?", true) { days = it }
            Button(
                onClick = { life.wishAdd(item, price.toDoubleOrNull() ?: 0.0, days.toIntOrNull() ?: 7); item = ""; price = ""; version++ },
                enabled = item.isNotBlank() && (price.toDoubleOrNull() ?: 0.0) > 0
            ) { Text("Start waiting") }
            key(version) {
                Text("Money saved by not buying: Rs ${"%.0f".format(life.wishSaved())}")
                life.list("wish").forEachIndexed { i, o ->
                    HorizontalDivider()
                    Text("${o.getString("item")}, Rs ${"%.0f".format(o.getDouble("price"))}: ${life.wishHours(o)} (${life.wishState(o)})")
                    if (life.wishState(o) == "ready to decide") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { life.wishDecide(i, true); version++ }) { Text("Still want it") }
                        TextButton(onClick = { life.wishDecide(i, false); version++ }) { Text("Drop it") }
                    }
                }
            }
        }
    }

    // 9. Keep-in-touch pulse
    if (group == "People") {
        Section("Keep-in-touch pulse") {
            var name by remember { mutableStateOf("") }
            var every by remember { mutableStateOf("14") }
            Field(name, "Person") { name = it }
            Field(every, "Talk every how many days?", true) { every = it }
            Button(onClick = { life.personAdd(name, every.toIntOrNull() ?: 14); name = ""; version++ }, enabled = name.isNotBlank() && (every.toIntOrNull() ?: 0) > 0) { Text("Add") }
            key(version) {
                life.list("person").forEachIndexed { i, o ->
                    HorizontalDivider()
                    Text(life.personLine(o))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { life.personTouch(o.getString("name")); version++ }) { Text("We talked") }
                        TextButton(onClick = { life.remove("person", i); version++ }) { Text("Delete") }
                    }
                }
            }
        }
    }

    // 10. Subscription audit
    if (group == "Money") {
        Section("Subscription audit") {
            var name by remember { mutableStateOf("") }
            var cost by remember { mutableStateOf("") }
            Field(name, "Subscription (Netflix, gym...)") { name = it }
            Field(cost, "Cost per month (Rs)", true) { cost = it }
            Button(onClick = { life.subAdd(name, cost.toDoubleOrNull() ?: 0.0); name = ""; cost = ""; version++ }, enabled = name.isNotBlank() && (cost.toDoubleOrNull() ?: 0.0) > 0) { Text("Add") }
            key(version) {
                Text(life.subAudit())
                life.list("sub").forEachIndexed { i, o ->
                    HorizontalDivider()
                    Text("${o.getString("name")}: Rs ${"%.0f".format(o.getDouble("cost"))}/month, last used ${life.subUnusedDays(o)} days ago")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { life.subUsed(o.getString("name")); version++ }) { Text("Used today") }
                        TextButton(onClick = { life.remove("sub", i); version++ }) { Text("Cancelled") }
                    }
                }
            }
        }
    }

    // 11. Never-miss-twice habits
    if (group == "Habits") {
        Section("Never miss twice") {
            var name by remember { mutableStateOf("") }
            Text("One missed day never breaks your streak. Two in a row does.")
            Field(name, "New habit") { name = it }
            Button(onClick = { life.habitAdd(name); name = ""; version++ }, enabled = name.isNotBlank()) { Text("Add habit") }
            key(version) {
                life.list("habit2").forEachIndexed { i, o ->
                    HorizontalDivider()
                    Text("${o.getString("name")}: streak ${life.habitStreak(o)}, ${life.habitState(o)}")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { life.habitDone(o.getString("name")); version++ }) { Text("Done today") }
                        TextButton(onClick = { life.remove("habit2", i); version++ }) { Text("Delete") }
                    }
                }
            }
        }
    }

    // 12. Weighted decision matrix
    if (group == "Decide") {
        Section("Decide with numbers") {
            var criteria by remember { mutableStateOf("") }
            var options by remember { mutableStateOf("") }
            var result by remember { mutableStateOf("") }
            Field(criteria, "Criteria with weight: price 5, quality 4, brand 2") { criteria = it }
            Field(options, "Options: Phone A: 7,8,5; Phone B: 9,6,6") { options = it }
            Button(onClick = { result = life.decide(criteria, options) }, enabled = criteria.isNotBlank() && options.isNotBlank()) { Text("Compare") }
            if (result.isNotEmpty()) Text(result)
        }
    }

    // 13. Wins list
    if (group == "Habits") {
        Section("Wins list") {
            var text by remember { mutableStateOf("") }
            Text("A to-do list in reverse: write what you finished.")
            Field(text, "What did you get done?") { text = it }
            Button(onClick = { life.win(text); text = ""; version++ }, enabled = text.isNotBlank()) { Text("Save win") }
            key(version) {
                val week = life.winsThisWeek()
                Text("${week.size} wins this week.")
                week.takeLast(6).reversed().forEach { Text("${it.getString("d")}: ${it.getString("text")}") }
            }
        }
    }

    // 14. Life in weeks
    if (group == "Habits") {
        Section("Life in weeks") {
            var birth by remember { mutableStateOf(life.birth) }
            Field(birth, "Birth date (yyyy-MM-dd)") { birth = it; if (it.length == 10) life.birth = it }
            val lived = if (life.birthDate() != null) life.weeksLived() else 0
            if (life.birthDate() != null) {
                Text(life.weeksText())
                val done = MaterialTheme.colorScheme.primary
                val left = MaterialTheme.colorScheme.surfaceVariant
                // 52 weeks across, 80 years down; each box is one week.
                Canvas(Modifier.fillMaxWidth().aspectRatio(52f / 80f)) {
                    val cell = size.width / 52f
                    val box = cell * 0.78f
                    for (w in 0 until LifeStore.LIFE_WEEKS) {
                        drawRect(
                            if (w < lived) done else left,
                            topLeft = Offset((w % 52) * cell, (w / 52) * cell),
                            size = Size(box, box)
                        )
                    }
                }
            } else Text("Enter your birth date to see your life as a grid of weeks.")
        }
    }

    // The older Special features now live here too.
    if (group == "Money") SpecialSections(setOf("price"))
    if (group == "People") SpecialSections(setOf("promise"))
    if (group == "Decide") SpecialSections(setOf("decision", "capsule"))

}

/** A row of chips that switches between groups of sections on a page. */
@Composable
internal fun GroupChips(names: List<String>, selected: String, onPick: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        names.forEach { name ->
            FilterChip(selected = selected == name, onClick = { onPick(name) }, label = { Text(name) })
        }
    }
}
