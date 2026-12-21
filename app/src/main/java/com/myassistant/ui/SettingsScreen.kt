package com.myassistant.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myassistant.control.UiPolicy
import com.myassistant.data.ActionSpeed
import com.myassistant.data.Perf
import com.myassistant.data.PerfMode
import com.myassistant.data.ReplyLanguage
import com.myassistant.data.ReplyLength
import com.myassistant.data.SpeakReplies
import com.myassistant.data.SpeedMode
import com.myassistant.data.GlowStyle
import com.myassistant.data.InAppGlow
import com.myassistant.data.GlowPalette
import com.myassistant.data.Provider
import com.myassistant.data.DEFAULT_LIVE_MODEL
import com.myassistant.data.LIVE_VOICES
import com.myassistant.data.Settings
import com.myassistant.data.VisualTheme
import com.myassistant.data.WakeEngineType
import com.myassistant.wake.VoskModel

private enum class Page(val title: String) {
    MAIN("Settings"),
    ASSISTANT("Assistant"),
    WAKE("Wake word"),
    VOICE("Voice and speech"),
    SPEED("Speed"),
    REPLIES("Replies"),
    LIVE("Live (realtime)"),
    LOOK("Look"),
    FONT("Font style"),
    KEYBOARD("Keyboard"),
    SCREEN("Screen control"),
    CONTACTS("Contacts"),
    PROXY("Server"),
    PRIVACY("Privacy"),
    ABOUT("About")
}

private class SettingItem(
    val section: String,
    val icon: ImageVector,
    val tint: Color,
    val title: String,
    val subtitle: String?,
    val value: String?,
    val keywords: String,
    val onClick: () -> Unit
)

/**
 * Settings in the style of Instagram's "Settings and activity": a search bar, small grey section titles,
 * one row per topic with an icon and an arrow. Each topic opens its own page (Wake word, API keys, ...).
 * Changes are saved when you leave a page or the app, so there is no Save button.
 */
