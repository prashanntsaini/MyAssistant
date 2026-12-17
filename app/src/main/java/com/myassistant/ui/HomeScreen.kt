package com.myassistant.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myassistant.R
import com.myassistant.agent.Attachment
import com.myassistant.agent.MAX_ATTACHMENTS
import com.myassistant.data.Provider
import com.myassistant.device.LifeStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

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
    onPermissions: () -> Unit,
    onMenu: () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var typed by rememberSaveable { mutableStateOf("") }
    val busy = state.status != Status.IDLE
    val attachments by viewModel.attachments.collectAsStateWithLifecycle()
    val attaching by viewModel.attaching.collectAsStateWithLifecycle()
    val readingId by viewModel.readingId.collectAsStateWithLifecycle()
    val attachError by viewModel.attachError.collectAsStateWithLifecycle()
    // Photos, files and the camera share one limit: MAX_ATTACHMENTS in total.
    val room = MAX_ATTACHMENTS - attachments.size
    val photoPicker = rememberLauncherForActivityResult(
        remember(room) { ActivityResultContracts.PickMultipleVisualMedia(room.coerceIn(2, MAX_ATTACHMENTS)) }
    ) { uris -> viewModel.attachAll(uris) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        viewModel.attachAll(uris)
    }
    var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val uri = cameraUri
        cameraUri = null
        if (saved && uri != null) viewModel.attachAll(listOf(uri))
    }

    fun openCamera() {
        try {
            val folder = File(context.cacheDir, "camera").apply { mkdirs() }
            // Old pictures are cleaned away; the ones in use are from the last day.
            folder.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24 * 60 * 60 * 1000L }?.forEach { it.delete() }
            val uri = FileProvider.getUriForFile(context, context.packageName + ".files", File(folder, "photo_" + System.currentTimeMillis() + ".jpg"))
            cameraUri = uri
            camera.launch(uri)
        } catch (e: Exception) {
            cameraUri = null
            viewModel.attachError.value = "The camera could not be opened."
        }
    }
    // The log is newest first; a chat reads oldest first.
    val chat = remember(state.entries) { state.entries.reversed() }
    val listState = rememberLazyListState()

    fun hasMic() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

    fun listen() { if (hasMic()) viewModel.listen() else onPermissions() }

    val liveOn by viewModel.liveActive.collectAsStateWithLifecycle()

    fun goLive() { if (hasMic()) viewModel.startLive() else onPermissions() }

    val sentFiles by viewModel.sentFiles.collectAsStateWithLifecycle()
    // The list is replaced (never changed in place) on every change, so "not the same list" means "not sent yet".
    val unsent = attachments.takeIf { it.isNotEmpty() && it !== sentFiles }

    val sendView = androidx.compose.ui.platform.LocalView.current
    var kbOpen by remember { mutableStateOf(false) }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    fun send() {
        // The keyboard closes after sending and does not pop up again by itself.
        focusManager.clearFocus()
        kbOpen = false
        if (DevPrefs.sendHaptic.value) sendView.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
        val text = typed.trim().ifEmpty {
            when {
                unsent == null -> ""
                unsent.size > 1 -> "Summarise these files"
                else -> "Summarise this file"
            }
        }
        if (text.isNotEmpty() && !busy) {
            viewModel.submit(text)
            typed = ""
        }
    }

    val draft by viewModel.draft.collectAsStateWithLifecycle()
    draft?.let { d -> MessageDraftDialog(d) { text -> viewModel.finishDraft(text) } }

    // Items: one per chat turn, then the live turn, then a spacer. Always scroll to the spacer.
    LaunchedEffect(chat.size, state.status, state.partial.isNotEmpty()) {
        if (DevPrefs.autoScroll.value) listState.animateScrollToItem(chat.size + 1)
    }
    // While the phone model is writing, the page follows the newest words.
    LaunchedEffect(state.streaming.length / 40) {
        if (state.streaming.isNotEmpty() && DevPrefs.autoScroll.value) listState.scrollToItem(chat.size + 1)
    }

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
    ) {
        TopBar(
            selected = settings.orderedProviders().first(),
            offline = settings.offlineOnly,
            onOffline = {
                viewModel.update { it.copy(offlineOnly = true, onDeviceAi = true) }
                if (settings.onDeviceModelPath.isBlank()) viewModel.downloadOnDeviceModel()
            },
            modelEnabled = !busy,
            onPick = { p -> viewModel.update { it.select(p).copy(offlineOnly = false) } },
            canClear = chat.isNotEmpty() && !busy,
            onClear = viewModel::newChat,
            onSettings = onSettings,
            onMenu = onMenu
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(DevPrefs.chatGap.value.dp)
            ) {
                itemsIndexed(chat) { index, entry ->
                    ChatTurn(
                        entry, animate = index == chat.lastIndex, motion = settings.visualAnimations && !com.myassistant.data.Perf.lite,
                        onEdit = { typed = entry.command },
                        onRetry = if (busy) null else ({ viewModel.submit(entry.command) }),
                        onRead = { viewModel.toggleRead(entry.at, entry.reply) },
                        reading = readingId == entry.at
                    )
                }
                item { LiveTurn(state) }
                item { Spacer(Modifier.height(4.dp)) }
            }
            // After the list, so it sits on top and its rows get the taps.
            if (chat.isEmpty() && !busy) {
                EmptyState(settings.assistantName, settings.visualAnimations && !com.myassistant.data.Perf.lite, onPick = { viewModel.submit(it) })
            }
        }
        if (!settings.enabled) {
            Note("Mevora is off. Turn it on in Settings.", error = false)
        }
        state.voiceNote?.let { Note(it, error = true) }
        attachError?.let { Note(it, error = true) }
        if (attaching) Note("Adding files…", error = false)
        if (liveOn) LiveBar(onEnd = viewModel::stop)
        if (attachments.isNotEmpty()) {
            AttachStrip(
                attachments, using = unsent == null, enabled = !busy,
                onRemove = viewModel::removeAttachmentAt, onClear = viewModel::removeAttachment
            )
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
            canAttach = !busy && !attaching,
            attachCount = attachments.size,
            canLive = !busy && !liveOn,
            onCamera = ::openCamera,
            onPhotos = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onFiles = { filePicker.launch(arrayOf("*/*")) },
            onLive = ::goLive,
            onSend = ::send,
            onMic = ::listen,
            onStop = viewModel::stop,
            motion = settings.visualAnimations && !com.myassistant.data.Perf.lite,
            readOnlyInput = DevPrefs.customKeyboard.value,
            onFieldTap = { kbOpen = true }
        )
        if (DevPrefs.customKeyboard.value) {
            BackHandler(enabled = kbOpen) { kbOpen = false }
            AnimatedVisibility(
                visible = kbOpen,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut()
            ) {
                MevoraKeyboard(
                    text = typed,
                    onInsert = { typed += it },
                    onBackspace = { typed = backspaceOf(typed) },
                    onEnter = { if (DevPrefs.enterSends.value) send() else typed += "\n" },
                    onClear = { typed = "" },
                    onClose = { kbOpen = false }
                )
            }
        }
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

