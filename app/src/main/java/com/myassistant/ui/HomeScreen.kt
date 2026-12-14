package com.myassistant.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.togetherWith
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.material3.TextButton
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.myassistant.agent.Attachment
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.myassistant.data.Provider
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myassistant.R
import kotlinx.coroutines.delay

private val suggestions = listOf(
    Triple("🌤️", "My day at a glance", "Good morning, how is my day?"),
    Triple("🛒", "Add to shopping list", "Add milk to my shopping list"),
    Triple("💸", "Track an expense", "I spent 50 rupees on tea"),
    Triple("✨", "What can you do?", "What can you do?")
)

private val brandBrush = Brush.linearGradient(listOf(Color(0xFF4285F4), Color(0xFF9B72CB), Color(0xFFD96570)))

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

    // The Haan / Nahi question is shown by the colourful assistant card (AssistantVisual), on every screen.

    fun listen() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) viewModel.listen() else onPermissions()
    }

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
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding()
            .imePadding()
    ) {
        TopBar(
            name = settings.assistantName,
            canClear = chat.isNotEmpty() && !busy,
            onClear = viewModel::clearLog,
            onSettings = onSettings
        )
        ModelPicker(
            selected = settings.orderedProviders().first(),
            enabled = !busy,
            onPick = { p -> viewModel.update { it.select(p) } }
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                itemsIndexed(chat) { index, entry ->
                    ChatTurn(
                        entry, settings.assistantName, animate = index == chat.lastIndex, motion = settings.visualAnimations,
                        onEdit = { typed = entry.command },
                        onRetry = if (busy) null else ({ viewModel.submit(entry.command) })
                    )
                }
                item { LiveTurn(state) }
                item { Spacer(Modifier.height(4.dp)) }
            }
            // After the list, so it sits on top and its buttons get the taps.
            if (chat.isEmpty() && !busy) {
                EmptyState(settings.assistantName, settings.visualAnimations, onPick = { viewModel.submit(it) })
            }
        }
        if (!settings.enabled) {
            Text(
                "Mevora is off. Turn it on in Settings.",
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        state.voiceNote?.let {
            Text(
                it,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        attachError?.let {
            Text(it, Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error)
        }
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !busy) { Text("📎 Add file") }
            if (unsent == null) attachment?.let { file ->
                Text("Using ${file.name}", Modifier.weight(1f), maxLines = 1, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = viewModel::removeAttachment, enabled = !busy) { Text("Remove") }
            }
        }
        unsent?.let { file ->
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                FileCard(file)
                TextButton(onClick = viewModel::removeAttachment, enabled = !busy) { Text("✕") }
            }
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
            onSend = ::send,
            onMic = ::listen,
            onStop = viewModel::stop,
            motion = settings.visualAnimations
        )
    }
}

private fun about(p: Provider) = when (p) {
    Provider.GEMINI -> "Fast everyday answers, reads photos and PDFs"
    Provider.GROQ -> "Quick chat and commands"
    Provider.OPENROUTER -> "Extra backup model"
    Provider.ULTRA -> "Best for hard questions, photos and PDFs"
}

/** The current model as a small pill. Tapping it slides up a sheet with every model. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelPicker(selected: Provider, enabled: Boolean, onPick: (Provider) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState()
    val scope = rememberCoroutineScope()
    val arrow by animateFloatAsState(if (open) 180f else 0f, label = "arrow")
    Surface(
        onClick = { open = true },
        enabled = enabled,
        modifier = Modifier.padding(horizontal = 16.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(selected.label, style = MaterialTheme.typography.labelLarge)
            Text("  ▾", modifier = Modifier.graphicsLayer { rotationZ = arrow })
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
                    shape = RoundedCornerShape(16.dp),
                    color = if (chosen) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(about(p), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (chosen) Text("✓", color = MaterialTheme.colorScheme.primary, fontSize = 18.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun TopBar(name: String, canClear: Boolean, onClear: () -> Unit, onSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 6.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            name,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
        IconButton(onClick = onClear, enabled = canClear) {
            Icon(Icons.Default.Add, contentDescription = "New chat")
        }
        IconButton(onClick = onSettings) {
            Icon(Icons.Default.Settings, contentDescription = "Settings")
        }
    }
}

@Composable
private fun EmptyState(name: String, motion: Boolean, onPick: (String) -> Unit) {
    val greeting = when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(12.dp))
        Box(Modifier.popIn(motion)) { Orb() }
        Spacer(Modifier.height(18.dp))
        Text(
            greeting,
            modifier = Modifier.popIn(motion, 90),
            style = MaterialTheme.typography.displaySmall.copy(brush = brandBrush, fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center
        )
        Text(
            "I'm $name. What shall we do today?",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        suggestions.chunked(2).forEachIndexed { row, pair ->
            Row(Modifier.popIn(motion, 180 + row * 90).fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { (icon, title, command) ->
                    val touch = remember { MutableInteractionSource() }
                    Surface(
                        onClick = { onPick(command) },
                        interactionSource = touch,
                        modifier = Modifier.weight(1f).pressBounce(touch, motion).border(1.dp, brandBrush, RoundedCornerShape(22.dp)),
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(icon, fontSize = 26.sp)
                            Text(title, style = MaterialTheme.typography.bodyMedium, minLines = 2)
                        }
                    }
                }
            }
        }
    }
}

/** A slowly breathing ball of colour with a soft glow around it. */
@Composable
private fun Orb() {
    val transition = rememberInfiniteTransition(label = "orb")
    val pulse by transition.animateFloat(
        initialValue = 0.9f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(1800), RepeatMode.Reverse),
        label = "pulse"
    )
    val turn by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing)),
        label = "turn"
    )
    Box(Modifier.size(130.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { scaleX = pulse; scaleY = pulse; alpha = 0.35f }
                .background(Brush.radialGradient(listOf(Color(0xFF9B72CB), Color.Transparent)), CircleShape)
        )
        Box(
            Modifier.size(78.dp)
                .graphicsLayer { scaleX = pulse; scaleY = pulse; rotationZ = turn }
                .background(brandBrush, CircleShape)
        )
    }
}