@Composable
fun SettingsScreen(
    viewModel: AssistantViewModel,
    onBack: () -> Unit,
    onPermissions: () -> Unit,
    onVoice: () -> Unit,
    onSkills: () -> Unit,
    onLogs: () -> Unit
) {
    val saved by viewModel.settings.collectAsStateWithLifecycle()
    var draft by remember(saved) { mutableStateOf(saved) }
    val appContext = LocalContext.current
    val (versionName, versionCode) = remember {
        runCatching {
            val info = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
            val code = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(info)
            (info.versionName ?: "?") to code
        }.getOrDefault("?" to 0L)
    }
    remember { com.myassistant.data.ContactBook.init(appContext) }
    val bookContacts by com.myassistant.data.ContactBook.all.collectAsStateWithLifecycle()
    val initialWakeKey = remember { viewModel.wakeKey() }
    var wakeKey by remember { mutableStateOf(initialWakeKey) }
    var savedWakeKey by remember { mutableStateOf(initialWakeKey) }
    val initialProxyToken = remember { viewModel.proxyToken() }
    var proxyToken by remember { mutableStateOf(initialProxyToken) }
    var pageName by rememberSaveable { mutableStateOf(Page.MAIN.name) }
    var query by rememberSaveable { mutableStateOf("") }
    val page = Page.entries.firstOrNull { it.name == pageName } ?: Page.MAIN

    val commit: () -> Unit = {
        val edited = draft.copy(assistantName = draft.assistantName.trim().ifEmpty { "Mevora" })
        if (wakeKey != savedWakeKey) {
            viewModel.setWakeKey(wakeKey)
            savedWakeKey = wakeKey
        }
        // Only when the person changed it: the app may have made its own token since this screen opened.
        if (proxyToken != initialProxyToken) viewModel.setProxyToken(proxyToken)
        // Merged into the newest stored settings, so what Voice Studio and Skills saved meanwhile is kept.
        viewModel.update { latest ->
            edited.copy(
                useClonedVoice = latest.useClonedVoice,
                cloneVoiceId = latest.cloneVoiceId,
                voiceConsent = latest.voiceConsent,
                voiceModel = latest.voiceModel,
                voiceStability = latest.voiceStability,
                voiceSimilarity = latest.voiceSimilarity,
                disabledSkills = latest.disabledSkills
            )
        }
    }
    val latestCommit by rememberUpdatedState(commit)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { latestCommit() }
    DisposableEffect(Unit) { onDispose { latestCommit() } }

    BackHandler(enabled = page != Page.MAIN) {
        commit()
        pageName = Page.MAIN.name
    }

    fun open(target: Page) {
        pageName = target.name
    }

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
    ) {
        PageHeader(page.title, info = { if (page == Page.MAIN) InfoMenu(versionName) { open(Page.PRIVACY) } }) {
            if (page == Page.MAIN) {
                onBack()
            } else {
                commit()
                pageName = Page.MAIN.name
            }
        }
        if (page == Page.MAIN) {
            val items = listOf(
                SettingItem(
                    "Your assistant", Icons.Default.Person, IosBlue, "Assistant", "Name, personality, language",
                    draft.assistantName, "name personality language hindi english naam bhasha",
                ) { open(Page.ASSISTANT) },
                SettingItem(
                    "Your assistant", Icons.Default.Notifications, IosRed, "Wake word", "Wake it by saying \"Jarvis\"",
                    if (draft.wakeEnabled) "On" else "Off", "wake word vosk offline picovoice porcupine access key ppn hey jarvis",
                ) { open(Page.WAKE) },
                SettingItem(
                    "Your assistant", Icons.Default.Face, IosPink, "Voice and speech", "Voice, speed, pitch",
                    null, "voice awaaz speed pitch tts clone elevenlabs studio",
                ) { open(Page.VOICE) },
                SettingItem(
                    "Your assistant", Icons.Default.PlayArrow, IosOrange, "Speed", "Response speed, speaking, typing, performance",
                    draft.speedMode.label, "speed fast turbo slow quick jaldi tez performance lite response typing speaking rate effects blur battery",
                ) { open(Page.SPEED) },
                SettingItem(
                    "Your assistant", Icons.Default.Favorite, IosTeal, "Replies", "Language, length, emojis, read aloud",
                    draft.replyLanguage.label, "replies reply language hindi hinglish english length short detailed emoji read aloud silent speak jawab bhasha",
                ) { open(Page.REPLIES) },
                SettingItem(
                    "Your assistant", Icons.Default.Star, IosOrange, "Live (realtime)", "Talk freely, interrupt any time, screen control",
                    if (draft.liveDefault) "On" else "Off", "live realtime voice gemini interrupt screen share model awaaz baat",
                ) { open(Page.LIVE) },
                SettingItem(
                    "How you use ${draft.assistantName}", Icons.Default.Build, IosPurple, "Skills", "Notes, macros, reminders",
                    null, "skills notes macros reminders yaaddasht",
                ) { onSkills() },
                SettingItem(
                    "How you use ${draft.assistantName}", Icons.Default.Person, IosGreen, "Contacts", "People, nicknames, Instagram, WhatsApp, Telegram; import",
                    "${bookContacts.size}", "contacts people nickname instagram insta whatsapp telegram mobile number import vcf csv message bhejo dost",
                ) { open(Page.CONTACTS) },
                SettingItem(
                    "How you use ${draft.assistantName}", Icons.Default.Menu, IosGrey, "Action log", "What was heard, done and said",
                    null, "log history action itihas",
                ) { onLogs() },
                SettingItem(
                    "How you use ${draft.assistantName}", Icons.Default.CheckCircle, IosGreen, "Permissions", "Mic, contacts, overlay, accessibility",
                    null, "permissions wizard mic contacts overlay accessibility",
                ) { onPermissions() },
                SettingItem(
                    "Look and control", Icons.Default.Star, IosIndigo, "Look", "Glow, card, theme",
                    null, "look glow card theme animation orb",
                ) { open(Page.LOOK) },
                SettingItem(
                    "Look and control", Icons.Default.Create, IosPink, "Font style", "How all text looks",
                    DevPrefs.fontNames[DevPrefs.fontStyle.value.coerceIn(0, DevPrefs.fontNames.lastIndex)], "font style text letters size bold serif akshar",
                ) { open(Page.FONT) },
                SettingItem(
                    "Look and control", Icons.Default.Edit, IosGreen, "Keyboard", "Mevora's own keyboard, only inside the app",
                    if (DevPrefs.customKeyboard.value) "On" else "Off", "keyboard typing keys emoji haptic custom board",
                ) { open(Page.KEYBOARD) },
                SettingItem(
                    "Look and control", Icons.Default.Settings, IosTeal, "Screen control", "Apps where it can tap and type",
                    "${draft.allowedApps.size} apps", "screen control apps allowed accessibility dm follow limit cap",
                ) { open(Page.SCREEN) },
                SettingItem(
                    "Advanced", Icons.Default.Share, IosBlue, "Server", "Your access token. All API keys stay on the server",
                    if (proxyToken.isBlank()) "Add token" else "Added", "api key claude proxy server render token",
                ) { open(Page.PROXY) },
                SettingItem(
                    "Advanced", Icons.Default.Lock, IosGrey, "Privacy", "Where your data goes",
                    null, "privacy data gopniyata",
                ) { open(Page.PRIVACY) },
                SettingItem(
                    "Advanced", Icons.Default.Info, IosIndigo, "About ${draft.assistantName}", "Version, chats, dictionary",
                    "v$versionName", "about version chats dictionary vocabulary spelling clear history",
                ) { open(Page.ABOUT) }
            )
            MainPage(items, query, draft.assistantName, versionName, versionCode) { query = it }
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
              Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (page) {
                    Page.ASSISTANT -> AssistantPage(draft) { draft = it }
                    Page.WAKE -> WakePage(draft, wakeKey, { wakeKey = it }, viewModel) { draft = it }
                    Page.VOICE -> VoicePage(draft, viewModel, onVoice) { draft = it }
                    Page.SPEED -> SpeedPage(draft) { draft = it }
                    Page.REPLIES -> RepliesPage(draft) { draft = it }
                    Page.LIVE -> LivePage(draft) { draft = it }
                    Page.LOOK -> LookPage(draft, viewModel) { draft = it }
                    Page.FONT -> FontPage()
                    Page.KEYBOARD -> KeyboardPage()
                    Page.SCREEN -> ScreenPage(draft, viewModel) { draft = it }
                    Page.CONTACTS -> ContactsPage(draft) { draft = it }
                    Page.PROXY -> ProxyPage(draft, proxyToken, { proxyToken = it }) { draft = it }
                    Page.PRIVACY -> PrivacyPage()
                    Page.ABOUT -> AboutPage(viewModel, draft.assistantName, versionName, versionCode)
                    Page.MAIN -> Unit
                }
              }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

// ---- Instagram-style building blocks ----

@Composable
private fun PageHeader(title: String, info: @Composable () -> Unit = {}, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        info()
    }
}

