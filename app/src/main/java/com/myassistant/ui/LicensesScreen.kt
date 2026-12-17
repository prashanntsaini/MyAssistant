package com.myassistant.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private class Credit(val name: String, val by: String, val licence: String, val use: String)

private val credits = listOf(
    Credit("Qwen 2.5 (0.5B)", "Qwen team, Alibaba Cloud", "Apache-2.0", "The small brain behind Mevora Nano. It answers on your phone, with no internet."),
    Credit("MediaPipe", "Google", "Apache-2.0", "Runs that small brain smoothly on your phone's own chip."),
    Credit("Jetpack Compose and AndroidX", "Google and the Android Open Source Project", "Apache-2.0", "Every screen, button and animation you see in Mevora."),
    Credit("OkHttp", "Square", "Apache-2.0", "Carries your questions to the online models and brings answers back."),
    Credit("Kotlin and Coroutines", "JetBrains", "Apache-2.0", "The language Mevora is written in, and how it does many things at once."),
    Credit("Vosk", "Alpha Cephei", "Apache-2.0", "Lets Mevora hear its wake word without needing the internet."),
    Credit("Porcupine", "Picovoice", "Apache-2.0", "A second wake-word engine for hands-free calling."),
    Credit("JNA", "Java Native Access project", "Apache-2.0 or LGPL-2.1", "Connects the voice engines to the phone's native code.")
)

/** A full page of thank-yous and licences, opened from the info menu in Settings. */
@Composable
fun LicensesPage(onBack: () -> Unit) {
    val context = LocalContext.current
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            GlassHeader("Open-source licences", onBack)
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Built on the shoulders of friends 💜", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(
                        "Mevora exists because generous teams share their work for free. Here is who they are, and what each of them does inside your assistant.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }

                credits.forEach { c ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(c.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                c.licence,
                                Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text("by ${c.by}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(c.use, style = MaterialTheme.typography.bodyMedium)
                    }
                }

                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("What Apache-2.0 means, in plain words", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    listOf(
                        "✅ Anyone may use, copy, change and share this work, even in a product.",
                        "📝 The copyright notice and the licence must stay with it.",
                        "🛡️ It comes as it is, with no promise that it will never go wrong."
                    ).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    Text(
                        "Read the full licence text",
                        Modifier.clip(RoundedCornerShape(12.dp)).clickable {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.apache.org/licenses/LICENSE-2.0")))
                            }
                        }.padding(vertical = 6.dp),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    "Mevora is made by Apaar Group with care. Thank you for using it! ✨",
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
