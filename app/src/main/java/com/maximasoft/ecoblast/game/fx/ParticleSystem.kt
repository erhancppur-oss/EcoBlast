package com.maximasoft.ecoblast.game.fx

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import com.maximasoft.ecoblast.kit.Pix
import kotlin.math.atan2
import kotlin.math.cos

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

    private val pic = Paint(Paint.FILTER_BITMAP_FLAG)
    private val add = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
    private val box = RectF()

    private fun put(c: Canvas, n: String, px: Int, i: Int, w: Float, h: Float, deg: Float, col: Int, alpha: Float, light: Boolean) {
        val b = Pix.get(n, px, px, col or 0xFF000000.toInt()) ?: return
        val p = if (light) add else pic
        p.alpha = (alpha * 255).toInt().coerceIn(0, 255)
        box.set(-w / 2, -h / 2, w / 2, h / 2)
        c.save()
        c.translate(x[i], y[i])
        if (deg != 0f) c.rotate(deg)
        c.drawBitmap(b, null, box, p)
        c.restore()
    }

    private fun vivid(c: Int): Boolean {
        val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
        return maxOf(r, g, b) - minOf(r, g, b) > 90
    }

    fun draw(canvas: Canvas) {
        for (i in 0 until count) {
            val f = (life[i] / maxLife[i]).coerceIn(0f, 1f)
            val c = color[i]
            val s = size[i]
            val ca = (c ushr 24) / 255f
            val hold = (f * 2f).coerceAtMost(1f) * ca
            when (type[i]) {
                SPARK, EMBER -> {
                    val g = s * (if (type[i] == SPARK) 5.2f else 6.5f) * (0.45f + 0.55f * f)
                    put(canvas, "p_glow", 64, i, g, g, 0f, c, f * ca, true)
                    put(canvas, "p_glow", 64, i, g * 0.42f, g * 0.42f, 0f, -1, f * ca, true)
                }
                RING -> {
                    val p = 1f - f
                    val r = s * (0.15f + 0.85f * (1f - (1f - p) * (1f - p))) * 2.2f
                    put(canvas, "p_ring", 256, i, r, r, 0f, c, f * ca, true)
                }
                SMOKE -> {
                    val r = s * (3.6f - f * 2f)
                    put(canvas, "p_puff", 128, i, r, r, (i * 47 % 360) + f * 60f, c, f * ca * 0.8f, false)
                }
                PETAL -> put(canvas, "p_petal", 64, i, s * 1.5f, s * 1.5f * (0.45f + 0.55f * cos(rot[i] * 0.05f)), rot[i], c, hold, false)
                DROP -> put(canvas, "p_drop", 64, i, s * 1.45f, s * 1.7f, atan2(vy[i], vx[i]) * RAD_TO_DEG + 90f, c, hold * 0.92f, false)
                LEAF -> put(canvas, "p_leaf", 64, i, s * 1.7f * (0.45f + 0.55f * cos(rot[i] * 0.03f)), s * 1.7f, rot[i], c, hold, false)
                STAR -> {
                    val r = s * (0.6f + 0.4f * f) * 1.35f
                    put(canvas, "p_glow", 64, i, r * 1.6f, r * 1.6f, 0f, c, hold * 0.6f, true)
                    put(canvas, "p_star", 64, i, r, r, rot[i], c, hold, false)
                }
                else -> put(canvas, if (vivid(c)) "p_gem" else "p_chip", 64, i, s * 1.7f, s * 1.7f, rot[i], c, hold, false)
            }
        }
    }
}