@Composable
private fun MainPage(items: List<SettingItem>, query: String, name: String, versionName: String, versionCode: Long, onQuery: (String) -> Unit) {
    val q = query.trim().lowercase()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).glass(RoundedCornerShape(16.dp), strong = true),
            placeholder = { Text("Search") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent
            )
        )
        if (q.isEmpty()) {
            // Profile card, like the top of iPhone Settings.
            GlassGroup(Modifier.padding(top = 6.dp)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    AssistantOrb(size = 56.dp, active = false)
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text("Your personal assistant", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            val sections = items.map { it.section }.distinct()
            sections.forEach { section ->
                GroupTitle(section)
                GlassGroup {
                    val rows = items.filter { it.section == section }
                    rows.forEachIndexed { i, item ->
                        if (i > 0) GroupDivider()
                        GroupRow(item.icon, item.tint, item.title, item.subtitle, item.value, onClick = item.onClick)
                    }
                }
            }
        } else {
            val hits = items.filter {
                it.title.lowercase().contains(q) || it.keywords.contains(q) || it.subtitle.orEmpty().lowercase().contains(q)
            }
            GroupTitle("Results")
            if (hits.isEmpty()) {
                Text(
                    "Nothing found.",
                    modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                GlassGroup {
                    hits.forEachIndexed { i, item ->
                        if (i > 0) GroupDivider()
                        GroupRow(item.icon, item.tint, item.title, item.subtitle, item.value, onClick = item.onClick)
                    }
                }
            }
        }
        Text(
            "$name  \u2022  Version $versionName ($versionCode)",
            modifier = Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 32.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

@Composable
internal fun SwitchRow(title: String, subtitle: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = IosGreen, checkedThumbColor = Color.White, checkedBorderColor = Color.Transparent, uncheckedBorderColor = Color.Transparent)
        )
    }
}

@Composable
internal fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall)
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
}

// ---- The pages ----

@Composable
private fun FontPage() {
    Hint("Pick how text looks in the whole app. It changes at once.")
    Column(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp), strong = true).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("Aa", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
        Text("Mevora is ready. नमस्ते, kaise ho? 0123456789", style = MaterialTheme.typography.bodyLarge)
    }
    DevPrefs.fontNames.forEachIndexed { i, fontName ->
        val family = DevPrefs.fontFamilyOf(i) ?: androidx.compose.ui.text.font.FontFamily.Default
        val picked = DevPrefs.fontStyle.value == i
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(if (picked) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                .clickable { DevPrefs.fontStyle.value = i }
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Aa", Modifier.width(48.dp), style = MaterialTheme.typography.titleLarge.copy(fontFamily = family))
            Text(fontName, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge.copy(fontFamily = family))
            if (picked) Text("✓", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
    }
    Label("Text size  ${(DevPrefs.textScale.value * 100).toInt()}%")
    Slider(value = DevPrefs.textScale.value, onValueChange = { DevPrefs.textScale.value = it }, valueRange = 0.8f..1.4f)
    SwitchRow("Bold text", "Heavier letters everywhere", DevPrefs.boldText.value) { DevPrefs.boldText.value = it }
}

@Composable
private fun KeyboardPage() {
    Hint(
        "Mevora has its own keyboard. It opens only inside Mevora, when you tap the message box. " +
            "Every other app keeps your phone's normal keyboard."
    )
    SwitchRow("Mevora keyboard", "Off uses your phone's keyboard in the message box", DevPrefs.customKeyboard.value) { DevPrefs.customKeyboard.value = it }
    Label("Colours")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Glass", "Accent", "Solid").forEachIndexed { i, n ->
            FilterChip(selected = DevPrefs.keyStyle.value == i, onClick = { DevPrefs.keyStyle.value = i }, label = { Text(n) })
        }
    }
    Label("Key height  ${DevPrefs.keyHeight.value} dp")
    Slider(value = DevPrefs.keyHeight.value.toFloat(), onValueChange = { DevPrefs.keyHeight.value = Math.round(it) }, valueRange = 38f..60f)
    Label("Key roundness  ${DevPrefs.keyRadius.value} dp")
    Slider(value = DevPrefs.keyRadius.value.toFloat(), onValueChange = { DevPrefs.keyRadius.value = Math.round(it) }, valueRange = 4f..22f)
    SwitchRow("Vibrate on keys", "A small tap on every key", DevPrefs.keyHaptic.value) { DevPrefs.keyHaptic.value = it }
    SwitchRow("Number row", "Digits above the letters", DevPrefs.keyNumberRow.value) { DevPrefs.keyNumberRow.value = it }
    SwitchRow("Emoji key", "Smileys next to the comma", DevPrefs.keyEmoji.value) { DevPrefs.keyEmoji.value = it }
    Label("Try it")
    var demo by remember { mutableStateOf("") }
    Text(
        demo.ifEmpty { "Type here to test the keys…" },
        Modifier.fillMaxWidth().glass(RoundedCornerShape(14.dp), strong = true).padding(14.dp),
        style = MaterialTheme.typography.bodyLarge,
        color = if (demo.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    )
    MevoraKeyboard(
        text = demo,
        onInsert = { demo += it },
        onBackspace = { demo = backspaceOf(demo) },
        onEnter = { demo += "\n" },
        onClear = { demo = "" }
    )
    OutlinedButton(onClick = { DevPrefs.resetKeyboard() }, modifier = Modifier.fillMaxWidth()) { Text("Reset keyboard settings") }
}

@Composable
private fun AssistantPage(draft: Settings, onChange: (Settings) -> Unit) {
    SwitchRow("Assistant on", "No commands will run while off", draft.enabled) { onChange(draft.copy(enabled = it)) }
    Field("Assistant name", draft.assistantName) { onChange(draft.copy(assistantName = it)) }
    Field("Custom instructions (personality)", draft.personality) { onChange(draft.copy(personality = it)) }
    Label("I speak (speech recognition)")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("hi-IN" to "Hindi / Hinglish", "en-IN" to "English").forEach { (locale, label) ->
            FilterChip(
                selected = draft.speechLocale == locale,
                onClick = { onChange(draft.copy(speechLocale = locale)) },
                label = { Text(label) }
            )
        }
    }
}

