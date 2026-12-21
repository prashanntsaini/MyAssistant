package com.myassistant.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myassistant.actions.hasPermission
import com.myassistant.data.ActionSpeed
import com.myassistant.data.BookContact
import com.myassistant.data.ContactBook
import com.myassistant.data.ContactImport
import com.myassistant.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings > Contacts: the people the assistant can message by name, with their Instagram, WhatsApp and Telegram. */
@Composable
internal fun ContactsPage(draft: Settings, onChange: (Settings) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val book by ContactBook.all.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<BookContact?>(null) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun report(found: Int, result: ContactBook.MergeResult) {
        status = when {
            found == 0 -> "Nothing to import. A .csv needs a first row naming the columns: Name, Nickname, Instagram, WhatsApp, Mobile, Telegram."
            else -> "Found $found. Added ${result.added}, filled in ${result.updated} existing. Nothing you typed was overwritten."
        }
    }

    fun importFromPhone() {
        scope.launch {
            busy = true
            status = "Reading the phone's contacts…"
            val list = withContext(Dispatchers.IO) { runCatching { ContactImport.fromDevice(context) }.getOrDefault(emptyList()) }
            report(list.size, ContactBook.merge(list))
            busy = false
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) importFromPhone() else status = "Contacts permission was not given, so nothing was imported."
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            status = "Reading the file…"
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty().take(8_000_000)
                }.getOrDefault("")
            }
            val list = withContext(Dispatchers.Default) { runCatching { ContactImport.fromText(text) }.getOrDefault(emptyList()) }
            report(list.size, ContactBook.merge(list))
            busy = false
        }
    }

    Hint(
        "Save a person once, then just say it: \"Deepanshu ko Instagram par message bhejo ki bhai kya kar raha hai\". " +
            "Mevora finds the person by name or nickname and uses the handle saved here."
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { editing = BookContact(name = "") }, enabled = !busy) { Text("Add") }
        OutlinedButton(
            onClick = { if (context.hasPermission(Manifest.permission.READ_CONTACTS)) importFromPhone() else permission.launch(Manifest.permission.READ_CONTACTS) },
            enabled = !busy
        ) { Text("From phone") }
        OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !busy) { Text("From file") }
    }
    Hint("File: a .vcf (Google Contacts, iPhone) or a .csv with columns Name, Nickname, Instagram, WhatsApp, Mobile, Telegram.")
    if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall)

    Label("People (${book.size})")
    OutlinedTextField(
        value = query, onValueChange = { query = it }, label = { Text("Search") },
        singleLine = true, modifier = Modifier.fillMaxWidth()
    )
    val q = query.trim().lowercase()
    val shown = if (q.isEmpty()) book else book.filter { c ->
        (c.names() + listOf(c.instagram, c.whatsapp, c.mobile, c.telegram)).any { it.lowercase().contains(q) }
    }
    if (book.isEmpty()) Hint("No one saved yet. Tap Add, or import from the phone or a file.")
    else if (shown.isEmpty()) Hint("No match.")
    shown.take(100).forEach { c ->
        Column(Modifier.fillMaxWidth().clickable { editing = c }.padding(vertical = 6.dp)) {
            Text(
                if (c.nickname.isBlank()) c.name else "${c.name}  (${c.nickname})",
                style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium
            )
            val line = c.summary()
            Text(
                line.ifEmpty { "No handles yet. Tap to add." },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    if (shown.size > 100) Hint("Showing 100 of ${shown.size}. Search to narrow it down.")

    Label("Fast messaging")
    Hint("Rapid taps about 4 times a second and checks the screen every 40 ms, so a message goes out as soon as the chat is open.")
    ChipRow(ActionSpeed.entries, { draft.actionSpeed == it }, { it.label }) { onChange(draft.copy(actionSpeed = it)) }
    SwitchRow(
        "Send without asking",
        "For people saved here, skip the Yes / No question. Read the message back carefully: a misheard word goes out as it is. The daily message limit still applies.",
        draft.fastSend
    ) { onChange(draft.copy(fastSend = it)) }

    editing?.let { person ->
        EditContactDialog(person, isNew = book.none { it.id == person.id }, onDismiss = { editing = null })
    }
}

@Composable
private fun EditContactDialog(person: BookContact, isNew: Boolean, onDismiss: () -> Unit) {
    var name by remember(person.id) { mutableStateOf(person.name) }
    var nickname by remember(person.id) { mutableStateOf(person.nickname) }
    var instagram by remember(person.id) { mutableStateOf(person.instagram) }
    var whatsapp by remember(person.id) { mutableStateOf(person.whatsapp) }
    var mobile by remember(person.id) { mutableStateOf(person.mobile) }
    var telegram by remember(person.id) { mutableStateOf(person.telegram) }
    var error by remember(person.id) { mutableStateOf("") }

    fun save() {
        val problems = buildList {
            if (name.isBlank()) add("Name is needed.")
            if (instagram.isNotBlank() && ContactBook.handle(instagram).isEmpty()) add("Instagram: use the username only, like deepanshu.sharma")
            if (whatsapp.isNotBlank() && ContactBook.number(whatsapp).isEmpty()) add("WhatsApp: use digits, with +91 if it is not an Indian number.")
            if (mobile.isNotBlank() && ContactBook.number(mobile).isEmpty()) add("Mobile: use digits only.")
            if (telegram.isNotBlank() && ContactBook.number(telegram).isEmpty() && ContactBook.handle(telegram).isEmpty()) add("Telegram: a username or a number.")
        }
        if (problems.isNotEmpty()) {
            error = problems.joinToString("\n")
            return
        }
        ContactBook.save(
            person.copy(
                name = name, nickname = nickname, instagram = instagram, whatsapp = whatsapp,
                mobile = mobile, telegram = telegram
            )
        )
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Add contact" else "Edit contact") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DialogField("Name", name) { name = it }
                DialogField("Nickname (what you call them)", nickname) { nickname = it }
                DialogField("Instagram username", instagram) { instagram = it }
                DialogField("WhatsApp number", whatsapp, KeyboardType.Phone) { whatsapp = it }
                DialogField("Mobile number", mobile, KeyboardType.Phone) { mobile = it }
                DialogField("Telegram (username or number)", telegram) { telegram = it }
                if (person.aliases.isNotEmpty()) {
                    Text(
                        "Also answers to: ${person.aliases.joinToString()}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (error.isNotEmpty()) Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                if (!isNew) {
                    TextButton(onClick = { ContactBook.delete(person.id); onDismiss() }) { Text("Delete this contact") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { save() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun DialogField(label: String, value: String, keyboard: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard), modifier = Modifier.fillMaxWidth()
    )
}
