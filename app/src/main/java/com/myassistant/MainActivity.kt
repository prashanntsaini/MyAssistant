package com.myassistant

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.myassistant.ui.AppRoot
import com.myassistant.ui.AssistantViewModel
import com.myassistant.visual.InAppVisualLayout
import com.myassistant.wake.WakeService

class MainActivity : ComponentActivity() {
    // Same instance that AppRoot gets from viewModel(): both use this activity's store and the default key.
    private val assistant: AssistantViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AppRoot() }
        // The colourful assistant screen while our own app is in front (the same glow and card as over other apps).
        addContentView(
            InAppVisualLayout(this, (application as App).visual, allowFade = true),
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        if (savedInstanceState == null) handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    override fun onStart() {
        super.onStart()
        // Starts or stops background listening to match Settings. Needs the app on screen (Android 14+).
        assistant.ensureWake()
    }

    /** Shared content becomes an attachment, so text inside it cannot trigger calls or messages. */
    @Suppress("DEPRECATION")
    private fun receive(incoming: Intent) {
        val uri = incoming.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        // Only content links: a file link could point at this app's own private files.
        if (uri != null) {
            if (uri.scheme == "content") assistant.attach(uri)
        } else {
            incoming.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                ?.takeIf { it.isNotBlank() }?.let { assistant.attachText(it) }
        }
    }

    /** Several shared photos or files at once. */
    @Suppress("DEPRECATION")
    private fun receiveMany(incoming: Intent) {
        val uris = incoming.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty().filter { it.scheme == "content" }
        assistant.attachAll(uris)
    }

    /** The wake word, the widget and the notification button all arrive here as ACTION_LISTEN. */
    private fun handle(incoming: Intent?) {
        if (incoming == null) return
        if (incoming.action == Intent.ACTION_SEND) {
            receive(incoming)
            incoming.action = null
            return
        }
        if (incoming.action == Intent.ACTION_SEND_MULTIPLE) {
            receiveMany(incoming)
            incoming.action = null
            return
        }
        if (incoming.action == "com.myassistant.TODAY") {
            incoming.action = null
            assistant.submit("aaj ka haal")
            return
        }
        if (incoming.action != WakeService.ACTION_LISTEN && incoming.action != Intent.ACTION_ASSIST) return
        incoming.action = null
        // A short pause lets the wake word engine release the microphone first.
        Handler(Looper.getMainLooper()).postDelayed({ assistant.listen() }, 350)
    }
}
