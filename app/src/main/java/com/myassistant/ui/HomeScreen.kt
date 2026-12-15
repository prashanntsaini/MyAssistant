package com.myassistant.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myassistant.R
import com.myassistant.agent.Attachment
import com.myassistant.data.Provider
import com.myassistant.device.LifeStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private class Suggestion(val title: String, val hint: String, val command: String)

/** Up to four things worth doing right now: what is overdue on you first, then what suits the time of day. */
private fun suggestionsFor(context: Context): List<Suggestion> {
    val out = mutableListOf<Suggestion>()
    runCatching {
        val life = LifeStore(context.applicationContext)
        life.peopleOverdue().firstOrNull()?.let {
            out += Suggestion("Call ${it.getString("name")}", "${life.personLate(it)} days overdue", "Who should I call?")
        }
        val waiting = life.list("habit2").count { life.habitStreak(it) > 0 && !life.habitState(it).startsWith("done") }
        if (waiting > 0) out += Suggestion("Finish your habits", "$waiting waiting today", "My habits")
        val ripe = life.worryRipe().size
        if (ripe > 0) out += Suggestion("Check your worries", "$ripe ready to review", "Which of my worries are ready to check?")
    }
    when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
        in 5..11 -> out += Suggestion("Plan my day", "Weather, calendar and reminders", "Good morning, how is my day?")
        in 18..23 -> out += Suggestion("Wrap up the day", "Mood and spending", "How was my mood this week?")
    }
    out += Suggestion("What can I spend today?", "From your monthly budget", "How much can I spend today?")
    out += Suggestion("Add to my shopping list", "Just say what to add", "Add milk to my shopping list")
    out += Suggestion("What can you do?", "A quick tour", "What can you do?")
    return out.distinctBy { it.title }.take(4)
}

private enum class InputMode { MIC, SEND, STOP }

@Composable
fun HomeScreen(
    viewModel: AssistantViewModel,
    onSettings: () -> Unit,
    onPermissions: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var typed by rememberSaveable { mutableStateOf("") }
    val busy = state.status != Status.IDLE
    val attachment by viewModel.attachment.collectAsStateWithLifecycle()
    val attachError by viewModel.attachError.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.attach(uri)
    }
    // The log is newest first; a chat reads oldest first.
    val chat = remember(state.entries) { state.entries.reversed() }
    val listState = rememberLazyListState()

    fun hasMic() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

    fun listen() { if (hasMic()) viewModel.listen() else onPermissions() }

    val liveOn by viewModel.liveActive.collectAsStateWithLifecycle()

    fun goLive() { if (hasMic()) viewModel.startLive() else onPermissions() }

    val sentFile by viewModel.sentFile.collectAsStateWithLifecycle()
    val unsent = attachment?.takeIf { it !== sentFile }

    fun send() {
        val text = typed.trim().ifEmpty { if (unsent != null) "Summarise this file" else "" }
        if (text.isNotEmpty() && !busy) {
            viewModel.submit(text)
            typed = ""
        }
    }

    // Items: one per chat turn, then the live turn, then a spacer. Always scroll to the spacer.
    LaunchedEffect(chat.size, state.status, state.partial.isNotEmpty()) {
        listState.animateScrollToItem(chat.size + 1)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.surfaceContainerLow)))
            .systemBarsPadding()
            .imePadding()
    ) {
        TopBar(
            selected = settings.orderedProviders().first(),
            modelEnabled = !busy,
            onPick = { p -> viewModel.update { it.select(p) } },
            canClear = chat.isNotEmpty() && !busy,
            onClear = viewModel::clearLog,
            onSettings = onSettings
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                itemsIndexed(chat) { index, entry ->
                    ChatTurn(
                        entry, animate = index == chat.lastIndex, motion = settings.visualAnimations,
                        onEdit = { typed = entry.command },
                        onRetry = if (busy) null else ({ viewModel.submit(entry.command) })
                    )
                }
                item { LiveTurn(state) }
                item { Spacer(Modifier.height(4.dp)) }
            }
            // After the list, so it sits on top and its rows get the taps.
            if (chat.isEmpty() && !busy) {
                EmptyState(settings.assistantName, settings.visualAnimations, onPick = { viewModel.submit(it) })
            }
        }
        if (!settings.enabled) {
            Note("Mevora is off. Turn it on in Settings.", error = false)
        }
        state.voiceNote?.let { Note(it, error = true) }
        attachError?.let { Note(it, error = true) }
        if (liveOn) LiveBar(onEnd = viewModel::stop)
        attachment?.let { file ->
            AttachChip(file, using = unsent == null, enabled = !busy, onRemove = viewModel::removeAttachment)
        }
        ChatInput(
            typed = typed,
            onTyped = { typed = it },
            mode = when {
                busy -> InputMode.STOP
                typed.isNotBlank() || unsent != null -> InputMode.SEND
                else -> InputMode.MIC
            },
            listening = state.status == Status.LISTENING,
            canAttach = !busy,
            canLive = !busy && !liveOn,
            onAttach = { picker.launch(arrayOf("*/*")) },
            onLive = ::goLive,
            onSend = ::send,
            onMic = ::listen,
            onStop = viewModel::stop,
            motion = settings.visualAnimations
        )
    }
}

