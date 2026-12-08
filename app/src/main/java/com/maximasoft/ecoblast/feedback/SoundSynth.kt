package com.maximasoft.ecoblast.feedback

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

enum class Sfx {
    POP, POP_BIG, WATER, LEAF, SUN, STONE, STEAM, TURBINE, BOMB, FLARE, COMBO, POWER, WIN, LOSE, CLICK, BOOST, SHUFFLE, STAR
}

/**
 * Tiny offline synthesizer: every sound effect is generated as 16-bit PCM WAV at first launch,
 * so the game ships without any audio assets.
 */
object SoundSynth {
    const val RATE = 22050
    private const val TAU = (2 * PI).toFloat()

    fun wav(sfx: Sfx): ByteArray = encode(render(sfx))

    private fun render(sfx: Sfx): FloatArray = when (sfx) {
        Sfx.POP -> pop(0.12f, 950f, 320f, 0.25f)
        Sfx.POP_BIG -> pop(0.22f, 620f, 160f, 0.45f)
        Sfx.WATER -> mix(bloop(0.0f, 0.1f, 380f, 1250f), bloop(0.07f, 0.1f, 520f, 1600f, 0.6f))
        Sfx.LEAF -> rustle(0.28f)
        Sfx.SUN -> chime(floatArrayOf(1318.5f, 1975.5f), 0.4f)
        Sfx.STONE -> crack(0.25f)
        Sfx.STEAM -> hiss(0.45f)
        Sfx.TURBINE -> whoosh(0.5f)
        Sfx.BOMB -> boom(0.75f)
        Sfx.FLARE -> flare(0.95f)
        Sfx.COMBO -> arpeggio(floatArrayOf(523.3f, 659.3f, 784f, 1046.5f), 0.075f, 0.25f)
        Sfx.POWER -> mix(sweep(0.32f, 600f, 1800f, 0.35f), chime(floatArrayOf(1567.98f), 0.35f, 0.5f))
        Sfx.WIN -> mix(arpeggio(floatArrayOf(523.3f, 659.3f, 784f, 1046.5f, 1318.5f), 0.11f, 0.7f), delayed(0.55f, chord(floatArrayOf(523.3f, 659.3f, 784f, 1046.5f), 0.9f)))
        Sfx.LOSE -> arpeggio(floatArrayOf(392f, 329.6f, 261.6f, 196f), 0.17f, 0.5f)
        Sfx.CLICK -> pop(0.05f, 1900f, 1400f, 0.05f, 0.5f)
        Sfx.BOOST -> mix(sweep(0.7f, 300f, 1600f, 0.45f), delayed(0.2f, chime(floatArrayOf(1046.5f, 1568f, 2093f), 0.6f, 0.6f)))
        Sfx.SHUFFLE -> mix(whoosh(0.25f, 0.5f), delayed(0.15f, whoosh(0.25f, 0.5f)))
        Sfx.STAR -> chime(floatArrayOf(1760f, 2637f), 0.45f, 0.8f)
    }

    private fun buf(sec: Float) = FloatArray((sec * RATE).toInt().coerceAtLeast(1))

    private fun pop(dur: Float, f0: Float, f1: Float, noise: Float, gain: Float = 0.9f): FloatArray {
        val out = buf(dur)
        val rng = Random(1)
        var ph = 0f
        for (i in out.indices) {
            val t = i / RATE.toFloat()
            val f = f1 + (f0 - f1) * exp(-t * 28f)
            ph += TAU * f / RATE
            val env = exp(-t * (6f / dur))
            out[i] = (sin(ph) * env + (rng.nextFloat() * 2 - 1) * noise * exp(-t * 90f)) * gain
        }
        return out
    }

    private fun bloop(start: Float, dur: Float, f0: Float, f1: Float, gain: Float = 0.8f): FloatArray {
        val out = buf(start + dur)
        var ph = 0f
        for (i in (start * RATE).toInt() until out.size) {
            val t = i / RATE.toFloat() - start
            val k = t / dur
            val f = f0 + (f1 - f0) * k * k
            ph += TAU * f / RATE
            out[i] = sin(ph) * sin(PI.toFloat() * k) * gain
        }
        return out
    }

    private fun rustle(dur: Float): FloatArray {
        val out = buf(dur)
        val rng = Random(2)
        var lp = 0f
        for (i in out.indices) {
            val t = i / RATE.toFloat()
            val n = rng.nextFloat() * 2 - 1
            lp += (n - lp) * 0.35f
            val bumps = 0.5f + 0.5f * sin(t * 70f) * sin(t * 23f)
            out[i] = (n - lp) * bumps * sin(PI.toFloat() * t / dur) * 0.6f
        }
        return out
    }

    private fun chime(freqs: FloatArray, dur: Float, gain: Float = 0.7f): FloatArray {
        val out = buf(dur)
        for (i in out.indices) {
            val t = i / RATE.toFloat()
            var v = 0f
            for ((k, f) in freqs.withIndex()) v += sin(TAU * f * t) * exp(-t * (7f + k * 3f))
            out[i] = v / freqs.size * gain * (1f - exp(-t * 400f))
        }
        return out
    }

    private fun crack(dur: Float): FloatArray {
        val out = buf(dur)
        val rng = Random(3)
        var lp = 0f
        for (i in out.indices) {
            val t = i / RATE.toFloat()
            val n = rng.nextFloat() * 2 - 1
            lp += (n - lp) * 0.2f
            out[i] = (lp * 2.2f * exp(-t * 30f) + sin(TAU * 120f * t) * exp(-t * 22f) * 0.7f) * 0.8f
        }
        return out
    }

