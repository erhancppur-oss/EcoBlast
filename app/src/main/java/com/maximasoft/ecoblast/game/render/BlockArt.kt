package com.maximasoft.ecoblast.game.render

import android.graphics.Bitmap
import com.maximasoft.ecoblast.kit.Pix
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF as RF
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.CornerPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.maximasoft.ecoblast.game.model.Kind
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Colors shared by blocks, particles and the HUD. */
object Palette {
    fun top(k: Kind): Int = when (k) {
        Kind.BLUE -> 0xFF7EDCFF.toInt()
        Kind.GREEN -> 0xFF9AF078.toInt()
        Kind.YELLOW -> 0xFFFFEA72.toInt()
        Kind.PURPLE -> 0xFFEBB0FF.toInt()
        Kind.MAGMA -> 0xFFFF8A3D.toInt()
        Kind.STONE -> 0xFFC9CED6.toInt()
        else -> 0xFFFFFFFF.toInt()
    }

    fun bottom(k: Kind): Int = when (k) {
        Kind.BLUE -> 0xFF1C74D4.toInt()
        Kind.GREEN -> 0xFF23963B.toInt()
        Kind.YELLOW -> 0xFFF29A00.toInt()
        Kind.PURPLE -> 0xFF8E3FD6.toInt()
        Kind.MAGMA -> 0xFF6E1308.toInt()
        Kind.STONE -> 0xFF5F6670.toInt()
        else -> 0xFF999999.toInt()
    }

    /** Main particle color. */
    fun main(k: Kind): Int = when (k) {
        Kind.BLUE -> 0xFF4FC3FF.toInt()
        Kind.GREEN -> 0xFF5BD85B.toInt()
        Kind.YELLOW -> 0xFFFFD23C.toInt()
        Kind.PURPLE -> 0xFFD07CFF.toInt()
        Kind.MAGMA -> 0xFFFF7A2A.toInt()
        Kind.STONE -> 0xFF9AA1AB.toInt()
        Kind.TURBINE_H, Kind.TURBINE_V -> 0xFF7DF6E8.toInt()
        Kind.BOMB -> 0xFF7CE05A.toInt()
        Kind.FLARE -> 0xFFFFE27A.toInt()
    }

    const val WATER = 0xFF48B8F0.toInt()
    const val LEAF = 0xFF52C94A.toInt()
    const val SUN = 0xFFFFD23C.toInt()
}

/** Path-traced block pictures (assets/pix), scaled once per cell size. */
class BlockArt {
    private var cellPx = 0
    private val cache = HashMap<Int, Bitmap>()
    private val live = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bladePath = Path()

    fun build(size: Int) {
        if (size == cellPx || size <= 0) return
        cache.values.forEach { it.recycle() }
        cache.clear()
        cellPx = size
    }

    private fun key(kind: Kind, flare: Kind) = kind.ordinal * 16 + if (kind == Kind.FLARE) flare.ordinal else 0

    fun bitmap(kind: Kind, flare: Kind = Kind.BLUE): Bitmap =
        cache.getOrPut(key(kind, flare)) { render(kind, flare, cellPx) }