@Composable
private fun Note(text: String, error: Boolean) {
    Text(
        text,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    )
}

private fun about(p: Provider) = when (p) {
    Provider.GEMINI -> "Fast everyday answers, reads photos and PDFs"
    Provider.GROQ -> "Quick chat and commands"
    Provider.OPENROUTER -> "Extra backup model"
    Provider.ULTRA -> "Best for hard questions, photos and PDFs"
}

/** The model on the left, new chat and settings on the right. Tapping the model opens a sheet with every model. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopBar(
    selected: Provider,
    modelEnabled: Boolean,
    onPick: (Provider) -> Unit,
    canClear: Boolean,
    onClear: () -> Unit,
    onSettings: () -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState()
    val scope = rememberCoroutineScope()
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AssistantOrb(22.dp, modifier = Modifier.padding(start = 8.dp))
        TextButton(onClick = { open = true }, enabled = modelEnabled) {
            Text(selected.label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Change model", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onClear, enabled = canClear) {
            Icon(Icons.Default.Add, contentDescription = "New chat")
        }
        IconButton(onClick = onSettings) {
            Icon(Icons.Default.Settings, contentDescription = "Settings")
        }
    }
    if (!open) return
    ModalBottomSheet(onDismissRequest = { open = false }, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
            Text("Choose a model", Modifier.padding(12.dp), style = MaterialTheme.typography.titleMedium)
            Provider.entries.forEach { p ->
                val chosen = p == selected
                Surface(
                    onClick = {
                        onPick(p)
                        // Let the sheet slide down before it is removed.
                        scope.launch { sheet.hide() }.invokeOnCompletion { open = false }
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = if (chosen) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(about(p), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (chosen) Icon(Icons.Default.Check, contentDescription = "Selected", modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyState(name: String, motion: Boolean, onPick: (String) -> Unit) {
    val context = LocalContext.current
    val greeting = when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }
    val suggestions = remember { suggestionsFor(context) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.Center
    ) {
        AssistantOrb(68.dp, modifier = Modifier.popIn(motion))
        Spacer(Modifier.height(22.dp))
        Text(
            greeting,
            modifier = Modifier.popIn(motion, 70),
            style = MaterialTheme.typography.headlineLarge.copy(brush = Brush.linearGradient(AuroraColors)),
            fontWeight = FontWeight.Bold
        )
        Text(
            "How can $name help?",
            modifier = Modifier.popIn(motion, 120),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(26.dp))
        suggestions.forEachIndexed { i, item ->
            val touch = remember { MutableInteractionSource() }
            Surface(
                onClick = { onPick(item.command) },
                interactionSource = touch,
                modifier = Modifier.popIn(motion, 180 + i * 70).fillMaxWidth().padding(bottom = 10.dp).pressBounce(touch, motion),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(Brush.linearGradient(AuroraColors), CircleShape))
                    Column(Modifier.padding(start = 14.dp)) {
                        Text(item.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        Text(item.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallIcon(painter: androidx.compose.ui.graphics.painter.Painter, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(36.dp)) {
        Icon(painter, contentDescription = label, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ChatTurn(entry: Entry, animate: Boolean, motion: Boolean, onEdit: () -> Unit, onRetry: (() -> Unit)?) {
    val fresh = remember(entry.at) { motion && animate && System.currentTimeMillis() - entry.at < 3_000 }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        entry.file?.let { SentFile(it) }
        if (entry.command.isNotEmpty()) {
            Box(Modifier.fillMaxWidth().popIn(fresh, fromX = 48f)) { UserBubble(entry.command) }
            // Retry only when nothing was done on the phone, so an expense or message is never repeated.
            val safe = entry.actions.all { it.startsWith("AI:") || it.startsWith("web_search") || it.startsWith("weather") }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                SmallIcon(rememberVectorPainter(Icons.Default.Edit), "Edit message", onClick = onEdit)
                if (safe && onRetry != null) SmallIcon(rememberVectorPainter(Icons.Default.Refresh), "Ask again", onClick = onRetry)
            }
        }
        Box(Modifier.fillMaxWidth().popIn(fresh, 120)) { AssistantText(entry.reply, entry.at, animate) }
    }
}

@Composable
private fun SentFile(file: Attachment) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { FileCard(file) }
}

private fun thumbnail(file: Attachment, sample: Int) = file.images.firstOrNull()?.let { url ->
    val bytes = Base64.decode(url.substringAfter(','), Base64.DEFAULT)
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
}

/** A picture thumbnail for photos and PDFs, or a name card for other files. */
@Composable
private fun FileCard(file: Attachment) {
    val picture = remember(file) { thumbnail(file, 4) }
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.widthIn(max = 200.dp).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            picture?.let {
                Image(it, contentDescription = file.name, modifier = Modifier.size(140.dp).clip(RoundedCornerShape(10.dp)),
                    contentScale = ContentScale.Crop)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(painterResource(R.drawable.ic_file), contentDescription = null, modifier = Modifier.size(16.dp))
                Text(file.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** The file waiting to be sent, or in use: a small chip with a close button. */
@Composable
private fun AttachChip(file: Attachment, using: Boolean, enabled: Boolean, onRemove: () -> Unit) {
    val picture = remember(file) { thumbnail(file, 8) }
    Surface(
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(Modifier.padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (picture != null) {
                Image(picture, contentDescription = null, modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
            } else {
                Icon(painterResource(R.drawable.ic_file), contentDescription = null, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.padding(horizontal = 10.dp).widthIn(max = 220.dp)) {
                Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                if (using) Text("In use for this chat", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onRemove, enabled = enabled) {
                Icon(Icons.Default.Close, contentDescription = "Remove file", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun UserBubble(text: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Box(
            Modifier
                .widthIn(max = 300.dp)
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomEnd = 6.dp, bottomStart = 22.dp))
                .background(Brush.linearGradient(listOf(AuroraBlue, AuroraViolet)))
        ) {
            SelectionContainer {
                Text(
                    text,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White
                )
            }
        }
    }
}

/** The reply as plain text, the way ChatGPT shows it. The newest one is typed out. */
@Composable
private fun AssistantText(text: String, at: Long, animate: Boolean) {
    val typeIt = remember(text) { animate && System.currentTimeMillis() - at < 3_000 }
    var shown by remember(text) { mutableIntStateOf(if (typeIt) 0 else text.length) }
    LaunchedEffect(text) {
        if (typeIt) {
            while (shown < text.length) {
                shown = minOf(text.length, shown + 3)
                delay(14)
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AssistantOrb(26.dp, active = shown < text.length, modifier = Modifier.padding(top = 3.dp))
        Column(Modifier.weight(1f)) {
            SelectionContainer {
                RichReply(text.take(shown))
            }
            if (shown >= text.length) {
                SaveCodeButtons(text)
                ReplyButtons(text)
            }
        }
    }
}

private val codeBlock = Regex("(?:File:[ \\t]*`?([\\w.\\-/]+)`?[^\\n]*\\n\\s*)?```[\\w+\\-]*\\n([\\s\\S]*?)```")

/** One button per code block: the owner chooses where the new or edited file is saved. */
@Composable
private fun SaveCodeButtons(reply: String) {
    val context = LocalContext.current
    var code by rememberSaveable { mutableStateOf("") }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(code.toByteArray()) }
        }.onFailure { android.widget.Toast.makeText(context, "Could not save the file.", android.widget.Toast.LENGTH_LONG).show() }
    }
    codeBlock.findAll(reply).forEachIndexed { i, match ->
        val name = match.groupValues[1].substringAfterLast('/').ifEmpty { "code${i + 1}.txt" }
        TextButton(onClick = { code = match.groupValues[2]; saver.launch(name) }) { Text("Save $name") }
    }
}

/** Normal text as it is, and code inside its own box that scrolls sideways. */
@Composable
private fun RichReply(text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        text.split("```").forEachIndexed { i, part ->
            if (i % 2 == 0) {
                if (part.isNotBlank()) Text(part.trim(), style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp))
            } else {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Text(
                            part.substringBefore('\n').trim().ifEmpty { "code" },
                            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            part.substringAfter('\n').trimEnd(),
                            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(12.dp),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

/** Copy or share a reply with one tap. The copy icon turns into a tick for a moment. */
@Composable
private fun ReplyButtons(reply: String) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }
    Row(Modifier.padding(top = 2.dp)) {
        SmallIcon(painterResource(if (copied) R.drawable.ic_check else R.drawable.ic_copy), if (copied) "Copied" else "Copy reply") {
            context.getSystemService(android.content.ClipboardManager::class.java)
                .setPrimaryClip(android.content.ClipData.newPlainText("Mevora", reply))
            copied = true
        }
        SmallIcon(painterResource(R.drawable.ic_share), "Share reply") {
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                .putExtra(android.content.Intent.EXTRA_TEXT, reply)
            context.startActivity(android.content.Intent.createChooser(send, "Share"))
        }
    }
}

/** What is happening right now: what you are saying, the question, and the status line. */
@Composable
private fun LiveTurn(state: HomeState) {
    if (state.status == Status.IDLE) return
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        state.file?.let { SentFile(it) }
        if (state.partial.isNotEmpty()) UserBubble(state.partial)
        state.question?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge)
        }
        if (state.status == Status.THINKING) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AssistantOrb(26.dp, active = true, modifier = Modifier.padding(top = 2.dp))
                ActivityIndicator(state.activity, state.status.label, Modifier.weight(1f))
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PulseDot()
                Text(
                    state.status.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Shown only while a live conversation is running. */
@Composable
private fun LiveBar(onEnd: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            PulseDot()
            Text("Live conversation", Modifier.weight(1f).padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onEnd) { Text("End") }
        }
    }
}

@Composable
private fun PulseDot() {
    val transition = rememberInfiniteTransition(label = "dot")
    val dotAlpha by transition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "dotAlpha"
    )
    Box(
        Modifier
            .size(10.dp)
            .graphicsLayer { alpha = dotAlpha }
            .background(MaterialTheme.colorScheme.primary, CircleShape)
    )
}

@Composable
private fun TypingDots() {
    val transition = rememberInfiniteTransition(label = "dots")
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { i ->
            val dotAlpha by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(500, delayMillis = i * 160), RepeatMode.Reverse),
                label = "dot$i"
            )
            Box(
                Modifier
                    .size(8.dp)
                    .graphicsLayer { alpha = dotAlpha }
                    .background(MaterialTheme.colorScheme.onSurface, CircleShape)
            )
        }
    }
}

@Composable
private fun PulseRing() {
    val transition = rememberInfiniteTransition(label = "ring")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100)),
        label = "ringProgress"
    )
    Box(
        Modifier
            .size(46.dp)
            .graphicsLayer {
                val s = 1f + progress * 0.55f
                scaleX = s
                scaleY = s
                alpha = 1f - progress
            }
            .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
    )
}

