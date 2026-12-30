package com.pgdevhouse.silentsignal

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlin.math.PI
import kotlin.math.sin

/** Two short nonmusical beeps per second, with a gentle edge to avoid clicks. */
internal object AlarmBeep {
    const val RATE = 24000
    val samples by lazy {
        ShortArray(RATE) { frame ->
            val position = frame % (RATE / 2)
            val edge = minOf(position, RATE / 4 - position).coerceIn(0, RATE / 100)
            val gain = edge.toDouble() / (RATE / 100)
            (19000 * gain * sin(2 * PI * 880 * position / RATE)).toInt().toShort()
        }
    }
}

/** Confined to the main thread. An alert and a user-initiated preview never share a track. */
internal class EmergencyTone {
    companion object {
        val preview by lazy { EmergencyTone() }
    }

    private var track: AudioTrack? = null
    private val handler = Handler(Looper.getMainLooper())
    private val cleanup = Runnable { stop() }

    fun play(seconds: Int): Boolean {
        stop()
        val duration = seconds.coerceIn(1, VibrationPatterns.MAX_ALERT_SECONDS)
        return try {
            val samples = AlarmBeep.samples
            val audio = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(AlarmBeep.RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.size * 2)
                .build()
            track = audio
            check(audio.write(samples, 0, samples.size) == samples.size)
            // Finite playback bounds the sound even if a callback runs late.
            if (duration > 1) check(audio.setLoopPoints(0, samples.size, duration - 1) == AudioTrack.SUCCESS)
            audio.play()
            handler.postDelayed(cleanup, duration * 1000L)
            true
        } catch (failure: RuntimeException) {
            Log.w("SilentSignal", "Cannot play emergency tone", failure)
            stop()
            false
        }
    }

    fun stop() {
        handler.removeCallbacks(cleanup)
        val audio = track ?: return
        track = null
        try {
            audio.pause()
        } catch (ignored: IllegalStateException) {
            // A partial initialization still owns a native track.
        } finally {
            audio.release()
        }
    }
}
