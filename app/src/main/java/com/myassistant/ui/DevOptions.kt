package com.myassistant.ui

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Slider
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.text.DecimalFormat
import java.util.Date
import java.util.Locale

private fun mb(bytes: Long): String = DecimalFormat("#,##0.#").format(bytes / 1048576.0) + " MB"

/** Everything a developer may want: live phone and app facts, switches that really change the app, and quick tools. */
@Composable
internal fun DeveloperOptions(viewModel: AssistantViewModel, versionName: String, versionCode: Long, onTurnOff: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("startup", Context.MODE_PRIVATE) }
    val s by viewModel.settings.collectAsStateWithLifecycle()
    val note by viewModel.modelNote.collectAsStateWithLifecycle()
    var refresh by remember { mutableIntStateOf(0) }
    var showSteps by remember { mutableStateOf(prefs.getBoolean("dev_steps", true)) }
    var typing by remember { mutableStateOf(prefs.getBoolean("dev_typing", true)) }

    // Read again each time Refresh is tapped.
    val live = remember(refresh) { readLive(context, viewModel, s.onDeviceModelPath) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Developer options", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(
            "Switches below change the app for real. The numbers are read from this phone right now.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Section("Switches")
        Toggle("Show thinking steps", "The step-by-step list while Mevora works on an answer", showSteps) {
            showSteps = it; prefs.edit().putBoolean("dev_steps", it).apply()
        }
        Toggle("Typing animation", "Typed-out look for replies that are not streamed", typing) {
            typing = it; prefs.edit().putBoolean("dev_typing", it).apply()
        }

        Section("Look")
        Choice("Accent colour", "Buttons, switches, sliders and your message bubbles", DevPrefs.accents.map { it.name }, DevPrefs.accent.value) { DevPrefs.accent.value = it }
        Choice("App theme", "Follow the phone, or force light or dark", listOf("Phone", "Light", "Dark"), DevPrefs.themeMode.value) { DevPrefs.themeMode.value = it }
        Toggle("Pure black background", "Dark mode only. Off gives a soft dark grey", DevPrefs.pureBlack.value) { DevPrefs.pureBlack.value = it }
        Choice("Corner roundness", "Buttons, cards and dialogs", listOf("Sharp", "Normal", "Round"), DevPrefs.corners.value) { DevPrefs.corners.value = it }
        SliderRow("Text size", "All text in the app", DevPrefs.textScale.value, 0.8f..1.4f, { "${(it * 100).toInt()}%" }) { DevPrefs.textScale.value = it }
        SliderRow("Display size", "Makes everything bigger or smaller", DevPrefs.uiScale.value, 0.85f..1.2f, { "${(it * 100).toInt()}%" }) { DevPrefs.uiScale.value = it }
        Choice("Font style", "Letter shapes of the whole app", DevPrefs.fontNames, DevPrefs.fontStyle.value) { DevPrefs.fontStyle.value = it }
        Toggle("Bold text", "Heavier letters everywhere", DevPrefs.boldText.value) { DevPrefs.boldText.value = it }
        SliderRow("Line spacing in replies", "Space between the lines of an answer", DevPrefs.lineSpacing.value, 0.8f..1.6f, { "${(it * 100).toInt()}%" }) { DevPrefs.lineSpacing.value = it }

        Section("Motion")
        Toggle("Appear animations", "Things rise and fade in when they show up", DevPrefs.animations.value) { DevPrefs.animations.value = it }
        Toggle("Press bounce", "Buttons shrink a little under your finger", DevPrefs.pressBounce.value) { DevPrefs.pressBounce.value = it }
        Toggle("Breathing mic button", "Slow pulse that invites a tap", DevPrefs.breathing.value) { DevPrefs.breathing.value = it }
        Choice("Orb spin", "How the Mevora orb moves", listOf("Still", "Normal", "Fast"), DevPrefs.orbSpeed.value) { DevPrefs.orbSpeed.value = it }
        SliderRow("Orb size", "The big orb on the empty chat screen", DevPrefs.orbScale.value, 0.6f..1.6f, { "${(it * 100).toInt()}%" }) { DevPrefs.orbScale.value = it }

        Section("Chat")
        Choice("Typing speed", "How fast a reply is typed out", listOf("Slow", "Normal", "Fast", "Instant"), DevPrefs.typingSpeed.value) { DevPrefs.typingSpeed.value = it }
        Toggle("Auto-scroll", "Follow the newest message by itself", DevPrefs.autoScroll.value) { DevPrefs.autoScroll.value = it }
        SliderRow("Chat text size", "Only the words inside messages", DevPrefs.chatTextScale.value, 0.8f..1.5f, { "${(it * 100).toInt()}%" }) { DevPrefs.chatTextScale.value = it }
        Toggle("Vibrate on send", "A small tap when you send a message", DevPrefs.sendHaptic.value) { DevPrefs.sendHaptic.value = it }
        SliderRow("Message bubble width", "Widest your bubble may get", DevPrefs.bubbleWidth.value.toFloat(), 200f..360f, { "${it.toInt()} dp" }) { DevPrefs.bubbleWidth.value = it.toInt() }
        Toggle("Reply buttons", "Copy, share, thumbs and read-aloud under answers", DevPrefs.replyButtons.value) { DevPrefs.replyButtons.value = it }

        Section("Screen and window")
        Toggle("Keep screen on", "The screen does not sleep while Mevora is open", DevPrefs.keepScreenOn.value) { DevPrefs.keepScreenOn.value = it }
        Toggle("Full screen", "Hides the status bar and the navigation bar", DevPrefs.immersive.value) { DevPrefs.immersive.value = it }
        Toggle("Block screenshots", "No screenshots or recording, and a blank preview in recent apps", DevPrefs.blockScreenshots.value) { DevPrefs.blockScreenshots.value = it }
        Choice("Rotation", "Lock the screen direction", listOf("Auto", "Portrait", "Landscape"), DevPrefs.orientation.value) { DevPrefs.orientation.value = it }
        SliderRow("Brightness in Mevora", "Left end follows the phone", DevPrefs.brightness.value, 0f..1f, { if (it < 0.05f) "Phone" else "${(it * 100).toInt()}%" }) { DevPrefs.brightness.value = it }
        Section("More look")
        SliderRow("Glass see-through", "How clear the glass cards are", DevPrefs.glassOpacity.value, 0f..2.5f, { "${(it * 100).toInt()}%" }) { DevPrefs.glassOpacity.value = it }
        Toggle("Glass edge", "Thin bright line around glass cards", DevPrefs.glassBorder.value) { DevPrefs.glassBorder.value = it }
        SliderRow("Letter spacing", "Space between letters, left end is original", DevPrefs.letterSpacing.value, 0f..2f, { "${"%.1f".format(it)} sp" }) { DevPrefs.letterSpacing.value = it }
        Choice("Light mode background", "Colour of the page in light mode", listOf("White", "Warm", "Cool"), DevPrefs.lightTone.value) { DevPrefs.lightTone.value = it }
        SliderRow("Message bubble roundness", "Corners of your bubble", DevPrefs.bubbleRadius.value.toFloat(), 4f..32f, { "${it.toInt()} dp" }) { DevPrefs.bubbleRadius.value = it.toInt() }
        Toggle("Bubble colour blend", "Off gives one flat colour", DevPrefs.bubbleGradient.value) { DevPrefs.bubbleGradient.value = it }
        Toggle("Orb uses accent colour", "Needs an accent colour other than Original", DevPrefs.orbAccent.value) { DevPrefs.orbAccent.value = it }
        SliderRow("Code text size", "Text inside code boxes", DevPrefs.codeTextScale.value, 0.7f..1.5f, { "${(it * 100).toInt()}%" }) { DevPrefs.codeTextScale.value = it }
        Choice("Chat font", "Font of chat messages only", listOf("Same") + DevPrefs.fontNames.drop(1), DevPrefs.chatFont.value) { DevPrefs.chatFont.value = it }
        SliderRow("Paragraph gap", "Space between parts of one answer", DevPrefs.paragraphGap.value.toFloat(), 0f..24f, { "${it.toInt()} dp" }) { DevPrefs.paragraphGap.value = it.toInt() }
        Toggle("Justified replies", "Straight edges on both sides of answers", DevPrefs.justifyReplies.value) { DevPrefs.justifyReplies.value = it }

        Section("More motion")
        Choice("Screen change", "Fade between screens", listOf("None", "Fast", "Normal", "Slow"), DevPrefs.transition.value) { DevPrefs.transition.value = it }
        Choice("Appear speed", "How quickly things rise in", listOf("Slow", "Normal", "Fast"), DevPrefs.appearSpeed.value) { DevPrefs.appearSpeed.value = it }
        SliderRow("Appear distance", "How far things travel when they show up", DevPrefs.appearDistance.value, 0f..80f, { "${it.toInt()} dp" }) { DevPrefs.appearDistance.value = it }
        SliderRow("Press bounce depth", "Lower means the button shrinks more", DevPrefs.bounceScale.value, 0.8f..0.99f, { "${(it * 100).toInt()}%" }) { DevPrefs.bounceScale.value = it }

        Section("More chat")
        Choice("Writing mark", "Shown while an answer is being written", listOf("Bar", "Dot", "Line", "None"), DevPrefs.streamCursor.value) { DevPrefs.streamCursor.value = it }
        Toggle("Orb beside replies", "The small orb next to each answer", DevPrefs.replyOrb.value) { DevPrefs.replyOrb.value = it }
        SliderRow("Reply orb size", "Size of that small orb", DevPrefs.replyOrbScale.value, 0.6f..1.6f, { "${(it * 100).toInt()}%" }) { DevPrefs.replyOrbScale.value = it }
        Toggle("My messages on the left", "Instead of the right side", DevPrefs.messagesLeft.value) { DevPrefs.messagesLeft.value = it }
        Toggle("Vibrate when reply is done", "A small tap after a typed-out answer", DevPrefs.replyHaptic.value) { DevPrefs.replyHaptic.value = it }

        Section("Home and keyboard")
        Toggle("Greeting", "Good morning, afternoon or evening on the empty screen", DevPrefs.showGreeting.value) { DevPrefs.showGreeting.value = it }
        SliderRow("Suggestion cards", "How many show on the empty screen", DevPrefs.suggestionCount.value.toFloat(), 0f..4f, { "${it.toInt()}" }) { DevPrefs.suggestionCount.value = Math.round(it) }
        SliderRow("Space between messages", "Gap between chat turns", DevPrefs.chatGap.value.toFloat(), 4f..40f, { "${it.toInt()} dp" }) { DevPrefs.chatGap.value = it.toInt() }
        Toggle("Capital letters", "Keyboard starts each sentence with a capital", DevPrefs.autoCapitalize.value) { DevPrefs.autoCapitalize.value = it }
        Toggle("Spelling correction", "Keyboard fixes words while you type", DevPrefs.autoCorrect.value) { DevPrefs.autoCorrect.value = it }
        SliderRow("Message box height", "Most lines before it scrolls", DevPrefs.inputMaxLines.value.toFloat(), 1f..12f, { "${it.toInt()}" }) { DevPrefs.inputMaxLines.value = Math.round(it) }
        Toggle("Enter key sends", "Off makes Enter start a new line", DevPrefs.enterSends.value) { DevPrefs.enterSends.value = it }

        Section("More window")
        Toggle("Hide status bar", "Only the top bar", DevPrefs.hideStatusBar.value) { DevPrefs.hideStatusBar.value = it }
        Toggle("Hide navigation bar", "Only the bottom bar", DevPrefs.hideNavBar.value) { DevPrefs.hideNavBar.value = it }
        Toggle("Show over lock screen", "Mevora can open without unlocking", DevPrefs.overLockScreen.value) { DevPrefs.overLockScreen.value = it }
        OutlinedButton(onClick = { DevPrefs.resetAll(); Toast.makeText(context, "All 55 customisations reset", Toast.LENGTH_SHORT).show() }) { Text("Reset all 55 customisations") }

        Section("This phone")
        live.phone.forEach { (k, v) -> Row2(k, v) }

        Section("This app")
        live.app.forEach { (k, v) -> Row2(k, v) }
        Row2("Version", "$versionName ($versionCode)")

        Section("Offline model (Mevora Nano)")
        live.model.forEach { (k, v) -> Row2(k, v) }
        if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Section("Memory, storage and network")
        live.system.forEach { (k, v) -> Row2(k, v) }

        Section("Chats")
        live.chats.forEach { (k, v) -> Row2(k, v) }

        Section("Tools")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { refresh++ }) { Text("Refresh numbers") }
            OutlinedButton(onClick = {
                val text = (live.phone + live.app + live.model + live.system + live.chats).joinToString("\n") { "${it.first}: ${it.second}" }
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Mevora debug info", text))
                Toast.makeText(context, "Debug info copied", Toast.LENGTH_SHORT).show()
            }) { Text("Copy debug info") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { viewModel.releaseModel(); refresh++; Toast.makeText(context, "Model unloaded from memory", Toast.LENGTH_SHORT).show() }) { Text("Unload model") }
            OutlinedButton(onClick = { viewModel.askDownload.value = true }) { Text("Show download popup") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                prefs.edit().putBoolean("asked", false).putBoolean("model_removed", false).apply()
                Toast.makeText(context, "First-start questions will be asked again", Toast.LENGTH_SHORT).show()
            }) { Text("Reset first start") }
            OutlinedButton(onClick = {
                runCatching { context.cacheDir.deleteRecursively() }
                refresh++
                Toast.makeText(context, "Cache cleared", Toast.LENGTH_SHORT).show()
            }) { Text("Clear cache") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                context.startActivity(
                    Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }) { Text("App info") }
            OutlinedButton(onClick = {
                runCatching {
                    context.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure { Toast.makeText(context, "Android developer options are not turned on", Toast.LENGTH_SHORT).show() }
            }) { Text("Android developer settings") }
        }
        TextButton(onClick = onTurnOff) { Text("Turn off developer options") }
    }
}