@Composable
private fun ChatInput(
    typed: String,
    onTyped: (String) -> Unit,
    mode: InputMode,
    listening: Boolean,
    canAttach: Boolean,
    canLive: Boolean,
    onAttach: () -> Unit,
    onLive: () -> Unit,
    onSend: () -> Unit,
    onMic: () -> Unit,
    onStop: () -> Unit,
    motion: Boolean
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 6.dp
    ) {
        Row(Modifier.padding(start = 4.dp, end = 7.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onAttach, enabled = canAttach) {
                Icon(painterResource(R.drawable.ic_attach), contentDescription = "Attach a file", modifier = Modifier.size(22.dp))
            }
            TextField(
                value = typed,
                onValueChange = onTyped,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Ask anything…") },
                singleLine = false,
                maxLines = 5,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    errorContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    errorIndicatorColor = Color.Transparent
                )
            )
            if (mode == InputMode.MIC && canLive) {
                IconButton(onClick = onLive) {
                    Icon(painterResource(R.drawable.ic_wave), contentDescription = "Start a live conversation", modifier = Modifier.size(22.dp))
                }
            }
            Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                if (listening) PulseRing()
                AnimatedContent(
                    targetState = mode,
                    transitionSpec = {
                        if (motion) (fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.6f)) togetherWith
                            (fadeOut(tween(100)) + scaleOut(tween(100), targetScale = 0.6f))
                        else fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    },
                    label = "action"
                ) { m ->
                    val touch = remember { MutableInteractionSource() }
                    Box(
                        Modifier
                            .size(42.dp)
                            .pressBounce(touch, motion)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(AuroraColors))
                            .clickable(
                                interactionSource = touch,
                                indication = androidx.compose.material3.ripple(),
                                onClick = when (m) {
                                    InputMode.MIC -> onMic
                                    InputMode.SEND -> onSend
                                    InputMode.STOP -> onStop
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        val on = Color.White
                        when (m) {
                            InputMode.MIC -> Icon(
                                painterResource(R.drawable.ic_mic),
                                contentDescription = "Speak",
                                tint = on,
                                modifier = Modifier.size(22.dp)
                            )
                            InputMode.SEND -> Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send",
                                tint = on,
                                modifier = Modifier.size(20.dp)
                            )
                            InputMode.STOP -> Box(
                                Modifier
                                    .size(14.dp)
                                    .background(on, RoundedCornerShape(3.dp))
                            )
                        }
                    }
                }
            }
        }
    }
}
