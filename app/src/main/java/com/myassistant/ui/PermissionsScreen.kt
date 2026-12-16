package com.myassistant.ui

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.myassistant.R
import com.myassistant.actions.hasPermission
import com.myassistant.control.AssistantAccessibilityService
import com.myassistant.device.NotificationStore

private class Group(val title: String, val why: String, val permissions: List<String>)

/** Icon and colour of each permission group, in the iPhone Settings style. */
private fun look(title: String): Pair<ImageVector?, Color> = when (title) {
    "Location" -> Icons.Default.LocationOn to IosBlue
    "Microphone" -> null to IosRed
    "Contacts" -> Icons.Default.AccountBox to IosOrange
    "Phone" -> Icons.Default.Call to IosGreen
    "Notifications" -> Icons.Default.Notifications to IosRed
    "SMS" -> Icons.Default.Send to IosGreen
    "Calendar" -> Icons.Default.DateRange to IosRed
    else -> Icons.Default.Share to IosBlue
}

private val groups = listOf(
    Group("Location", "For weather where you are.", listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)),
    Group("Microphone", "To hear your commands.", listOf(Manifest.permission.RECORD_AUDIO)),
    Group("Contacts", "To find people by name.", listOf(Manifest.permission.READ_CONTACTS)),
    Group(
        "Phone",
        "To place, answer and end calls.",
        listOf(
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.ANSWER_PHONE_CALLS
        )
    ),
    Group("Notifications", "To show the STOP button.",
        if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList()),
    Group("SMS", "To send SMS after you confirm.", listOf(Manifest.permission.SEND_SMS)),
    Group(
        "Calendar",
        "To add and read calendar events.",
        listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
    ),
    // Android 13+ does not let apps switch Bluetooth at all, so nothing is asked there.
    Group(
        "Bluetooth",
        "To switch Bluetooth (Android 12 and older only).",
        if (Build.VERSION.SDK_INT in 31..32) listOf(Manifest.permission.BLUETOOTH_CONNECT) else emptyList()
    )
)

