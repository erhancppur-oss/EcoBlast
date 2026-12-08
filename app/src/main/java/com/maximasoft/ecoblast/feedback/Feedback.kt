package com.maximasoft.ecoblast.feedback

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** What the game engine needs from the device: sounds and haptics. */
interface Feedback {
    fun sfx(s: Sfx, volume: Float = 1f, rate: Float = 1f)
    /** [strength] 0..1, scales duration and amplitude. */
    fun haptic(strength: Float)
    /** A rolling wave of pulses for the biggest blasts. */
    fun hapticWave()
}

/** Low-latency SoundPool player for the synthesized effects. */
class SoundManager(context: Context) {
    @Volatile var enabled = true
    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(12)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        ).build()
    private val ids = ConcurrentHashMap<Sfx, Int>()
    private val ready = ConcurrentHashMap<Int, Boolean>()
    private val lastPlay = LongArray(Sfx.entries.size)

    init {
        pool.setOnLoadCompleteListener { _, id, status -> if (status == 0) ready[id] = true }
        val dir = File(context.cacheDir, "sfx").apply { mkdirs() }
        Thread({
            for (s in Sfx.entries) {
                try {
                    val f = File(dir, "v3_${s.name.lowercase()}.wav")
                    if (!f.exists() || f.length() < 64) f.writeBytes(SoundSynth.wav(s))
                    ids[s] = pool.load(f.absolutePath, 1)
                } catch (_: Exception) {
                    // A missing effect must never break the game.
                }
            }
        }, "sfx-synth").start()
    }

    fun play(s: Sfx, volume: Float = 1f, rate: Float = 1f) {
        if (!enabled) return
        val id = ids[s] ?: return
        if (ready[id] != true) return
        val now = SystemClock.uptimeMillis()
        if (now - lastPlay[s.ordinal] < 35) return
        lastPlay[s.ordinal] = now
        val v = volume.coerceIn(0f, 1f)
        pool.play(id, v, v, 1, 0, rate.coerceIn(0.5f, 2f))
    }
}

/** Haptic feedback that scales with blast size. */
class Haptics(context: Context) {
    @Volatile var enabled = true
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
    private var last = 0L

    fun pulse(strength: Float) {
        val v = vibrator ?: return
        if (!enabled || !v.hasVibrator()) return
        val now = SystemClock.uptimeMillis()
        if (now - last < 30) return
        last = now
        val k = strength.coerceIn(0f, 1f)
        val ms = (12 + 50 * k).toLong()
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                val amp = if (v.hasAmplitudeControl()) (40 + 215 * k).toInt().coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
                v.vibrate(VibrationEffect.createOneShot(ms, amp))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(ms)
            }
        } catch (_: Exception) {
        }
    }

    fun wave() {
        val v = vibrator ?: return
        if (!enabled || !v.hasVibrator()) return
        last = SystemClock.uptimeMillis()
        val timings = longArrayOf(0, 40, 30, 60, 30, 90)
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                val amps = intArrayOf(0, 120, 0, 190, 0, 255)
                if (v.hasAmplitudeControl()) v.vibrate(VibrationEffect.createWaveform(timings, amps, -1))
                else v.vibrate(VibrationEffect.createWaveform(timings, -1))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(timings, -1)
            }
        } catch (_: Exception) {
        }
    }
}

class DeviceFeedback(private val sound: SoundManager, private val haptics: Haptics) : Feedback {
    override fun sfx(s: Sfx, volume: Float, rate: Float) = sound.play(s, volume, rate)
    override fun haptic(strength: Float) = haptics.pulse(strength)
    override fun hapticWave() = haptics.wave()
}
