package com.myassistant.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.viewmodel.compose.viewModel

enum class Screen { HOME, SETTINGS, PERMISSIONS, VOICE, SKILLS, LOGS }

@Composable
fun AppRoot(viewModel: AssistantViewModel = viewModel()) {
    var current by rememberSaveable { mutableStateOf(Screen.HOME.name) }
    // Screens we came from, oldest first, so Back goes to the screen before (Settings > Skills > Back = Settings).
    var trail by rememberSaveable { mutableStateOf("") }
    val screen = Screen.entries.firstOrNull { it.name == current } ?: Screen.HOME

    fun go(to: Screen) {
        trail = if (trail.isEmpty()) current else "$trail,$current"
        current = to.name
    }

    fun up() {
        if (trail.isEmpty()) {
            current = Screen.HOME.name
        } else {
            val parts = trail.split(",")
            current = parts.last()
            trail = parts.dropLast(1).joinToString(",")
        }
    }

    AppTheme {
        BackHandler(enabled = screen != Screen.HOME) { up() }
        StartupPermissions()
        Surface(Modifier.fillMaxSize(), color = Color.Transparent) {
        GlassBackdrop {
        Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = screen,
            transitionSpec = {
                fadeIn(tween(200)) togetherWith fadeOut(tween(120))
            },
            label = "screen"
        ) { target ->
            when (target) {
                Screen.HOME -> MainTabs(
                    viewModel,
                    onSettings = { go(Screen.SETTINGS) },
                    onPermissions = { go(Screen.PERMISSIONS) }
                )
                Screen.SETTINGS -> SettingsScreen(
                    viewModel,
                    onBack = { up() },
                    onPermissions = { go(Screen.PERMISSIONS) },
                    onVoice = { go(Screen.VOICE) },
                    onSkills = { go(Screen.SKILLS) },
                    onLogs = { go(Screen.LOGS) }
                )
                Screen.VOICE -> VoiceStudioScreen(
                    viewModel<VoiceStudioViewModel>(),
                    onBack = { up() },
                    onPermissions = { go(Screen.PERMISSIONS) }
                )
                Screen.SKILLS -> SkillsScreen(viewModel, onBack = { up() })
                Screen.LOGS -> LogsScreen(onBack = { up() })
                Screen.PERMISSIONS -> PermissionsScreen(onBack = { up() })
            }
        }
        }
        }
        }
        }
    }
}