@Composable
private fun WakePage(
    draft: Settings,
    wakeKey: String,
    onWakeKey: (String) -> Unit,
    viewModel: AssistantViewModel,
    onChange: (Settings) -> Unit
) {
    val context = LocalContext.current
    var note by remember { mutableStateOf("") }
    val model by VoskModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { VoskModel.refresh(context) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.importWakeWord(uri) { ok, message ->
                note = message
                if (ok) onChange(draft.copy(wakeCustomPpn = true))
            }
        }
    }
    Hint(
        "You can wake the assistant by saying \"Jarvis\" even when the app is closed or in the background. " +
            "The wake word does not work while the phone is locked (for safety). " +
            "Keeping the mic on uses a bit more battery, and a notification always shows."
    )
    SwitchRow("Wake word on", null, draft.wakeEnabled) { onChange(draft.copy(wakeEnabled = it)) }
    Label("Engine")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WakeEngineType.entries.forEach { type ->
            FilterChip(
                selected = draft.wakeEngine == type,
                onClick = { onChange(draft.copy(wakeEngine = type)) },
                label = { Text(type.label) }
            )
        }
    }
    if (draft.wakeEngine == WakeEngineType.OFFLINE) {
        Hint(
            "Runs fully on the phone without an account or key (Vosk). " +
                "A small model (about 40 MB) is downloaded once; no internet is needed after that. " +
                "Say: \"Jarvis\"."
        )
        when {
            model.ready -> Text("Model is ready.", color = MaterialTheme.colorScheme.primary)
            model.progress >= 0 -> {
                Label("Downloading… ${model.progress}%")
                LinearProgressIndicator(progress = { model.progress / 100f }, modifier = Modifier.fillMaxWidth())
            }
            else -> {
                if (model.error.isNotEmpty()) {
                    Text(model.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Button(onClick = { VoskModel.download(context) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Download model (40 MB)")
                }
            }
        }
    } else {
        Hint(
            "Runs on Picovoice Porcupine: detection is on the phone; internet is only needed to check the key. " +
                "Free AccessKey: console.picovoice.ai"
        )
        OutlinedTextField(
            value = wakeKey,
            onValueChange = onWakeKey,
            label = { Text("Picovoice AccessKey") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
    }
    Label("Sensitivity: ${"%.2f".format(draft.wakeSensitivity)}")
    Slider(value = draft.wakeSensitivity, onValueChange = { onChange(draft.copy(wakeSensitivity = it)) }, valueRange = 0.1f..0.95f)
    Hint(
        if (draft.wakeEngine == WakeEngineType.OFFLINE) {
            "Higher = faster, but more false triggers. Below 0.35 it waits for the whole word (slower but reliable)."
        } else {
            "Higher = more responsive, but more false triggers."
        }
    )
    if (draft.wakeEngine == WakeEngineType.PICOVOICE) {
        Label("Wake word")
        Text(
            if (draft.wakeCustomPpn) "Your own .ppn file" else "Built-in \"Jarvis\"",
            style = MaterialTheme.typography.bodyLarge
        )
        Hint("To use your assistant's name, create an Android .ppn at console.picovoice.ai and choose it here.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Choose .ppn file") }
            if (draft.wakeCustomPpn) {
                TextButton(onClick = {
                    viewModel.removeWakeWord()
                    onChange(draft.copy(wakeCustomPpn = false))
                }) { Text("Remove") }
            }
        }
        if (note.isNotEmpty()) Hint(note)
    }
}

@Composable
private fun VoicePage(draft: Settings, viewModel: AssistantViewModel, onVoice: () -> Unit, onChange: (Settings) -> Unit) {
    var showVoices by remember { mutableStateOf(false) }
    var voices by remember { mutableStateOf(viewModel.voiceChoices()) }
    Hint("These are your phone's text-to-speech voices, used when the cloned voice is off or unavailable.")
    Button(onClick = onVoice, modifier = Modifier.fillMaxWidth()) {
        Text(if (draft.cloneVoiceId.isBlank()) "Voice Studio: create your voice" else "Voice Studio: my cloned voice")
    }
    Label("Speed: ${"%.1f".format(draft.ttsRate)}x")
    Slider(value = draft.ttsRate, onValueChange = { onChange(draft.copy(ttsRate = it)) }, valueRange = 0.5f..2.0f)
    Label("Pitch: ${"%.1f".format(draft.ttsPitch)}")
    Slider(value = draft.ttsPitch, onValueChange = { onChange(draft.copy(ttsPitch = it)) }, valueRange = 0.5f..2.0f)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            voices = viewModel.voiceChoices()
            showVoices = !showVoices
        }) { Text(if (showVoices) "Awaazein chhupao" else "Choose voice") }
        Button(onClick = { viewModel.testVoice(draft.ttsVoice, draft.ttsRate, draft.ttsPitch) }) { Text("Sunke dekho") }
    }
    Hint(
        "Current: " + (voices.firstOrNull { it.name == draft.ttsVoice }?.label ?: if (draft.ttsVoice.isEmpty()) "phone default voice" else draft.ttsVoice)
    )
    if (!showVoices) return
    if (voices.isEmpty()) {
        Hint("No voices found. Install English voice data in phone Settings > Text-to-speech, then try again.")
    }
    Text(
        "Default (phone khud chune)",
        Modifier.fillMaxWidth().clickable { onChange(draft.copy(ttsVoice = "")) }.padding(vertical = 8.dp),
        color = if (draft.ttsVoice.isEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    )
    voices.forEach { voice ->
        Text(
            voice.label,
            Modifier.fillMaxWidth().clickable { onChange(draft.copy(ttsVoice = voice.name)) }.padding(vertical = 8.dp),
            color = if (draft.ttsVoice == voice.name) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}

/** One row of choice chips that scrolls sideways on a narrow phone. */
@Composable
internal fun <T> ChipRow(options: List<T>, selected: (T) -> Boolean, label: (T) -> String, onPick: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(selected = selected(option), onClick = { onPick(option) }, label = { Text(label(option)) })
        }
    }
}