@Composable
fun PermissionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    // Bumped to re-check every permission after a dialog or a system screen.
    var refresh by remember { mutableIntStateOf(0) }
    var recognizer by remember { mutableStateOf(SpeechRecognizer.isRecognitionAvailable(context)) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }

    LifecycleResumeEffect(Unit) {
        refresh++
        recognizer = SpeechRecognizer.isRecognitionAvailable(context)
        onPauseOrDispose {}
    }

    fun openAppSettings() = context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
    )

    fun launch(intent: Intent) {
        runCatching { context.startActivity(intent) }.onFailure { openAppSettings() }
    }
    val packageUri = Uri.parse("package:${context.packageName}")

    // Every status is read once here, so the summary at the top and the rows below always agree.
    val standard = groups.filter { it.permissions.isNotEmpty() }.map { group ->
        group to remember(refresh) { group.permissions.all { context.hasPermission(it) } }
    }
    val control = remember(refresh) { AssistantAccessibilityService.instance != null || accessibilityOn(context) }
    val listener = remember(refresh) { NotificationStore.listenerEnabled(context) }
    val exact = remember(refresh) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms() else true
    }
    val dnd = remember(refresh) { context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted }
    val write = remember(refresh) { Settings.System.canWrite(context) }
    val overlayOk = remember(refresh) { Settings.canDrawOverlays(context) }
    val battery = remember(refresh) {
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    }
    val all = standard.map { it.second } + listOf(control, listener, exact, dnd, write, recognizer, overlayOk, battery)
    val allowed = all.count { it }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        GlassHeader("Permissions", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            // Summary card.
            GlassGroup(Modifier.padding(top = 6.dp)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Default.CheckCircle, if (allowed == all.size) IosGreen else IosOrange)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("$allowed of ${all.size} allowed", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (allowed == all.size) "Everything is on. Mevora can do its best." else "Tap a row to turn it on.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                GroupDivider(inset = false)
                GroupAction("Allow all app permissions") { request.launch(groups.flatMap { it.permissions }.toTypedArray()) }
            }

            GroupTitle("App permissions")
            GlassGroup {
                standard.forEachIndexed { i, (group, granted) ->
                    if (i > 0) GroupDivider()
                    val (icon, tint) = look(group.title)
                    PermRow(icon, tint, group.title, group.why, granted) { request.launch(group.permissions.toTypedArray()) }
                }
                GroupDivider(inset = false)
                GroupAction("Open app settings", IosBlue) { openAppSettings() }
            }

            GroupTitle("Special access")
            GlassGroup {
                PermRow(Icons.Default.Person, IosBlue, "Accessibility", "Lets Mevora tap and type in allowed apps. Open Installed apps > Mevora > On.", control) {
                    launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
                GroupDivider()
                PermRow(Icons.Default.Notifications, IosOrange, "Notification access", "To read notifications. Banking and payment apps are never read.", listener) {
                    launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    GroupDivider()
                    PermRow(Icons.Default.DateRange, IosYellow, "Alarms and reminders", "So reminders fire on time.", exact) {
                        launch(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri))
                    }
                }
                GroupDivider()
                PermRow(Icons.Default.Lock, IosIndigo, "Do Not Disturb", "To switch Do Not Disturb on and off.", dnd) {
                    launch(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                }
                GroupDivider()
                PermRow(Icons.Default.Settings, IosGrey, "Modify system settings", "To change screen brightness.", write) {
                    launch(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, packageUri))
                }
                GroupDivider()
                PermRow(null, IosPink, "Speech recognition", "Needs a speech service such as the Google app.", recognizer) {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.googlequicksearchbox")))
                    }
                }
                GroupDivider()
                PermRow(Icons.Default.Info, IosTeal, "Display over other apps", "So the wake word can open Mevora over another app.", overlayOk) {
                    launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri))
                }
            }
            GroupFooter("If you see \"Restricted setting\": turn the item on once, open App settings, tap the three dots, choose Allow restricted settings, then turn it on again.")

            GroupTitle("Background")
            GlassGroup {
                PermRow(Icons.Default.Warning, IosOrange, "Ignore battery optimization", "So Android does not stop listening, reminders or the assistant in the background.", battery) {
                    runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri)) }
                        .onFailure { launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                }
                GroupDivider()
                val brand = Build.MANUFACTURER.lowercase()
                val guide = when {
                    "xiaomi" in brand || "redmi" in brand || "poco" in brand ->
                        "Xiaomi / Redmi / Poco: Security app > Permissions > Autostart > Mevora on. " +
                            "App info > Battery saver > No restrictions. Lock the app in Recent apps (hold its card > Lock)." to
                            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
                    "oppo" in brand || "realme" in brand || "oneplus" in brand ->
                        "Oppo / Realme / OnePlus: App info > Battery usage > Allow background activity. Auto launch (Startup manager) on. " +
                            "Lock the app in Recent apps." to
                            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity")
                    "vivo" in brand || "iqoo" in brand ->
                        "Vivo / iQOO: Settings > Battery > Background power consumption > Mevora > Allow. Autostart on. " +
                            "Lock the app in Recent apps." to
                            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity")
                    "samsung" in brand ->
                        "Samsung: App info > Battery > Unrestricted. Settings > Battery > Background usage limits > Add Mevora to Never sleeping apps." to null
                    else ->
                        "In Battery settings set Mevora to Unrestricted, and turn on Autostart if available." to null
                }
                PermRow(Icons.Default.Info, IosGrey, "Keep running (${Build.MANUFACTURER})", guide.first, null, actionLabel = "Open") {
                    guide.second?.let { component ->
                        runCatching { context.startActivity(Intent().setComponent(component)) }.onFailure { openAppSettings() }
                    } ?: openAppSettings()
                }
            }

            GroupTitle("Default assistant")
            GlassGroup {
                PermRow(
                    Icons.Default.Star, IosPurple, "Default digital assistant",
                    "Make Mevora the default assistant so the power button or home gesture opens it. Choose Default digital assistant app > Mevora.",
                    null, actionLabel = "Choose"
                ) { launch(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

private fun accessibilityOn(context: Context): Boolean =
    Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        .orEmpty().split(':').any { it.startsWith(context.packageName + "/") }


/**
 * One iPhone-style row: coloured tile, title, a line of why, and on the right either a green "Allowed"
 * or a blue "Allow". [granted] = null means the status cannot be read, so only the action is shown.
 */
@Composable
private fun PermRow(
    icon: ImageVector?,
    tint: Color,
    title: String,
    why: String,
    granted: Boolean?,
    actionLabel: String = "Allow",
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().then(if (granted == true) Modifier else Modifier.clickable(onClick = onClick))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) IconTile(icon, tint) else IconTileBox(tint) {
            Icon(painterResource(R.drawable.ic_mic), contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(10.dp))
        if (granted == true) {
            Text("Allowed", color = IosGreen, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(actionLabel, color = IosBlue, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
