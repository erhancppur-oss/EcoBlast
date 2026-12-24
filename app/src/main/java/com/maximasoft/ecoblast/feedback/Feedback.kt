package com.maximasoft.ecoblast.feedback

import android.media.AudioFormat
import android.media.AudioTrack
import com.maximasoft.ecoblast.kit.Pcm
import java.nio.ByteBuffer
import java.nio.ByteOrder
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
    private val ids = ConcurrentHashMap<Sfx, IntArray>()
    private val ready = ConcurrentHashMap<Int, Boolean>()
    private val lastPlay = LongArray(Sfx.entries.size)
    private val rnd = java.util.Random()

    init {
        pool.setOnLoadCompleteListener { _, id, status -> if (status == 0) ready[id] = true }
        val dir = File(context.cacheDir, "sfx").apply { mkdirs() }
        val app = context.applicationContext
        Thread({
            dir.listFiles()?.forEach { if (!it.name.startsWith("v5_")) it.delete() }
            for (s in Sfx.entries) {
                val n = s.name.lowercase()
                val list = ArrayList<Int>()
                for (k in -1..5) {
                    val name = if (k < 0) n else n + "_" + k
                    try {
                        val f = File(dir, "v5_$name.wav")
                        if (!f.exists() || f.length() < 64) f.writeBytes(wav(Pcm.load(app, name, RATE) ?: continue))
                        list += pool.load(f.absolutePath, 1)
                    } catch (_: Exception) {
                        // A missing effect must never break the game.
                    }
                }
                ids[s] = list.toIntArray()
            }
        }, "sfx-load").start()
    }

    private fun wav(x: ShortArray): ByteArray {
        val b = ByteBuffer.allocate(44 + x.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + x.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
        b.putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(x.size * 2)
        for (v in x) b.putShort(v)
        return b.array()
    }

    fun play(s: Sfx, volume: Float = 1f, rate: Float = 1f) {
        if (!enabled) return
        val l = ids[s] ?: return
        if (l.isEmpty()) return
        val id = l[rnd.nextInt(l.size)]
        if (ready[id] != true) return
        val now = SystemClock.uptimeMillis()
        if (now - lastPlay[s.ordinal] < 35) return
        lastPlay[s.ordinal] = now
        val v = volume.coerceIn(0f, 1f)
        pool.play(id, v, v, 1, 0, rate.coerceIn(0.5f, 2f))
    }

    private companion object { const val RATE = 28000 }
}

/** Endless background tune; fades when the screen, the setting or the piece changes. */
class Music(context: Context) {
    private val app = context.applicationContext
    @Volatile var enabled = true
        set(v) { field = v; wake() }
    @Volatile var visible = false
        set(v) { field = v; wake() }
    @Volatile private var want = "m_menu"
    private var thread: Thread? = null
    private val lock = Object()

    fun play(name: String) { want = name; wake() }

    private fun wake() {
        if (enabled && visible && thread == null) thread = Thread(::run, "music").apply { isDaemon = true; start() }
        synchronized(lock) { lock.notifyAll() }
    }

    private fun run() {
        try {
            val rate = 28000
            val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(maxOf(min * 2, 16384)).build()
            var name = ""
            var data = ShortArray(0)
            var pos = 0
            var gain = 0f
            val block = ShortArray(1024)
            while (true) {
                val on = enabled && visible
                if ((!on || name != want) && gain <= 0.001f) {
                    if (!on) {
                        if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.pause()
                        synchronized(lock) { if (!(enabled && visible)) lock.wait(4000) }
                        continue
                    }
                    name = want
                    data = Pcm.load(app, name, rate) ?: return
                    pos = 0
                }
                if (track.playState != AudioTrack.PLAYSTATE_PLAYING) track.play()
                val target = if (on && name == want) 0.62f else 0f
                for (i in block.indices) {
                    gain += (target - gain).coerceIn(-0.00012f, 0.00005f)
                    block[i] = (data[pos] * gain).toInt().toShort()
                    if (++pos >= data.size) pos = 0
                }
                if (track.write(block, 0, block.size) < 0) return
            }
        } catch (_: Exception) {
            // no music is better than a crash
        }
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