@Composable
private fun SpeedPage(draft: Settings, onChange: (Settings) -> Unit) {
    val context = LocalContext.current
    remember { Perf.init(context) }
    Hint("Pick a ready-made profile, or tune each part below. Changes apply from the next message.")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        androidx.compose.material3.Button(onClick = {
            DevPrefs.typingSpeed.value = 3
            onChange(draft.copy(speedMode = SpeedMode.TURBO, replyLength = ReplyLength.NORMAL, actionSpeed = ActionSpeed.FAST, quickTasks = true, preConnect = true))
        }) { Text("Fastest") }
        androidx.compose.material3.OutlinedButton(onClick = {
            DevPrefs.typingSpeed.value = 2
            onChange(draft.copy(speedMode = SpeedMode.BALANCED, replyLength = ReplyLength.NORMAL, actionSpeed = ActionSpeed.FAST))
        }) { Text("Everyday") }
        androidx.compose.material3.OutlinedButton(onClick = {
            DevPrefs.typingSpeed.value = 1
            onChange(draft.copy(speedMode = SpeedMode.DEEP, replyLength = ReplyLength.DETAILED, actionSpeed = ActionSpeed.NORMAL))
        }) { Text("Thorough") }
    }
    Label("Response speed")
    ChipRow(SpeedMode.entries, { draft.speedMode == it }, { it.label }) { onChange(draft.copy(speedMode = it)) }
    Hint(draft.speedMode.hint + ". " + when (draft.speedMode) {
        SpeedMode.TURBO -> "The quickest model is asked first, a slow one is skipped after ${draft.speedMode.timeoutSec} seconds."
        SpeedMode.BALANCED -> "Your model order is kept; a slow one is skipped after ${draft.speedMode.timeoutSec} seconds."
        SpeedMode.DEEP -> "Your model order is kept and each model gets up to ${draft.speedMode.timeoutSec} seconds."
    })
    Label("Reply length")
    ChipRow(ReplyLength.entries, { draft.replyLength == it }, { it.label }) { onChange(draft.copy(replyLength = it)) }
    SwitchRow("Quick tasks", "Alarm, timer, volume, Wi-Fi, lists and more run at once with no AI wait", draft.quickTasks) {
        onChange(draft.copy(quickTasks = it))
    }
    SwitchRow("Get ready early", "Wakes the server and loads the phone's own AI when you open the app, so the first answer does not wait", draft.preConnect) {
        onChange(draft.copy(preConnect = it))
    }

    Label("Speaking speed: ${"%.2f".format(draft.ttsRate)}x")
    ChipRow(listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f), { kotlin.math.abs(draft.ttsRate - it) < 0.01f }, { "${it}x" }) { onChange(draft.copy(ttsRate = it)) }
    Slider(value = draft.ttsRate, onValueChange = { onChange(draft.copy(ttsRate = it)) }, valueRange = 0.5f..2.0f)
    Label("Typing speed of replies")
    ChipRow(listOf("Slow", "Normal", "Fast", "Instant").withIndex().toList(), { DevPrefs.typingSpeed.value == it.index }, { it.value }) { DevPrefs.typingSpeed.value = it.index }
    Label("Action speed (taps and scrolls in other apps)")
    ChipRow(ActionSpeed.entries, { draft.actionSpeed == it }, { it.label }) { onChange(draft.copy(actionSpeed = it)) }

    Label("Visual effects")
    ChipRow(PerfMode.entries, { draft.perfMode == it }, { it.label }) { onChange(draft.copy(perfMode = it)) }
    Hint(
        "This phone: ${Perf.describe()}. " + when (draft.perfMode) {
            PerfMode.AUTO -> if (Perf.lite) "Auto chose Lite: no blur and fewer animations, so it stays smooth."
            else "Auto chose Full effects. Phones with little memory switch to Lite by themselves."
            PerfMode.FULL -> "Blur and animations are always on."
            PerfMode.LITE -> "Blur and animations are off. Best for older phones and for saving battery."
        }
    )
}

@Composable
private fun RepliesPage(draft: Settings, onChange: (Settings) -> Unit) {
    Label("Reply language")
    ChipRow(ReplyLanguage.entries, { draft.replyLanguage == it }, { it.label }) { onChange(draft.copy(replyLanguage = it)) }
    Hint("Auto answers in the language you use. Hinglish is Hindi in roman letters.")
    Label("Reply length")
    ChipRow(ReplyLength.entries, { draft.replyLength == it }, { it.label }) { onChange(draft.copy(replyLength = it)) }
    Hint("Short: one or two sentences. Normal: follows the speed mode. Detailed: full explanations.")
    SwitchRow("Emojis in replies", "Off keeps every reply plain text", draft.emojis) { onChange(draft.copy(emojis = it)) }
    Label("Read replies aloud")
    ChipRow(SpeakReplies.entries, { draft.speakReplies == it }, { it.label }) { onChange(draft.copy(speakReplies = it)) }
    Hint("\"Only after I speak\" keeps answers to typed messages silent, which is handy in meetings and at night.")
    OutlinedButton(onClick = {
        onChange(draft.copy(replyLanguage = ReplyLanguage.AUTO, replyLength = ReplyLength.NORMAL, emojis = true, speakReplies = SpeakReplies.VOICE_ONLY))
    }, modifier = Modifier.fillMaxWidth()) { Text("Reset reply settings") }
}