    /** Moving parts on top of (or below) the cached bitmap. [s] is the drawn block size. */
    fun drawLive(c: Canvas, kind: Kind, flare: Kind, cx: Float, cy: Float, s: Float, time: Float, below: Boolean) {
        when (kind) {
            Kind.FLARE -> if (below) {
                glow(c, cx, cy, s * (1.75f + 0.12f * sin(time * 5f)), Palette.main(flare), 0.85f)
                sprite(c, "p_rays", cx, cy, s * 2.0f, time * 34f, 0xFFFFF4C0.toInt(), 0.75f)
                sprite(c, "p_rays", cx, cy, s * 1.7f, -time * 22f, Palette.main(flare), 0.9f)
            }
            Kind.TURBINE_H, Kind.TURBINE_V -> if (below) glow(c, cx, cy, s * 1.5f, 0xFF4FF0E0.toInt(), 0.40f + 0.12f * sin(time * 4f)) else {
                // which way the storm will blow
                val tri = if (kind == Kind.TURBINE_H) 0f else 90f
                live.style = Paint.Style.FILL
                for (k in 0 until 2) {
                    c.save()
                    c.rotate(tri + k * 180f, cx, cy)
                    val d0 = s * (0.37f + 0.022f * sin(time * 7f))
                    bladePath.reset()
                    bladePath.moveTo(cx + d0 + s * 0.085f, cy); bladePath.lineTo(cx + d0 - s * 0.02f, cy - s * 0.085f); bladePath.lineTo(cx + d0 - s * 0.02f, cy + s * 0.085f); bladePath.close()
                    live.color = 0x66003A44
                    c.save(); c.translate(0f, s * 0.018f); c.drawPath(bladePath, live); c.restore()
                    live.color = 0xFFFFFFFF.toInt()
                    c.drawPath(bladePath, live)
                    c.restore()
                }
                c.save()
                c.rotate(time * 420f, cx, cy - s * 0.09f)
                Pix.live(c, "e_rotor", cx, cy - s * 0.09f, s * 0.80f, s * 0.80f, 1f, 0)
                c.restore()
            }
            Kind.BOMB -> if (below) glow(c, cx, cy, s * (1.55f + 0.15f * sin(time * 6f)), 0xFFB8FF4A.toInt(), 0.7f)
            else -> Unit
        }
    }

    companion object {
        private val add = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
        private val box = RF()

        /** Soft additive picture, coloured. */
        fun sprite(c: Canvas, n: String, cx: Float, cy: Float, s: Float, deg: Float, color: Int, alpha: Float) {
            val b = Pix.get(n, 160, 160, color or 0xFF000000.toInt()) ?: return
            add.alpha = (alpha * 255).toInt().coerceIn(0, 255)
            c.save()
            c.rotate(deg, cx, cy)
            box.set(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2)
            c.drawBitmap(b, null, box, add)
            c.restore()
        }

        fun glow(c: Canvas, cx: Float, cy: Float, s: Float, color: Int, alpha: Float) = sprite(c, "p_glow", cx, cy, s, 0f, color, alpha)

        fun picture(kind: Kind, flare: Kind): String = when (kind) {
            Kind.TURBINE_H, Kind.TURBINE_V -> "e_turb"
            Kind.FLARE -> "e_flare_" + flare.key
            else -> "e_" + kind.name.lowercase()
        }

        /** One block picture as a new bitmap (also used by HUD icons). */
        @JvmStatic
        fun render(kind: Kind, flare: Kind, size: Int): Bitmap {
            val bmp = Bitmap.createBitmap(size.coerceAtLeast(8), size.coerceAtLeast(8), Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val s = bmp.width.toFloat()
            Pix.get(picture(kind, flare), bmp.width, bmp.width, 0)?.let { c.drawBitmap(it, 0f, 0f, null) }
            return bmp
        }

        /** Static icon for UI with animated details frozen. */
        fun renderIcon(kind: Kind, flare: Kind, size: Int): Bitmap {
            if (!(kind.isPower)) return render(kind, flare, size)
            val out = Bitmap.createBitmap(size.coerceAtLeast(8), size.coerceAtLeast(8), Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            val s = out.width.toFloat()
            val art = BlockArt()
            art.drawLive(c, kind, flare, s / 2, s / 2, s * 0.62f, 0.3f, true)
            val b = render(kind, flare, size)
            c.drawBitmap(b, 0f, 0f, null)
            b.recycle()
            art.drawLive(c, kind, flare, s / 2, s / 2, s, 0.3f, false)
            return out
        }

        fun drop(cx: Float, cy: Float, h: Float): Path = Path().apply {
            moveTo(cx, cy - h * 0.55f)
            cubicTo(cx + h * 0.12f, cy - h * 0.3f, cx + h * 0.4f, cy - h * 0.05f, cx + h * 0.4f, cy + h * 0.17f)
            cubicTo(cx + h * 0.4f, cy + h * 0.4f, cx + h * 0.22f, cy + h * 0.55f, cx, cy + h * 0.55f)
            cubicTo(cx - h * 0.22f, cy + h * 0.55f, cx - h * 0.4f, cy + h * 0.4f, cx - h * 0.4f, cy + h * 0.17f)
            cubicTo(cx - h * 0.4f, cy - h * 0.05f, cx - h * 0.12f, cy - h * 0.3f, cx, cy - h * 0.55f)
            close()
        }
    }
}