@Composable
private fun ChatTurn(entry: Entry, name: String, animate: Boolean, motion: Boolean, onEdit: () -> Unit, onRetry: (() -> Unit)?) {
    val fresh = remember(entry.at) { motion && animate && System.currentTimeMillis() - entry.at < 3_000 }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        entry.file?.let { SentFile(it) }
        if (entry.command.isNotEmpty()) {
            Box(Modifier.fillMaxWidth().popIn(fresh, fromX = 48f)) { UserBubble(entry.command) }
            // Retry only when nothing was done on the phone, so an expense or message is never repeated.
            val safe = entry.actions.all { it.startsWith("AI:") || it.startsWith("web_search") || it.startsWith("weather") }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onEdit) { Text("Edit") }
                if (safe && onRetry != null) TextButton(onClick = onRetry) { Text("Retry") }
            }
        }
        Box(Modifier.fillMaxWidth().popIn(fresh, 120)) { AssistantText(entry.reply, entry.at, name, animate) }
    }
}

@Composable
private fun SentFile(file: Attachment) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { FileCard(file) }
}

/** A picture thumbnail for photos and PDFs, or a name card for other files. */
@Composable
private fun FileCard(file: Attachment) {
    val picture = remember(file) {
        file.images.firstOrNull()?.let { url ->
            val bytes = Base64.decode(url.substringAfter(','), Base64.DEFAULT)
            val options = BitmapFactory.Options().apply { inSampleSize = 4 }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
        }
    }
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.widthIn(max = 180.dp).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            picture?.let {
                Image(it, contentDescription = file.name, modifier = Modifier.size(140.dp).clip(RoundedCornerShape(10.dp)),
                    contentScale = ContentScale.Crop)
            }
            Text("📄 ${file.name}", maxLines = 2, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun UserBubble(text: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomEnd = 6.dp, bottomStart = 22.dp),
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Text(
                text,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }
}

/** The reply as plain text next to a small avatar, the way ChatGPT and Gemini show it. The newest one is typed out. */
@Composable
private fun AssistantText(text: String, at: Long, name: String, animate: Boolean) {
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
        Avatar(name)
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
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth()
                ) {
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

/** Copy or share a reply with one tap. */
@Composable
private fun ReplyButtons(reply: String) {
    val context = LocalContext.current
    Row {
        TextButton(onClick = {
            context.getSystemService(android.content.ClipboardManager::class.java)
                .setPrimaryClip(android.content.ClipData.newPlainText("Mevora", reply))
        }) { Text("Copy") }
        TextButton(onClick = {
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                .putExtra(android.content.Intent.EXTRA_TEXT, reply)
            context.startActivity(android.content.Intent.createChooser(send, "Share"))
        }) { Text("Share") }
    }
}

@Composable
private fun Avatar(name: String) {
    Box(
        Modifier.size(28.dp).clip(CircleShape).background(brandBrush),
        contentAlignment = Alignment.Center
    ) {
        Text(
            name.trim().take(1).uppercase().ifEmpty { "J" },
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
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
            Text(
                it,
                modifier = Modifier.padding(start = 40.dp),
                style = MaterialTheme.typography.bodyLarge
            )
        }
        Row(
            Modifier.padding(start = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.status == Status.THINKING) TypingDots() else PulseDot()
            Text(
                state.status.label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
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
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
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
    onSend: () -> Unit,
    onMic: () -> Unit,
    onStop: () -> Unit,
    motion: Boolean
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(Modifier.padding(start = 6.dp, end = 7.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            TextField(
                value = typed,
                onValueChange = onTyped,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Ask or say anything") },
                singleLine = true,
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
            Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                if (listening) PulseRing()
                AnimatedContent(
                    targetState = mode,
                    transitionSpec = {
                        if (motion) (fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.5f)) togetherWith
                            (fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.5f))
                        else fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    },
                    label = "action"
                ) { m ->
                    val touch = remember { MutableInteractionSource() }
                    val container = when (m) {
                        InputMode.MIC -> MaterialTheme.colorScheme.primaryContainer
                        InputMode.SEND -> MaterialTheme.colorScheme.primary
                        InputMode.STOP -> MaterialTheme.colorScheme.onSurface
                    }
                    Box(
                        Modifier
                            .size(44.dp)
                            .breathe(motion && m == InputMode.MIC)
                            .pressBounce(touch, motion)
                            .clip(CircleShape)
                            .background(container)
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
                        when (m) {
                            InputMode.MIC -> Icon(
                                painterResource(R.drawable.ic_mic),
                                contentDescription = "Speak",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(24.dp)
                            )
                            InputMode.SEND -> Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Bhejo",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                            InputMode.STOP -> Box(
                                Modifier
                                    .size(14.dp)
                                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(3.dp))
                            )
                        }
                    }
                }
            }
        }
    }
}
