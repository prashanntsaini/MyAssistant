package com.myassistant.live

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.media.AudioTrack
import java.util.concurrent.LinkedBlockingQueue
import kotlin.math.log10
import kotlin.math.sqrt

/** Loudness 0..1 of 16-bit little-endian mono PCM. Quiet room is near 0, normal speech 0.4 to 0.8. */
internal fun pcmLevel(data: ByteArray, length: Int): Float {
    var sum = 0.0
    var n = 0
    var i = 0
    val end = length and 1.inv()
    while (i + 1 < end) {
        val v = ((data[i + 1].toInt() shl 8) or (data[i].toInt() and 0xff)).toShort().toInt()
        sum += v.toDouble() * v
        n++
        i += 2
    }
    if (n == 0) return 0f
    val rms = sqrt(sum / n)
    val db = if (rms < 1.0) -90.0 else 20 * log10(rms / 32768.0)
    return ((db + 52.0) / 42.0).coerceIn(0.0, 1.0).toFloat()
}

/**
 * The microphone for a live conversation: 16 kHz mono, in the "voice communication" mode so the phone removes
 * its own speaker sound from what the mic hears (echo cancellation). That is what lets the owner talk over the
 * assistant without it hearing itself.
 */
class LiveMic(private val onChunk: (ByteArray, Int) -> Unit, private val onLevel: (Float) -> Unit) {
    companion object {
        const val SAMPLE_RATE = 16_000
        private const val CHUNK_MS = 20
    }

    @Volatile private var running = false
    private var record: AudioRecord? = null
    private var thread: Thread? = null
    private val effects = mutableListOf<android.media.audiofx.AudioEffect>()

    /** True while echo cancellation is really on. Without it, the assistant may hear itself on the loudspeaker. */
    @Volatile var echoCancelled = false
        private set

    /** While true, the sound is dropped instead of sent (for example while a yes/no question is being read). */
    @Volatile var muted = false

    @SuppressLint("MissingPermission") // RECORD_AUDIO is checked before a live session starts.
    fun start(): Boolean {
        if (running) return true
        val minimum = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minimum <= 0) return false
        val chunkBytes = SAMPLE_RATE * 2 * CHUNK_MS / 1000
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION, SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum * 2, chunkBytes * 4)
            )
        } catch (e: Exception) {
            return false
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return false
        }
        val id = rec.audioSessionId
        if (AcousticEchoCanceler.isAvailable()) {
            runCatching { AcousticEchoCanceler.create(id)?.also { it.enabled = true; effects.add(it); echoCancelled = true } }
        }
        if (NoiseSuppressor.isAvailable()) runCatching { NoiseSuppressor.create(id)?.also { it.enabled = true; effects.add(it) } }
        if (AutomaticGainControl.isAvailable()) runCatching { AutomaticGainControl.create(id)?.also { it.enabled = true; effects.add(it) } }
        try {
            rec.startRecording()
        } catch (e: IllegalStateException) {
            rec.release()
            return false
        }
        record = rec
        running = true
        thread = Thread({
            val buffer = ByteArray(chunkBytes)
            while (running) {
                val read = try { rec.read(buffer, 0, buffer.size) } catch (e: IllegalStateException) { -1 }
                if (read <= 0) {
                    if (read < 0) break
                    continue
                }
                onLevel(pcmLevel(buffer, read))
                if (!muted) onChunk(buffer, read)
            }
        }, "live-mic").also { it.isDaemon = true; it.start() }
        return true
    }

    fun stop() {
        running = false
        thread?.let { runCatching { it.join(300) } }
        thread = null
        effects.forEach { runCatching { it.release() } }
        effects.clear()
        record?.let {
            runCatching { it.stop() }
            it.release()
        }
        record = null
    }
}

/**
 * Plays the assistant's voice (24 kHz mono) as it arrives. Writing happens on its own thread, so the network
 * thread is never blocked. [interrupt] throws away everything not yet heard, which is what happens when the owner
 * starts talking over the assistant.
 */
class LivePlayer {
    companion object {
        const val SAMPLE_RATE = 24_000
        private const val WINDOW = SAMPLE_RATE / 50 // 20 ms
    }

    private val queue = LinkedBlockingQueue<ByteArray>()
    private val lock = Any()
    private var track: AudioTrack? = null
    @Volatile private var generation = 0
    @Volatile private var framesQueued = 0L
    private val loudness = FloatArray(512)
    @Volatile private var stopped = false
    private var writer: Thread? = null

    fun start() {
        if (writer != null) return
        writer = Thread({
            while (!stopped) {
                val chunk = try { queue.take() } catch (e: InterruptedException) { break }
                if (chunk.isEmpty()) continue
                val gen = generation
                val t = synchronized(lock) { ensureTrack() } ?: continue
                var offset = 0
                while (offset < chunk.size && !stopped && gen == generation) {
                    val written = try { t.write(chunk, offset, chunk.size - offset) } catch (e: IllegalStateException) { -1 }
                    if (written < 0) break
                    offset += written
                }
            }
        }, "live-player").also { it.isDaemon = true; it.start() }
    }

    private fun ensureTrack(): AudioTrack? {
        track?.let { return it }
        val minimum = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minimum <= 0) return null
        val created = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        // Same mode as the microphone, so the phone knows which sound to cancel.
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minimum * 2, SAMPLE_RATE / 2)) // about 250 ms: small, so an interruption is fast
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()
        } catch (e: Exception) {
            return null
        }
        if (created.state != AudioTrack.STATE_INITIALIZED) {
            created.release()
            return null
        }
        created.play()
        track = created
        return created
    }

    /** Queues 16-bit mono PCM at 24 kHz. Safe from any thread. */
    fun play(pcm: ByteArray) {
        if (stopped || pcm.isEmpty()) return
        synchronized(lock) {
            val frame = framesQueued
            var offset = 0
            var f = frame
            while (offset < pcm.size) {
                val end = minOf(offset + WINDOW * 2, pcm.size)
                loudness[((f / WINDOW) % loudness.size).toInt()] = pcmLevel(pcm.copyOfRange(offset, end), end - offset)
                f += (end - offset) / 2
                offset = end
            }
            framesQueued = frame + pcm.size / 2
        }
        queue.put(pcm)
    }

    /** Milliseconds of speech that is queued or buffered and not yet heard. 0 when everything has been played. */
    fun pendingMs(): Long {
        val t = synchronized(lock) { track } ?: return if (queue.isEmpty()) 0 else 200
        val head = try { t.playbackHeadPosition.toLong() and 0xFFFFFFFFL } catch (e: IllegalStateException) { return 0 }
        return ((framesQueued - head).coerceAtLeast(0) * 1000 / SAMPLE_RATE)
    }

    /** 0..1 loudness of the sound coming out of the speaker right now. */
    fun level(): Float {
        val t = synchronized(lock) { track } ?: return 0f
        val head = try { t.playbackHeadPosition.toLong() and 0xFFFFFFFFL } catch (e: IllegalStateException) { return 0f }
        if (head >= framesQueued) return 0f
        return loudness[((head / WINDOW) % loudness.size).toInt()]
    }

    /** Silence at once and forget what was queued. The next [play] starts a fresh track. */
    fun interrupt() {
        synchronized(lock) {
            generation++
            queue.clear()
            val t = track
            track = null
            framesQueued = 0
            loudness.fill(0f)
            if (t != null) {
                runCatching { t.pause(); t.flush() }
                runCatching { t.release() }
            }
        }
    }

    fun stop() {
        stopped = true
        interrupt()
        queue.offer(ByteArray(0))
        writer?.interrupt()
        writer = null
    }
}