    private fun hiss(dur: Float): FloatArray {
        val out = buf(dur)
        val rng = Random(4)
        var lp = 0f
        for (i in out.indices) {
            val t = i / RATE.toFloat()
            val n = rng.nextFloat() * 2 - 1
            lp += (n - lp) * 0.6f
            out[i] = (n - lp) * 0.5f * exp(-t * 6f) * (1f - exp(-t * 60f))
        }
        return out
    }

    private fun whoosh(dur: Float, gain: Float = 0.8f): FloatArray {
        val out = buf(dur)
        val rng = Random(5)
        // State-variable band-pass sweeping up then down.
        var low = 0f
        var band = 0f
        for (i in out.indices) {
            val t = i / RATE.toFloat()
            val k = t / dur
            val fc = 300f + 2400f * sin(PI.toFloat() * k)
            val f = 2f * sin(PI.toFloat() * fc / RATE)
            val n = rng.nextFloat() * 2 - 1
            low += f * band
            val high = n - low - 0.5f * band
            band += f * high
            out[i] = band * sin(PI.toFloat() * k) * gain
        }
        return out
    }

    private fun boom(dur: Float): FloatArray {
        val out = buf(dur)
        val rng = Random(6)
        var ph = 0f
        var lp = 0f
        for (i in out.indices) {
            val t = i / RATE.toFloat()
            val f = 40f + 70f * exp(-t * 9f)
            ph += TAU * f / RATE
            val n = rng.nextFloat() * 2 - 1
            lp += (n - lp) * 0.08f
            out[i] = (sin(ph) * exp(-t * 4.5f) * 0.9f + lp * 3f * exp(-t * 7f)) * 0.9f
        }
        return out
    }

    private fun flare(dur: Float): FloatArray {
        val out = buf(dur)
        val notes = floatArrayOf(784f, 988f, 1175f, 1568f, 1976f, 2349f)
        for (i in out.indices) {
            val t = i / RATE.toFloat()
            var v = 0f
            for ((k, f) in notes.withIndex()) {
                val st = k * 0.06f
                if (t >= st) v += sin(TAU * f * (t - st)) * exp(-(t - st) * 3.5f)
            }
            val trem = 0.75f + 0.25f * sin(TAU * 14f * t)
            out[i] = v / 3.2f * trem
        }
        return out
    }

    private fun sweep(dur: Float, f0: Float, f1: Float, gain: Float): FloatArray {
        val out = buf(dur)
        var ph = 0f
        for (i in out.indices) {
            val t = i / RATE.toFloat()
            val k = t / dur
            ph += TAU * (f0 + (f1 - f0) * k) / RATE
            out[i] = (sin(ph) + 0.3f * sin(ph * 2f)) * sin(PI.toFloat() * k) * gain
        }
        return out
    }

    private fun arpeggio(notes: FloatArray, step: Float, tail: Float): FloatArray {
        val out = buf(step * notes.size + tail)
        for ((k, f) in notes.withIndex()) {
            val st = (k * step * RATE).toInt()
            for (i in st until out.size) {
                val t = (i - st) / RATE.toFloat()
                // soft triangle-ish tone: fundamental + odd harmonics
                val v = sin(TAU * f * t) + sin(TAU * f * 3 * t) / 9f + sin(TAU * f * 2 * t) * 0.2f
                out[i] += v * exp(-t * 6f) * 0.45f * (1f - exp(-t * 300f))
            }
        }
        return out
    }

    private fun chord(notes: FloatArray, dur: Float): FloatArray {
        val out = buf(dur)
        for (i in out.indices) {
            val t = i / RATE.toFloat()
            var v = 0f
            for (f in notes) v += sin(TAU * f * t) + 0.25f * sin(TAU * f * 2 * t)
            out[i] = v / notes.size * 0.55f * exp(-t * 2.8f) * (1f - exp(-t * 200f))
        }
        return out
    }

    private fun delayed(sec: Float, src: FloatArray): FloatArray {
        val pad = (sec * RATE).toInt()
        val out = FloatArray(pad + src.size)
        System.arraycopy(src, 0, out, pad, src.size)
        return out
    }

    private fun mix(a: FloatArray, b: FloatArray): FloatArray {
        val out = FloatArray(maxOf(a.size, b.size))
        for (i in a.indices) out[i] += a[i]
        for (i in b.indices) out[i] += b[i]
        return out
    }

    private fun encode(samples: FloatArray): ByteArray {
        var peak = 0.0001f
        for (v in samples) peak = maxOf(peak, kotlin.math.abs(v))
        val norm = if (peak > 0.95f) 0.95f / peak else 1f
        val dataLen = samples.size * 2
        val bos = ByteArrayOutputStream(44 + dataLen)
        val out = DataOutputStream(bos)
        fun le32(v: Int) { out.write(v and 0xFF); out.write((v shr 8) and 0xFF); out.write((v shr 16) and 0xFF); out.write((v shr 24) and 0xFF) }
        fun le16(v: Int) { out.write(v and 0xFF); out.write((v shr 8) and 0xFF) }
        out.writeBytes("RIFF"); le32(36 + dataLen); out.writeBytes("WAVE")
        out.writeBytes("fmt "); le32(16); le16(1); le16(1); le32(RATE); le32(RATE * 2); le16(2); le16(16)
        out.writeBytes("data"); le32(dataLen)
        // tiny fade-out to avoid clicks
        val fade = minOf(200, samples.size)
        for (i in samples.indices) {
            var v = samples[i] * norm
            val left = samples.size - i
            if (left < fade) v *= left / fade.toFloat()
            le16((v.coerceIn(-1f, 1f) * 32767).toInt())
        }
        out.flush()
        return bos.toByteArray()
    }
}