@Composable
private fun LivePage(draft: Settings, onChange: (Settings) -> Unit) {
    Hint(
        "Live is a real conversation, like a phone call: you speak, the assistant answers at once, and you can " +
            "talk over it. While you talk it can open apps, read the screen, tap and type for you. " +
            "It needs your token in Settings > Server (or a Gemini key on this phone)."
    )
    SwitchRow(
        "Mic button starts Live", "Mic button, floating bubble and wake word start a live conversation. Off = the old one-command mode.",
        draft.liveDefault
    ) { onChange(draft.copy(liveDefault = it)) }
    SwitchRow(
        "Share my screen", "While live, a small picture of the screen goes up about once a second so it can see what you see. " +
            "Banking, payment, messages, password and system screens are never sent. Needs Accessibility (Android 11+).",
        draft.liveScreenShare
    ) { onChange(draft.copy(liveScreenShare = it)) }
    SwitchRow(
        "Stay live in chats", "While WhatsApp, Telegram or Instagram is in front, Live keeps listening for much longer (10 minutes of quiet instead of 90 seconds), " +
            "so you can message, read replies and go on without starting again. It still ends when you say bye.",
        draft.liveStayInChats
    ) { onChange(draft.copy(liveStayInChats = it)) }
    SwitchRow(
        "Say bye after a YouTube video starts", "When a YouTube video begins playing, Live says a short goodbye and ends, so it does not talk over the video.",
        draft.liveByeAfterVideo
    ) { onChange(draft.copy(liveByeAfterVideo = it)) }
    val store = (androidx.compose.ui.platform.LocalContext.current.applicationContext as com.myassistant.App).settings
    var ownKey by remember { mutableStateOf(store.key(com.myassistant.data.Provider.GEMINI)) }
    OutlinedTextField(
        value = ownKey,
        onValueChange = { ownKey = it; store.setKey(com.myassistant.data.Provider.GEMINI, it) },
        label = { Text("My Gemini API key (fastest)") },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth()
    )
    Hint("With your own key, Live connects straight to Google without the server. Stored encrypted on this phone.")
    Label("Voice")
    LIVE_VOICES.chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { v ->
                if (v == draft.liveVoice) Button(onClick = { onChange(draft.copy(liveVoice = v)) }) { Text(v) }
                else OutlinedButton(onClick = { onChange(draft.copy(liveVoice = v)) }) { Text(v) }
            }
        }
    }
    Field("Live model", draft.liveModel) { onChange(draft.copy(liveModel = it.trim())) }
    Hint("Only change this if Google renames the realtime model. Leave it empty to go back to $DEFAULT_LIVE_MODEL.")
    Hint(
        "Tip: use earphones for the best interruption. On a loudspeaker the phone cancels its own voice, but some phones do it badly. " +
            "Screen control still follows the app list in Settings > Screen control (or \"Control every app\")."
    )
}

@Composable
private fun LookPage(draft: Settings, viewModel: AssistantViewModel, onChange: (Settings) -> Unit) {
    Hint(
        "Over other apps, a glow and a small card show while the assistant listens, thinks or speaks. " +
            "To show over other apps, turn on Accessibility or \"Display over other apps\". " +
            "Inside Mevora the normal screen stays; choose below how long the glow shows there."
    )
    Label("Inside the app")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        InAppGlow.entries.forEach { mode ->
            FilterChip(
                selected = draft.inAppGlow == mode,
                onClick = { onChange(draft.copy(inAppGlow = mode)) },
                label = { Text(mode.label) }
            )
        }
    }
    Label("Glow colours")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GlowPalette.entries.forEach { palette ->
            FilterChip(
                selected = draft.glowPalette == palette,
                onClick = { onChange(draft.copy(glowPalette = palette)) },
                label = { Text(palette.label) }
            )
        }
    }
    Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        draft.glowPalette.colors(draft.glowHue).forEach { color ->
            Box(Modifier.size(28.dp).background(Color(color), CircleShape))
        }
    }
    if (draft.glowPalette == GlowPalette.CUSTOM) {
        Label("Colour: ${"%.0f".format(draft.glowHue)}")
        Slider(value = draft.glowHue, onValueChange = { onChange(draft.copy(glowHue = it)) }, valueRange = 0f..360f)
    }
    Label("Style")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GlowStyle.entries.forEach { style ->
            FilterChip(
                selected = draft.glowStyle == style,
                onClick = { onChange(draft.copy(glowStyle = style)) },
                label = { Text(style.label) }
            )
        }
    }
    Label("Glow intensity: ${"%.0f".format(draft.glowIntensity * 100)}%")
    Slider(value = draft.glowIntensity, onValueChange = { onChange(draft.copy(glowIntensity = it)) }, valueRange = 0.3f..1.0f)
    SwitchRow("Animation on", "Off = less motion", draft.visualAnimations) { onChange(draft.copy(visualAnimations = it)) }
    SwitchRow("Show my words on screen", null, draft.showWords) { onChange(draft.copy(showWords = it)) }
    Label("Theme")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VisualTheme.entries.forEach { theme ->
            FilterChip(
                selected = draft.visualTheme == theme,
                onClick = { onChange(draft.copy(visualTheme = theme)) },
                label = { Text(theme.label) }
            )
        }
    }
    Button(onClick = { viewModel.previewVisual(draft) }, modifier = Modifier.fillMaxWidth()) {
        Text("Preview (each state for 2 seconds)")
    }
    Hint("Preview shows Listening, Thinking, Speaking, Yes/No and Error one after another.")
}