private class Live(
    val phone: List<Pair<String, String>>,
    val app: List<Pair<String, String>>,
    val model: List<Pair<String, String>>,
    val system: List<Pair<String, String>>,
    val chats: List<Pair<String, String>>
)

private fun readLive(context: Context, viewModel: AssistantViewModel, modelPath: String): Live {
    val phone = listOf(
        "Phone" to "${Build.MANUFACTURER} ${Build.MODEL}",
        "Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        "Chip" to (Build.HARDWARE.ifBlank { "unknown" }),
        "CPU type" to (Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"),
        "CPU cores" to Runtime.getRuntime().availableProcessors().toString(),
        "Screen" to context.resources.displayMetrics.let { "${it.widthPixels} x ${it.heightPixels} px, ${it.densityDpi} dpi" },
        "Language" to Locale.getDefault().toLanguageTag()
    )
    val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
    val app = listOf(
        "Package" to context.packageName,
        "Target API" to context.applicationInfo.targetSdkVersion.toString(),
        "Installed" to (info?.firstInstallTime?.let { Date(it).toString() } ?: "unknown"),
        "Updated" to (info?.lastUpdateTime?.let { Date(it).toString() } ?: "unknown"),
        "App memory in use" to mb(Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()),
        "App memory limit" to mb(Runtime.getRuntime().maxMemory()),
        "Running threads" to Thread.getAllStackTraces().size.toString()
    )
    val file = if (modelPath.isBlank()) null else File(modelPath)
    val model = listOf(
        "File" to (file?.name ?: "Not downloaded"),
        "Size" to (file?.takeIf { it.exists() }?.let { mb(it.length()) } ?: "-"),
        "Present on disk" to if (file?.exists() == true) "Yes" else "No",
        "Engine" to "MediaPipe LLM Inference",
        "Max tokens per answer" to "1280"
    )
    val am = context.getSystemService(ActivityManager::class.java)
    val mi = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
    val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
    val cm = context.getSystemService(ConnectivityManager::class.java)
    val caps = runCatching { cm?.getNetworkCapabilities(cm.activeNetwork) }.getOrNull()
    val net = when {
        caps == null -> "Offline"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
        else -> "Other"
    }
    val battery = context.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = battery?.let { it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / it.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1) }
    val temp = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)?.let { it / 10.0 }
    val system = listOf(
        "Phone RAM free" to "${mb(mi.availMem)} of ${mb(mi.totalMem)}",
        "Low memory" to if (mi.lowMemory) "Yes" else "No",
        "Storage free" to (stat?.let { mb(it.availableBytes) + " of " + mb(it.totalBytes) } ?: "unknown"),
        "Network" to net,
        "Battery" to (level?.let { "$it%" } ?: "unknown") + (temp?.let { ", $it °C" } ?: "")
    )
    val chats = listOf(
        "Separate chats saved" to viewModel.chatCount().toString(),
        "Messages saved" to viewModel.savedChats().toString(),
        "Chat file size" to mb(viewModel.chatFileBytes()),
        "App files folder" to mb(runCatching { context.filesDir.walkTopDown().filter { it.isFile }.sumOf { it.length() } }.getOrDefault(0L))
    )
    return Live(phone, app, model, system, chats)
}

@Composable
private fun Section(title: String) {
    Text(
        title.uppercase(), Modifier.padding(top = 10.dp),
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun Row2(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(label, Modifier.weight(0.45f), style = MaterialTheme.typography.bodyMedium)
        Text(
            value, Modifier.weight(0.55f), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun Toggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Choice(title: String, subtitle: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { i, name ->
                if (i == selected) Button(onClick = { onSelect(i) }) { Text(name) }
                else OutlinedButton(onClick = { onSelect(i) }) { Text(name) }
            }
        }
    }
}

@Composable
private fun SliderRow(title: String, subtitle: String, value: Float, range: ClosedFloatingPointRange<Float>, label: (Float) -> String, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(label(value), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onChange, valueRange = range)
    }
}