private fun icon(p: Provider) = when (p) {
    Provider.GEMINI -> "⚡"
    Provider.GROQ -> "🚀"
    Provider.OPENROUTER -> "🧩"
    Provider.ULTRA -> "💡"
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
    offline: Boolean,
    onOffline: () -> Unit,
    modelEnabled: Boolean,
    onPick: (Provider) -> Unit,
    canClear: Boolean,
    onClear: () -> Unit,
    onSettings: () -> Unit,
    onMenu: () -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState()
    val scope = rememberCoroutineScope()
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onMenu) {
            Icon(painterResource(R.drawable.ic_menu), contentDescription = "Chats", modifier = Modifier.size(22.dp))
        }
        TextButton(onClick = { open = true }, enabled = modelEnabled) {
            Text(if (offline) "Mevora Nano" else selected.label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Change model", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onClear, enabled = canClear) {
            Icon(painterResource(R.drawable.ic_plus), contentDescription = "New chat", modifier = Modifier.size(22.dp))
        }
        IconButton(onClick = onSettings) {
            Icon(Icons.Default.Settings, contentDescription = "Settings")
        }
    }
    if (!open) return
    ModalBottomSheet(onDismissRequest = { open = false }, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
            Text("Choose a model", Modifier.padding(12.dp), style = MaterialTheme.typography.titleMedium)
            Surface(
                onClick = { onOffline(); open = false },
                shape = RoundedCornerShape(14.dp),
                color = if (offline) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("📴", Modifier.padding(end = 14.dp), style = MaterialTheme.typography.titleLarge)
                    Column(Modifier.weight(1f)) {
                        Text("Mevora Nano", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text("Offline · runs on this phone, no internet", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (offline) Icon(Icons.Default.Check, contentDescription = "Selected", modifier = Modifier.size(20.dp))
                }
            }
            Provider.entries.forEach { p ->
                val chosen = !offline && p == selected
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
                        Text(icon(p), Modifier.padding(end = 14.dp), style = MaterialTheme.typography.titleLarge)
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
        AssistantOrb((68f * DevPrefs.orbScale.value).dp, modifier = Modifier.popIn(motion))
        Spacer(Modifier.height(22.dp))
        if (DevPrefs.showGreeting.value) Text(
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
        suggestions.take(DevPrefs.suggestionCount.value).forEachIndexed { i, item ->
            val touch = remember { MutableInteractionSource() }
            Surface(
                onClick = { onPick(item.command) },
                interactionSource = touch,
                modifier = Modifier.popIn(motion, 180 + i * 70).fillMaxWidth().padding(bottom = 10.dp).pressBounce(touch, motion),
                shape = RoundedCornerShape(18.dp),
                color = glassSurface(),
                border = glassBorder()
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
private fun SmallIcon(
    painter: androidx.compose.ui.graphics.painter.Painter, label: String, enabled: Boolean = true,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant, onClick: () -> Unit
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(30.dp)) {
        Icon(painter, contentDescription = label, modifier = Modifier.size(14.dp), tint = tint)
    }
}

@Composable
private fun ChatTurn(
    entry: Entry, animate: Boolean, motion: Boolean, onEdit: () -> Unit, onRetry: (() -> Unit)?,
    onRead: () -> Unit, reading: Boolean
) {
    val fresh = remember(entry.at) { motion && animate && System.currentTimeMillis() - entry.at < 3_000 }
    // Asking again is offered only when nothing was done on the phone, so an expense or message is never repeated.
    val safe = entry.actions.all { it.startsWith("AI:") || it.startsWith("web_search") || it.startsWith("weather") }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SentFiles(entry.files)
        if (entry.command.isNotEmpty()) {
            Box(Modifier.fillMaxWidth().popIn(fresh, fromX = 48f)) { UserBubble(entry.command) }
            val ctx = LocalContext.current
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                SmallIcon(painterResource(R.drawable.ic_copy_o), "Copy message") {
                    ctx.getSystemService(android.content.ClipboardManager::class.java)
                        .setPrimaryClip(android.content.ClipData.newPlainText("Mevora", entry.command))
                    android.widget.Toast.makeText(ctx, "Copied", android.widget.Toast.LENGTH_SHORT).show()
                }
                SmallIcon(rememberVectorPainter(Icons.Default.Edit), "Edit message", onClick = onEdit)
            }
        }
        Box(Modifier.fillMaxWidth().popIn(fresh && !entry.instant, 120)) {
            AssistantText(
                entry.reply, entry.at, animate && !entry.instant,
                onRegenerate = if (safe && entry.command.isNotEmpty()) onRetry else null,
                onRead = onRead, reading = reading
            )
        }
    }
}

/** What went with a message: one bigger card for a single file, a row of small cards that scrolls for several. */
@Composable
private fun SentFiles(files: List<Attachment>) {
    if (files.isEmpty()) return
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        if (files.size == 1) {
            FileCard(files[0], 140.dp)
        } else {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                files.forEach { FileCard(it, 96.dp) }
            }
        }
    }
}

private fun thumbnail(file: Attachment, sample: Int) = file.images.firstOrNull()?.let { url ->
    val bytes = Base64.decode(url.substringAfter(','), Base64.DEFAULT)
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
}

/** A picture thumbnail for photos and PDFs, or a name card for other files. */
@Composable
private fun FileCard(file: Attachment, thumb: Dp) {
    val picture = remember(file) { thumbnail(file, 4) }
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.widthIn(max = thumb + 16.dp).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            picture?.let {
                Image(it, contentDescription = file.name, modifier = Modifier.size(thumb).clip(RoundedCornerShape(10.dp)),
                    contentScale = ContentScale.Crop)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(painterResource(R.drawable.ic_file), contentDescription = null, modifier = Modifier.size(16.dp))
                Text(file.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** The files waiting to be sent, or in use: a count and a row of small chips, each with its own close button. */
@Composable
private fun AttachStrip(files: List<Attachment>, using: Boolean, enabled: Boolean, onRemove: (Int) -> Unit, onClear: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                (if (using) "In use for this chat" else "Attached") + "  ·  ${files.size} / $MAX_ATTACHMENTS",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (files.size > 1) {
                TextButton(onClick = onClear, enabled = enabled, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                    Text("Remove all", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(files) { index, file -> AttachChip(file, enabled) { onRemove(index) } }
        }
    }
}

@Composable
private fun AttachChip(file: Attachment, enabled: Boolean, onRemove: () -> Unit) {
    val picture = remember(file) { thumbnail(file, 8) }
    Surface(shape = RoundedCornerShape(14.dp), color = glassSurface(strong = true), border = glassBorder()) {
        Row(Modifier.padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (picture != null) {
                Image(picture, contentDescription = null, modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
            } else {
                Icon(painterResource(R.drawable.ic_file), contentDescription = null, modifier = Modifier.size(22.dp))
            }
            Text(
                file.name,
                modifier = Modifier.padding(horizontal = 10.dp).widthIn(max = 150.dp),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium
            )
            IconButton(onClick = onRemove, enabled = enabled, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Remove ${file.name}", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun UserBubble(text: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (DevPrefs.messagesLeft.value) Arrangement.Start else Arrangement.End) {
        val bubbleR = DevPrefs.bubbleRadius.value.dp
        Box(
            Modifier
                .widthIn(max = DevPrefs.bubbleWidth.value.dp)
                .clip(RoundedCornerShape(topStart = bubbleR, topEnd = bubbleR, bottomEnd = if (DevPrefs.messagesLeft.value) bubbleR else 6.dp, bottomStart = if (DevPrefs.messagesLeft.value) 6.dp else bubbleR))
                .background(Brush.linearGradient(DevPrefs.bubbleColors().toList()))
        ) {
            SelectionContainer {
                Text(
                    text,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                    style = DevPrefs.chatStyle(MaterialTheme.typography.bodyLarge),
                    color = Color.White
                )
            }
        }
    }
}

/** The reply as plain text, the way ChatGPT shows it. The newest one is typed out. */
@Composable
private fun AssistantText(
    text: String, at: Long, animate: Boolean,
    onRegenerate: (() -> Unit)? = null, onRead: (() -> Unit)? = null, reading: Boolean = false
) {
    val typingCtx = LocalContext.current
    val typingOn = remember { typingCtx.getSharedPreferences("startup", android.content.Context.MODE_PRIVATE).getBoolean("dev_typing", true) }
    val replyView = androidx.compose.ui.platform.LocalView.current
    val typeIt = remember(text) { typingOn && animate && System.currentTimeMillis() - at < 3_000 }
    var shown by remember(text) { mutableIntStateOf(if (typeIt) 0 else text.length) }
    LaunchedEffect(text) {
        if (typeIt) {
            while (shown < text.length) {
                shown = minOf(text.length, shown + DevPrefs.typeStep())
                delay(DevPrefs.typeDelay())
            }
            if (DevPrefs.replyHaptic.value) replyView.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (DevPrefs.replyOrb.value) AssistantOrb((26f * DevPrefs.replyOrbScale.value).dp, active = shown < text.length, modifier = Modifier.padding(top = 3.dp))
        Column(Modifier.weight(1f)) {
            SelectionContainer {
                RichReply(text.take(shown))
            }
            if (shown >= text.length) {
                SaveCodeButtons(text)
                if (DevPrefs.replyButtons.value) ReplyButtons(text, onRegenerate, onRead, reading)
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
    Column(verticalArrangement = Arrangement.spacedBy(DevPrefs.paragraphGap.value.dp)) {
        text.split("```").forEachIndexed { i, part ->
            if (i % 2 == 0) {
                if (part.isNotBlank()) Text(
                    part.trim(),
                    textAlign = if (DevPrefs.justifyReplies.value) androidx.compose.ui.text.style.TextAlign.Justify else androidx.compose.ui.text.style.TextAlign.Unspecified,
                    style = DevPrefs.chatStyle(MaterialTheme.typography.bodyLarge).copy(lineHeight = (25f * DevPrefs.lineSpacing.value * DevPrefs.chatTextScale.value).sp)
                )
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
                            style = MaterialTheme.typography.bodySmall.let { it.copy(fontFamily = FontFamily.Monospace, fontSize = it.fontSize * DevPrefs.codeTextScale.value) },
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

/** The row under a reply: copy, share, read aloud, like, dislike and answer again. */
@Composable
private fun ReplyButtons(reply: String, onRegenerate: (() -> Unit)?, onRead: (() -> Unit)?, reading: Boolean) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("reply_feedback", android.content.Context.MODE_PRIVATE) }
    val key = remember(reply) { "r" + reply.hashCode() }
    var rating by remember(reply) { mutableIntStateOf(prefs.getInt(key, 0)) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }
    val accent = MaterialTheme.colorScheme.primary
    val idle = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.padding(top = 2.dp)) {
        SmallIcon(painterResource(if (copied) R.drawable.ic_check else R.drawable.ic_copy_o), if (copied) "Copied" else "Copy reply") {
            context.getSystemService(android.content.ClipboardManager::class.java)
                .setPrimaryClip(android.content.ClipData.newPlainText("Mevora", reply))
            copied = true
        }
        SmallIcon(painterResource(R.drawable.ic_share_o), "Share reply") {
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                .putExtra(android.content.Intent.EXTRA_TEXT, reply)
            context.startActivity(android.content.Intent.createChooser(send, "Share"))
        }
        if (onRead != null) {
            SmallIcon(
                painterResource(if (reading) R.drawable.ic_stop_o else R.drawable.ic_play_o),
                if (reading) "Stop reading" else "Read aloud",
                tint = if (reading) accent else idle
            ) { onRead() }
        }
        SmallIcon(painterResource(R.drawable.ic_thumb_up_o), "Good answer", tint = if (rating == 1) accent else idle) {
            rating = if (rating == 1) 0 else 1
            prefs.edit().putInt(key, rating).apply()
        }
        SmallIcon(painterResource(R.drawable.ic_thumb_down_o), "Bad answer", tint = if (rating == -1) accent else idle) {
            rating = if (rating == -1) 0 else -1
            prefs.edit().putInt(key, rating).apply()
        }
        if (onRegenerate != null) SmallIcon(painterResource(R.drawable.ic_regen_o), "Answer again") { onRegenerate() }
    }
}

/** What is happening right now: what you are saying, the thinking steps, and the answer as it is being written. */
@Composable
private fun LiveTurn(state: HomeState) {
    if (state.status == Status.IDLE) return
    val context = LocalContext.current
    val showSteps = remember { context.getSharedPreferences("startup", android.content.Context.MODE_PRIVATE).getBoolean("dev_steps", true) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SentFiles(state.files)
        if (state.partial.isNotEmpty()) UserBubble(state.partial)
        state.question?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge)
        }
        if (state.status == Status.THINKING) {
            if (state.streaming.isEmpty()) {
                ThinkingSteps(state.activity, showSteps)
            } else {
                // The words appear as the model writes them.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (DevPrefs.replyOrb.value) AssistantOrb((26f * DevPrefs.replyOrbScale.value).dp, active = true, modifier = Modifier.padding(top = 3.dp))
                    Column(Modifier.weight(1f)) { RichReply(state.streaming + DevPrefs.cursorMark()) }
                }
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

/** What the assistant is doing, step by step: finished steps get a tick, the current one moves. */
@Composable
private fun ThinkingSteps(activity: String, show: Boolean) {
    val steps = remember { mutableStateListOf<String>() }
    LaunchedEffect(activity) {
        val now = activity.trim()
        if (now.isNotEmpty() && steps.lastOrNull() != now) steps.add(now)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AssistantOrb(22.dp, active = true)
            Text("Thinking", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            TypingDots()
        }
        if (show) {
            Column(Modifier.padding(start = 6.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                steps.forEachIndexed { i, step ->
                    val current = i == steps.lastIndex
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                            if (current) PulseDot()
                            else Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                        Text(
                            step,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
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
        Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            PulseDot()
            Text("Live", Modifier.weight(1f).padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium)
            Button(
                onClick = onEnd,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC43636), contentColor = Color.White)
            ) { Text("Stop") }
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

/** The popup over the attach button: Camera, Photos and Files, each with its icon in a round tile. */
@Composable
private fun AttachMenu(
    expanded: Boolean, onDismiss: () -> Unit, count: Int,
    onCamera: () -> Unit, onPhotos: () -> Unit, onFiles: () -> Unit
) {
    val full = count >= MAX_ATTACHMENTS
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.width(250.dp),
        offset = DpOffset(0.dp, (-4).dp),
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 0.dp,
        shadowElevation = 10.dp
    ) {
        if (count > 0) {
            Text(
                if (full) "Limit reached  ·  $count / $MAX_ATTACHMENTS" else "$count / $MAX_ATTACHMENTS added",
                modifier = Modifier.padding(start = 24.dp, end = 16.dp, top = 6.dp, bottom = 2.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AttachMenuItem(R.drawable.ic_camera, "Camera", !full) { onDismiss(); onCamera() }
        AttachMenuItem(R.drawable.ic_photo, "Photos", !full) { onDismiss(); onPhotos() }
        AttachMenuItem(R.drawable.ic_clip, "Files", !full) { onDismiss(); onFiles() }
    }
}

@Composable
private fun AttachMenuItem(icon: Int, label: String, enabled: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(24.dp))
                }
                Text(label, modifier = Modifier.padding(start = 20.dp), style = MaterialTheme.typography.titleMedium)
            }
        },
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 5.dp)
    )
}

@Composable
private fun ChatInput(
    typed: String,
    onTyped: (String) -> Unit,
    mode: InputMode,
    listening: Boolean,
    canAttach: Boolean,
    attachCount: Int,
    canLive: Boolean,
    onCamera: () -> Unit,
    onPhotos: () -> Unit,
    onFiles: () -> Unit,
    onLive: () -> Unit,
    onSend: () -> Unit,
    onMic: () -> Unit,
    onStop: () -> Unit,
    motion: Boolean,
    readOnlyInput: Boolean = false,
    onFieldTap: () -> Unit = {}
) {
    val fieldSource = remember { MutableInteractionSource() }
    LaunchedEffect(fieldSource, readOnlyInput) {
        if (readOnlyInput) fieldSource.interactions.collect {
            if (it is androidx.compose.foundation.interaction.FocusInteraction.Focus || it is androidx.compose.foundation.interaction.PressInteraction.Release) onFieldTap()
        }
    }
    // Like Claude: one rounded box. The words go on top, and the buttons sit in a row underneath.
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 0.dp
    ) {
        Column(Modifier.padding(start = 6.dp, end = 8.dp, top = 4.dp, bottom = 6.dp)) {
            TextField(
                value = typed,
                onValueChange = onTyped,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Ask anything…") },
                singleLine = false,
                readOnly = readOnlyInput,
                interactionSource = fieldSource,
                maxLines = DevPrefs.inputMaxLines.value,
                keyboardOptions = KeyboardOptions(
                    capitalization = if (DevPrefs.autoCapitalize.value) androidx.compose.ui.text.input.KeyboardCapitalization.Sentences else androidx.compose.ui.text.input.KeyboardCapitalization.None,
                    autoCorrectEnabled = DevPrefs.autoCorrect.value,
                    imeAction = if (DevPrefs.enterSends.value) ImeAction.Send else ImeAction.Default
                ),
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
            Row(Modifier.fillMaxWidth().padding(start = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }, enabled = canAttach, modifier = Modifier.size(40.dp)) {
                        Icon(painterResource(R.drawable.ic_plus), contentDescription = "Add photos or files", modifier = Modifier.size(24.dp))
                    }
                    AttachMenu(menu, { menu = false }, attachCount, onCamera, onPhotos, onFiles)
                }
                Spacer(Modifier.weight(1f))
                if (mode == InputMode.MIC && canLive) {
                    IconButton(onClick = onLive, modifier = Modifier.size(40.dp)) {
                        Icon(painterResource(R.drawable.ic_wave), contentDescription = "Start a live conversation", modifier = Modifier.size(22.dp))
                    }
                }
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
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
                        val fill = MaterialTheme.colorScheme.onSurface
                        val on = MaterialTheme.colorScheme.surface
                        Box(
                            Modifier
                                .size(38.dp)
                                .pressBounce(touch, motion)
                                .clip(CircleShape)
                                .background(fill)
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
                                    tint = on,
                                    modifier = Modifier.size(20.dp)
                                )
                                InputMode.SEND -> Icon(
                                    painterResource(R.drawable.ic_arrow_up),
                                    contentDescription = "Send",
                                    tint = on,
                                    modifier = Modifier.size(20.dp)
                                )
                                InputMode.STOP -> Box(
                                    Modifier
                                        .size(13.dp)
                                        .background(on, RoundedCornerShape(3.dp))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}


/** The message about to be sent: read it, copy it, change it, then Send or Cancel. */
@Composable
private fun MessageDraftDialog(draft: MessageDraft, onDone: (String?) -> Unit) {
    val context = LocalContext.current
    var text by remember(draft) { mutableStateOf(draft.text) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { onDone(null) },
        title = { Text("Send to ${draft.who}") },
        text = {
            androidx.compose.material3.OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3
            )
        },
        confirmButton = {
            TextButton(onClick = { onDone(text) }, enabled = text.isNotBlank()) { Text("Send") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    context.getSystemService(android.content.ClipboardManager::class.java)
                        .setPrimaryClip(android.content.ClipData.newPlainText("Mevora", text))
                    android.widget.Toast.makeText(context, "Copied", android.widget.Toast.LENGTH_SHORT).show()
                }) { Text("Copy") }
                TextButton(onClick = { onDone(null) }) { Text("Cancel") }
            }
        }
    )
}