@Composable
private fun ScreenPage(draft: Settings, viewModel: AssistantViewModel, onChange: (Settings) -> Unit) {
    val context = LocalContext.current
    val modelNote by viewModel.modelNote.collectAsStateWithLifecycle()
    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.importOnDeviceModel(uri) { path -> onChange(draft.copy(onDeviceModelPath = path, onDeviceAi = true)) }
        }
    }
    SwitchRow("Floating button", "A small colourful orb over other apps. Long press it and drag it onto the X to remove it; turn it on again here", draft.floatingBubble) {
        onChange(draft.copy(floatingBubble = it))
    }
    SwitchRow("Hands-free", "Keep listening after each command until you say stop", draft.handsFree) {
        onChange(draft.copy(handsFree = it))
    }
    SwitchRow("Quick tasks", "Alarm, timer, reminder, volume, brightness, Wi-Fi, lists and spending run at once, with no AI wait and no request used", draft.quickTasks) {
        onChange(draft.copy(quickTasks = it))
    }
    SwitchRow("Quiet quick tasks", "Confirm quick tasks on screen only, without speaking, so nothing interrupts what you are doing", draft.quickQuiet) {
        onChange(draft.copy(quickQuiet = it))
    }
    SwitchRow("Quick tasks in background", "Small jobs finish silently in the background: no glow, no voice, only a small message at the bottom", draft.quickBackground) {
        onChange(draft.copy(quickBackground = it))
    }
    SwitchRow("Small AI on this phone", "A small AI on the phone. It downloads by itself (Wi-Fi or mobile data, about 550 MB) and works only when the online AI cannot be reached: it then does simple tasks and writes full answers without internet", draft.onDeviceAi) {
        onChange(draft.copy(onDeviceAi = it))
    }
    val modelName = draft.onDeviceModelPath.substringAfterLast('/')
    Hint(
        if (modelName.isBlank()) "No model on this phone yet. Tap Download below, or choose your own MediaPipe .task file. Until then the built-in rules are used."
        else "Model: $modelName"
    )
    if (modelName.isBlank()) {
        androidx.compose.material3.Button(onClick = { viewModel.downloadOnDeviceModel() }) { Text("Download model (about 550 MB)") }
        Hint("Works on Wi-Fi and mobile data (uses about 550 MB). It downloads inside the app, switches the small AI on and needs no file picking. Free Qwen 2.5 0.5B model (Apache-2.0 licence).")
        if (modelNote.startsWith("Downloading") || modelNote.startsWith("Starting")) {
            androidx.compose.material3.OutlinedButton(onClick = { viewModel.cancelModelDownload() }) { Text("Cancel download") }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        androidx.compose.material3.OutlinedButton(onClick = { modelPicker.launch(arrayOf("*/*")) }) { Text("Choose model file") }
        if (modelName.isNotBlank()) {
            androidx.compose.material3.OutlinedButton(onClick = {
                viewModel.removeOnDeviceModel()
                onChange(draft.copy(onDeviceModelPath = "", onDeviceAi = false))
            }) { Text("Remove") }
        }
    }
    if (modelNote.isNotEmpty()) Hint(modelNote)
    SwitchRow("Control every app", "Banking, payment, SMS and password apps stay blocked by name, so check yours", draft.controlAll) {
        onChange(draft.copy(controlAll = it))
    }
    Label("Action speed")
    ChipRow(ActionSpeed.entries, { draft.actionSpeed == it }, { it.label }) { onChange(draft.copy(actionSpeed = it)) }
    Hint("Rapid is about 4 taps a second: no human-like waits, the screen is checked every 40 ms. Use it for your own commands only.")
    Field("Daily messages per app", draft.dmCap.toString()) {
        onChange(draft.copy(dmCap = it.filter(Char::isDigit).take(3).toIntOrNull() ?: 0))
    }
    Field("Daily follows per app", draft.followCap.toString()) {
        onChange(draft.copy(followCap = it.filter(Char::isDigit).take(3).toIntOrNull() ?: 0))
    }
    Label("Screen control apps (${draft.allowedApps.size})")
    Hint("The assistant can read and tap only in these apps. Do not enable banking, payment, SMS or password apps.")
    val apps = remember {
        val pm = context.packageManager
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }
            .filterNot { UiPolicy.neverAllowed(it.first, context.packageName) }
            .sortedBy { it.second.lowercase() }
    }
    apps.forEach { (packageName, label) ->
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f))
            Switch(
                checked = packageName in draft.allowedApps,
                onCheckedChange = {
                    onChange(draft.copy(allowedApps = if (it) draft.allowedApps + packageName else draft.allowedApps - packageName))
                }
            )
        }
    }
}

