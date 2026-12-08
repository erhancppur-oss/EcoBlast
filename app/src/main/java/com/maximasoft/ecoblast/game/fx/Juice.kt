package com.maximasoft.ecoblast.game.fx

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.min
import kotlin.math.sin

/** Trauma-based screen shake: shake strength grows with the square of the accumulated trauma. */
class ScreenShake {
    private var trauma = 0f
    private var time = 0f
    var offsetX = 0f
        private set
    var offsetY = 0f
        private set
    var angle = 0f
        private set

    fun add(amount: Float) { trauma = min(1f, trauma + amount) }

    fun update(dt: Float, maxPx: Float) {
        time += dt
        trauma = (trauma - dt * 1.4f).coerceAtLeast(0f)
        val s = trauma * trauma
        offsetX = maxPx * s * (sin(time * 61f) * 0.6f + sin(time * 37f + 1.3f) * 0.4f)
        offsetY = maxPx * s * (sin(time * 53f + 2.1f) * 0.6f + sin(time * 29f) * 0.4f)
        angle = 2.2f * s * sin(time * 47f + 0.7f)
    }
}

/** "+500", "Great!", "Eco-Combo!" texts that pop in, float up and fade out. */
class FloatingTexts {
    private class Item(
        val text: String, var x: Float, var y: Float, val color: Int, val size: Float,
        val maxLife: Float, val rise: Float, val big: Boolean,
    ) { var life = maxLife }

    private val items = ArrayList<Item>()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }

    val isEmpty: Boolean get() = items.isEmpty()

    fun add(text: String, x: Float, y: Float, color: Int, size: Float, life: Float = 0.9f, rise: Float = size * 1.4f, big: Boolean = false) {
        items.add(Item(text, x, y, color, size, life, rise, big))
    }

    fun clear() = items.clear()

    fun update(dt: Float) {
        val it = items.iterator()
        while (it.hasNext()) {
            val t = it.next()
            t.life -= dt
            if (t.life <= 0f) { it.remove(); continue }
            val speed = if (t.big) 0.25f else 1f
            t.y -= t.rise * dt * speed
        }
    }

    fun draw(canvas: Canvas) {
        for (t in items) {
            val age = t.maxLife - t.life
            // Pop in with overshoot, hold, then fade.
            val scale = when {
                age < 0.12f -> 0.3f + (age / 0.12f) * 1.0f
                age < 0.22f -> 1.3f - ((age - 0.12f) / 0.1f) * 0.3f
                else -> 1f
            }
            val alpha = (t.life / 0.3f).coerceIn(0f, 1f)
            val sz = t.size * scale
            fill.textSize = sz
            outline.textSize = sz
            outline.strokeWidth = sz * 0.16f
            outline.color = ((alpha * 200).toInt() shl 24) or 0x1B2A10
            fill.shader = LinearGradient(0f, t.y - sz, 0f, t.y, 0xFFFFFFFF.toInt(), t.color, Shader.TileMode.CLAMP)
            fill.alpha = (alpha * 255).toInt()
            canvas.drawText(t.text, t.x, t.y, outline)
            canvas.drawText(t.text, t.x, t.y, fill)
        }
        fill.shader = null
    }
}

/** Short glowing lines for turbine sweeps and solar-flare zaps. */
class Beams {
    private class Beam(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val color: Int, val width: Float, val maxLife: Float) {
        var life = maxLife
    }

    private val items = ArrayList<Beam>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }

    fun add(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, width: Float, life: Float = 0.35f) {
        items.add(Beam(x1, y1, x2, y2, color, width, life))
    }

    fun clear() = items.clear()

    fun update(dt: Float) {
        val it = items.iterator()
        while (it.hasNext()) { val b = it.next(); b.life -= dt; if (b.life <= 0f) it.remove() }
    }

    fun draw(canvas: Canvas) {
        for (b in items) {
            val f = b.life / b.maxLife
            paint.color = b.color
            paint.alpha = (f * 110).toInt()
            paint.strokeWidth = b.width * (0.6f + f)
            canvas.drawLine(b.x1, b.y1, b.x2, b.y2, paint)
            paint.color = 0xFFFFFFFF.toInt()
            paint.alpha = (f * 230).toInt()
            paint.strokeWidth = b.width * 0.3f * f + 1f
            canvas.drawLine(b.x1, b.y1, b.x2, b.y2, paint)
        }
    }
}
