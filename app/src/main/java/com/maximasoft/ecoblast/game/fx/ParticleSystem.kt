package com.maximasoft.ecoblast.game.fx

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Allocation-free particle pool (structure of arrays). Shapes: sparks, water drops, leaves, stars,
 * shock rings, rock shards, petals, steam puffs and embers.
 */
class ParticleSystem(private val cap: Int = 2200) {

    companion object {
        const val SPARK = 0
        const val DROP = 1
        const val LEAF = 2
        const val STAR = 3
        const val RING = 4
        const val SHARD = 5
        const val PETAL = 6
        const val SMOKE = 7
        const val EMBER = 8
        private const val RAD_TO_DEG = 57.29578f
    }

    private val x = FloatArray(cap)
    private val y = FloatArray(cap)
    private val vx = FloatArray(cap)
    private val vy = FloatArray(cap)
    private val life = FloatArray(cap)
    private val maxLife = FloatArray(cap)
    private val size = FloatArray(cap)
    private val rot = FloatArray(cap)
    private val vrot = FloatArray(cap)
    private val grav = FloatArray(cap)
    private val drag = FloatArray(cap)
    private val color = IntArray(cap)
    private val type = IntArray(cap)
    var count = 0
        private set

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    // Unit shapes (size 1, centered), scaled at draw time.
    private val dropPath = Path().apply {
        moveTo(0f, -0.6f)
        cubicTo(0.12f, -0.35f, 0.42f, -0.05f, 0.42f, 0.18f)
        cubicTo(0.42f, 0.42f, 0.22f, 0.6f, 0f, 0.6f)
        cubicTo(-0.22f, 0.6f, -0.42f, 0.42f, -0.42f, 0.18f)
        cubicTo(-0.42f, -0.05f, -0.12f, -0.35f, 0f, -0.6f)
        close()
    }
    private val leafPath = Path().apply {
        moveTo(0f, -0.6f)
        quadTo(0.5f, -0.1f, 0f, 0.6f)
        quadTo(-0.5f, -0.1f, 0f, -0.6f)
        close()
    }
    private val starPath = Path().apply {
        for (i in 0 until 8) {
            val a = (i * Math.PI / 4 - Math.PI / 2).toFloat()
            val r = if (i % 2 == 0) 0.6f else 0.2f
            if (i == 0) moveTo(cos(a) * r, sin(a) * r) else lineTo(cos(a) * r, sin(a) * r)
        }
        close()
    }
    private val shardPath = Path().apply {
        moveTo(0f, -0.55f); lineTo(0.45f, 0.2f); lineTo(0.05f, 0.5f); lineTo(-0.4f, 0.15f); close()
    }

    fun clear() { count = 0 }

    fun emit(
        t: Int, px: Float, py: Float, pvx: Float, pvy: Float, lifeSec: Float, sz: Float, col: Int,
        gravity: Float = 0f, dragK: Float = 0f, rotation: Float = 0f, spin: Float = 0f,
    ) {
        if (count >= cap) return
        val i = count++
        type[i] = t; x[i] = px; y[i] = py; vx[i] = pvx; vy[i] = pvy
        life[i] = lifeSec; maxLife[i] = lifeSec; size[i] = sz; color[i] = col
        grav[i] = gravity; drag[i] = dragK; rot[i] = rotation; vrot[i] = spin
    }

    fun update(dt: Float) {
        var i = 0
        while (i < count) {
            life[i] -= dt
            if (life[i] <= 0f) {
                val last = --count
                if (i != last) copy(last, i)
                continue
            }
            vy[i] += grav[i] * dt
            if (drag[i] > 0f) {
                val d = 1f - (drag[i] * dt).coerceAtMost(0.9f)
                vx[i] *= d; vy[i] *= d
            }
            x[i] += vx[i] * dt
            y[i] += vy[i] * dt
            rot[i] += vrot[i] * dt
            i++
        }
    }

    private fun copy(from: Int, to: Int) {
        x[to] = x[from]; y[to] = y[from]; vx[to] = vx[from]; vy[to] = vy[from]
        life[to] = life[from]; maxLife[to] = maxLife[from]; size[to] = size[from]
        rot[to] = rot[from]; vrot[to] = vrot[from]; grav[to] = grav[from]; drag[to] = drag[from]
        color[to] = color[from]; type[to] = type[from]
    }

    private fun alphaOf(c: Int, f: Float): Int {
        val a = ((c ushr 24) * f).toInt().coerceIn(0, 255)
        return (c and 0x00FFFFFF) or (a shl 24)
    }

    fun draw(canvas: Canvas) {
        for (i in 0 until count) {
            val f = (life[i] / maxLife[i]).coerceIn(0f, 1f)
            val c = color[i]
            val s = size[i]
            when (type[i]) {
                SPARK -> {
                    paint.color = alphaOf(c, f * 0.35f)
                    canvas.drawCircle(x[i], y[i], s * (0.9f + f), paint)
                    paint.color = alphaOf(c, f)
                    canvas.drawCircle(x[i], y[i], s * (0.35f + 0.65f * f), paint)
                }
                EMBER -> {
                    paint.color = alphaOf(c, f)
                    canvas.drawCircle(x[i], y[i], s * f, paint)
                }
                RING -> {
                    val p = 1f - f
                    stroke.color = alphaOf(c, f)
                    stroke.strokeWidth = s * 0.12f * f + 1f
                    canvas.drawCircle(x[i], y[i], s * (0.15f + 0.85f * (1f - (1f - p) * (1f - p))), stroke)
                }
                SMOKE -> {
                    paint.color = alphaOf(c, f * 0.5f)
                    canvas.drawCircle(x[i], y[i], s * (1.6f - f * 0.8f), paint)
                }
                PETAL -> {
                    paint.color = alphaOf(c, (f * 2f).coerceAtMost(1f))
                    canvas.save()
                    canvas.translate(x[i], y[i]); canvas.rotate(rot[i])
                    canvas.scale(s, s * (0.55f + 0.45f * cos(rot[i] * 0.05f)))
                    canvas.drawPath(leafPath, paint)
                    canvas.restore()
                }
                else -> {
                    val path = when (type[i]) {
                        DROP -> dropPath
                        LEAF -> leafPath
                        STAR -> starPath
                        else -> shardPath
                    }
                    paint.color = alphaOf(c, (f * 2f).coerceAtMost(1f))
                    canvas.save()
                    canvas.translate(x[i], y[i])
                    if (type[i] == DROP) {
                        canvas.rotate(atan2(vy[i], vx[i]) * RAD_TO_DEG + 90f)
                        canvas.scale(s * 0.8f, s * 1.1f)
                    } else {
                        canvas.rotate(rot[i])
                        val sc = if (type[i] == STAR) s * (0.6f + 0.4f * f) else s
                        canvas.scale(sc, sc)
                    }
                    canvas.drawPath(path, paint)
                    if (type[i] == LEAF) {
                        stroke.color = alphaOf(0x99245A1E.toInt(), f)
                        stroke.strokeWidth = 0.06f
                        canvas.drawLine(0f, -0.5f, 0f, 0.5f, stroke)
                    } else if (type[i] == DROP) {
                        paint.color = alphaOf(0xCCFFFFFF.toInt(), f)
                        canvas.drawCircle(-0.14f, 0.15f, 0.1f, paint)
                    }
                    canvas.restore()
                }
            }
        }
    }
}
