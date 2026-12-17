package com.myassistant.data

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Keeps the app smooth on every phone. On a phone with little memory (Auto mode) the blur behind cards and the
 * rise-in animations switch off and typing is faster to draw; on a strong phone everything stays on.
 * The owner can force Full effects or Lite in Settings > Speed.
 */
object Perf {
    /** True while Lite is in use. A Compose state, so screens redraw the moment it changes. */
    var lite by mutableStateOf(false)
        private set

    /** Total memory in bytes, or 0 if unknown. */
    @Volatile var totalMemory: Long = 0L
        private set

    @Volatile private var lowEnd = false

    /** Reads the phone's memory once. Safe to call many times. */
    fun init(context: Context) {
        if (totalMemory != 0L) return
        runCatching {
            val am = context.applicationContext.getSystemService(ActivityManager::class.java)
            val info = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(info)
            totalMemory = info.totalMem
            // A 3 GB phone reports about 2.8 GB, a 4 GB phone about 3.7 GB.
            lowEnd = (am?.isLowRamDevice == true) || (info.totalMem in 1 until 3_000_000_000L) || Build.VERSION.SDK_INT < 26
        }
    }

    /** Applies the owner's choice. Call whenever settings load or change. */
    fun apply(context: Context, mode: PerfMode) {
        init(context)
        lite = when (mode) {
            PerfMode.FULL -> false
            PerfMode.LITE -> true
            PerfMode.AUTO -> lowEnd
        }
    }

    /** False when the phone is short on memory: the phone's own AI is then loaded only when it is needed, not at start-up. */
    val canPreloadModel: Boolean get() = !lowEnd

    /** For the Settings page: "6.0 GB memory". */
    fun describe(): String {
        if (totalMemory <= 0L) return "Memory unknown"
        val gb = totalMemory / 1_073_741_824.0
        return "%.1f GB memory".format(gb) + if (lowEnd) " (light phone)" else ""
    }
}