@Composable
private fun ProxyPage(draft: Settings, token: String, onToken: (String) -> Unit, onChange: (Settings) -> Unit) {
    Hint(
        "Your server (proxy/ folder, on Render) manages all API keys: Gemini (any number), Groq, OpenRouter and ElevenLabs. " +
            "All AI and voice requests go through the server, so no key is needed on the phone. " +
            "When a key hits its limit, the server moves to the next one. The URL must start with https://. " +
            "You get the token from Apaar Group; each person has their own token and daily limit. It is stored encrypted on this phone."
    )
    OutlinedTextField(
        value = draft.proxyUrl,
        onValueChange = { onChange(draft.copy(proxyUrl = it)) },
        label = { Text("Server URL (https://...onrender.com)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        value = token,
        onValueChange = onToken,
        label = { Text("Your personal token (the one given to you)") },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun PrivacyPage() {
    Hint(
        "Simple commands (open X, call X) run on the phone. Other command text goes to the model's AI provider (Gemini, Groq or OpenRouter). If an app or contact is not found, similar app names, contact names and numbers are sent too."
    )
    Hint("During screen control, text from the allowed app's screen also goes to the AI provider. Free services may log or train on it, so do not say private things.")
    Hint("Speech-to-text is done by your phone's speech service, which may send audio online.")
    Hint("In server mode your command text passes through the Apaar Group server to the AI provider. The server does not save or log the text, only request counts.")
    Hint("To clone a voice, your recordings go to ElevenLabs, as does reply text while the cloned voice is on. Voice features work only if enabled for your token.")
    Hint("The wake word is detected on the phone. Logs, notes, macros and reminders are stored on the phone.")
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AboutPage(viewModel: AssistantViewModel, name: String, versionName: String, versionCode: Long) {
    var chats by remember { mutableStateOf(viewModel.savedChats()) }
    var confirm by remember { mutableStateOf(false) }
    var dictionaryWords by remember { mutableStateOf(com.myassistant.data.Dictionary.size) }
    LaunchedEffect(Unit) {
        // The dictionary loads in the background when the app starts; show the number once it is ready.
        repeat(20) {
            dictionaryWords = com.myassistant.data.Dictionary.size
            if (dictionaryWords > 0) return@LaunchedEffect
            kotlinx.coroutines.delay(250)
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        AssistantOrb(size = 52.dp, active = false)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text("Version $versionName", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    InfoRow("Version", versionName)
    val context = LocalContext.current
    val dev = remember { context.getSharedPreferences("startup", android.content.Context.MODE_PRIVATE) }
    var developer by remember { mutableStateOf(dev.getBoolean("developer", false)) }
    var taps by remember { mutableStateOf(0) }
    Box(Modifier.fillMaxWidth().clickable {
        if (developer) return@clickable
        taps++
        if (taps >= 7) {
            developer = true
            dev.edit().putBoolean("developer", true).apply()
            android.widget.Toast.makeText(context, "You are now a developer!", android.widget.Toast.LENGTH_SHORT).show()
        } else if (taps >= 4) {
            android.widget.Toast.makeText(context, "${7 - taps} more taps", android.widget.Toast.LENGTH_SHORT).show()
        }
    }) { InfoRow("Build", versionCode.toString()) }
    if (developer) {
        DeveloperOptions(viewModel, versionName, versionCode) { developer = false; taps = 0; dev.edit().putBoolean("developer", false).apply() }
    }
    InfoRow("Chats saved on this phone", chats.toString())
    InfoRow("Dictionary words", if (dictionaryWords > 0) "%,d".format(dictionaryWords) else "Loading…")
    InfoRow("Spelling fixes", if (com.myassistant.data.Dictionary.variantCount > 0) com.myassistant.data.Dictionary.variantCount.toString() else "Loading…")
    InfoRow("Small helper (on this phone)", "On")
    Hint(
        "Chats are saved on this phone only, up to 1,000, and they are still here after you close the app or restart the phone. " +
            "The dictionary fixes spelling in what you speak or type, in English and Hinglish. " +
            "The small helper answers time, date, battery, a coin or dice and hello by itself, with no internet."
    )
    if (!confirm) {
        OutlinedButton(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth(), enabled = chats > 0) { Text("Delete all saved chats") }
    } else {
        Hint("Delete all $chats saved chats from this phone? This cannot be undone.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                viewModel.clearLog()
                chats = 0
                confirm = false
            }) { Text("Delete") }
            TextButton(onClick = { confirm = false }) { Text("Cancel") }
        }
    }
}

/** The "i" button on the main Settings page. */
@Composable
private fun InfoMenu(version: String, onPrivacy: () -> Unit) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf<Pair<String, String>?>(null) }
    var licenses by remember { mutableStateOf(false) }
    // The licences open as their own full page, not a small popup.
    if (licenses) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { licenses = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) { LicensesPage { licenses = false } }
    }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Default.Info, contentDescription = "Info") }
        androidx.compose.material3.DropdownMenu(open, { open = false }, shape = RoundedCornerShape(24.dp)) {
            fun show(title: String, body: String) { open = false; page = title to body }
            @Composable
            fun row(label: String, onClick: () -> Unit) =
                androidx.compose.material3.DropdownMenuItem(text = { Text(label) }, onClick = onClick)
            row("Report app issue") {
                open = false
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(android.content.Intent.EXTRA_TEXT, "Mevora $version issue (${android.os.Build.MODEL}): ")
                context.startActivity(android.content.Intent.createChooser(send, "Report app issue"))
            }
            row("Help center") { show("Help", "Tap the model name to switch models. Mevora Nano works offline after its download. Permissions are under Settings > Permissions.") }
            row("Terms of use") { show("Terms of use", "Mevora can make mistakes. Check important answers. You are responsible for the messages and calls you confirm.") }
            row("Privacy policy") { open = false; onPrivacy() }
            row("Licenses") { open = false; licenses = true }
            row("Mevora for Android $version") { open = false }
        }
    }
    page?.let { (title, body) ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { page = null },
            title = { Text(title) },
            text = { Text(body) },
            confirmButton = { TextButton(onClick = { page = null }) { Text("OK") } }
        )
    }
}
