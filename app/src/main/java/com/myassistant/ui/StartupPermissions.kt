package com.myassistant.ui

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.myassistant.actions.hasPermission

private fun wantedPermissions(): List<String> = buildList {
    add(Manifest.permission.RECORD_AUDIO)
    add(Manifest.permission.READ_CONTACTS)
    add(Manifest.permission.CALL_PHONE)
    add(Manifest.permission.READ_PHONE_STATE)
    add(Manifest.permission.ANSWER_PHONE_CALLS)
    add(Manifest.permission.SEND_SMS)
    add(Manifest.permission.READ_CALENDAR)
    add(Manifest.permission.WRITE_CALENDAR)
    add(Manifest.permission.ACCESS_COARSE_LOCATION)
    add(Manifest.permission.ACCESS_FINE_LOCATION)
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    if (Build.VERSION.SDK_INT in 31..32) add(Manifest.permission.BLUETOOTH_CONNECT)
}

/**
 * The first time the app opens, one popup explains what the permissions are for and asks the owner to allow them.
 * Android then shows its own Allow / Don't allow boxes. Anything skipped can be allowed later in Settings > Permissions.
 */
@Composable
fun StartupPermissions() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("startup", Context.MODE_PRIVATE) }
    val missing = remember { wantedPermissions().filterNot { context.hasPermission(it) } }
    var show by remember { mutableStateOf(missing.isNotEmpty() && !prefs.getBoolean("asked", false)) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        prefs.edit().putBoolean("asked", true).apply()
        show = false
    }
    if (show) {
        AlertDialog(
            onDismissRequest = {
                prefs.edit().putBoolean("asked", true).apply()
                show = false
            },
            title = { Text("Allow permissions") },
            text = {
                Text(
                    "Mevora needs a few permissions to work: microphone (to hear you), contacts and phone (calls), " +
                        "SMS, calendar, location (weather) and notifications.\n\n" +
                        "Har ek ke liye Android alag popup dikhayega. Calls aur messages bhejne se pehle Mevora hamesha aapse poochta hai.\n\n" +
                        "Screen control aur overlay jaise special access baad me Settings > Permissions me milenge."
                )
            },
            confirmButton = {
                TextButton(onClick = { request.launch(missing.toTypedArray()) }) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = {
                    prefs.edit().putBoolean("asked", true).apply()
                    show = false
                }) { Text("Not now") }
            }
        )
    }
}
