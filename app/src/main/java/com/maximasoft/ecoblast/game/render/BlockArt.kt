package com.maximasoft.ecoblast.game.render

import android.graphics.Bitmap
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

/**
 * Procedural, glossy block art. Static looks are rendered once per cell size into bitmaps (software
 * canvas, so blur glows are allowed); animated parts (turbine blades, flare rays, fuse sparks) are
 * drawn live by [drawLive].
 */
class BlockArt {
    var cellPx = 0
        private set
    private val cache = HashMap<Int, Bitmap>()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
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
                val col = Palette.main(flare)
                live.shader = null
                live.style = Paint.Style.FILL
                c.save()
                c.translate(cx, cy)
                c.rotate(time * 40f)
                for (i in 0 until 10) {
                    c.rotate(36f)
                    live.color = if (i % 2 == 0) col else 0xFFFFF4C0.toInt()
                    live.alpha = 150
                    val len = s * (0.62f + 0.06f * sin(time * 6f + i))
                    bladePath.reset()
                    bladePath.moveTo(-s * 0.07f, 0f); bladePath.lineTo(0f, -len); bladePath.lineTo(s * 0.07f, 0f); bladePath.close()
                    c.drawPath(bladePath, live)
                }
                c.restore()
            }
            Kind.TURBINE_H, Kind.TURBINE_V -> if (!below) {
                val hubY = cy - s * 0.08f
                c.save()
                c.translate(cx, hubY)
                c.rotate(time * 420f)
                live.style = Paint.Style.FILL
                for (i in 0 until 3) {
                    c.rotate(120f)
                    bladePath.reset()
                    bladePath.moveTo(0f, 0f)
                    bladePath.quadTo(s * 0.1f, -s * 0.12f, s * 0.035f, -s * 0.33f)
                    bladePath.quadTo(-s * 0.04f, -s * 0.16f, 0f, 0f)
                    bladePath.close()
                    live.shader = null
                    live.color = 0x55000000
                    c.save(); c.translate(s * 0.012f, s * 0.012f); c.drawPath(bladePath, live); c.restore()
                    live.color = 0xFFFFFFFF.toInt()
                    c.drawPath(bladePath, live)
                }
                live.color = 0xFF2B7A8C.toInt()
                c.drawCircle(0f, 0f, s * 0.055f, live)
                live.color = 0xFFFFFFFF.toInt()
                c.drawCircle(-s * 0.015f, -s * 0.015f, s * 0.02f, live)
                c.restore()
            }
            Kind.BOMB -> if (!below) {
                // Fuse sparkle
                val fx = cx + s * 0.2f
                val fy = cy - s * 0.36f
                val tw = 0.6f + 0.4f * sin(time * 22f)
                live.shader = null
                live.style = Paint.Style.FILL
                live.color = 0xFFFFE27A.toInt()
                live.alpha = (tw * 200).toInt()
                c.drawCircle(fx, fy, s * 0.09f * tw, live)
                live.color = 0xFFFFFFFF.toInt()
                live.alpha = 255
                c.drawCircle(fx, fy, s * 0.035f, live)
            }
            else -> Unit
        }
    }

    companion object {
        /** Renders one block look to a new bitmap (also used by HUD icons). Shared paint → synchronized. */
        @JvmStatic
        @Synchronized
        fun render(kind: Kind, flare: Kind, size: Int): Bitmap {
            val bmp = Bitmap.createBitmap(size.coerceAtLeast(8), size.coerceAtLeast(8), Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val s = bmp.width.toFloat()
            when (kind) {
                Kind.BLUE, Kind.GREEN, Kind.YELLOW, Kind.PURPLE -> { tile(c, s, kind); icon(c, s, kind) }
                Kind.MAGMA -> magma(c, s)
                Kind.STONE -> stone(c, s)
                Kind.TURBINE_H, Kind.TURBINE_V -> turbine(c, s, kind == Kind.TURBINE_H)
                Kind.BOMB -> bomb(c, s)
                Kind.FLARE -> flare(c, s, flare)
            }
            return bmp
        }

        /** Static icon for UI with power-up details frozen. */
        fun renderIcon(kind: Kind, flare: Kind, size: Int): Bitmap {
            val bmp = render(kind, flare, size)
            if (kind.isPower) {
                val art = BlockArt()
                val c = Canvas(bmp)
                val s = size.toFloat()
                val under = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                if (kind == Kind.FLARE) {
                    val uc = Canvas(under)
                    art.drawLive(uc, kind, flare, s / 2, s / 2, s * 0.8f, 0.3f, true)
                    uc.drawBitmap(bmp, 0f, 0f, null)
                    bmp.recycle()
                    return under
                }
                art.drawLive(c, kind, flare, s / 2, s / 2, s, 0.3f, false)
                under.recycle()
            }
            return bmp
        }

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        private fun withAlpha(c: Int, a: Int) = (c and 0x00FFFFFF) or (a shl 24)

        private fun tile(c: Canvas, s: Float, kind: Kind) =
            glossyTile(c, s, Palette.top(kind), Palette.bottom(kind))

        fun glossyTile(c: Canvas, s: Float, top: Int, bottom: Int) {
            val p = paint
            val inset = s * 0.07f
            val rect = RectF(inset, inset, s - inset, s - inset * 1.35f)
            val rad = s * 0.24f
            // drop shadow
            p.reset(); p.isAntiAlias = true
            p.color = 0x55000000
            c.drawRoundRect(RectF(rect.left, rect.top + s * 0.05f, rect.right, rect.bottom + s * 0.05f), rad, rad, p)
            // body
            p.color = -1
            p.shader = LinearGradient(0f, rect.top, 0f, rect.bottom, top, bottom, Shader.TileMode.CLAMP)
            c.drawRoundRect(rect, rad, rad, p)
            // bounce light from below
            p.color = -1
            p.shader = RadialGradient(rect.centerX(), rect.bottom, rect.width() * 0.6f, withAlpha(top, 110), withAlpha(top, 0), Shader.TileMode.CLAMP)
            c.drawRoundRect(rect, rad, rad, p)
            // rim
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeWidth = s * 0.035f
            p.color = withAlpha(0xFFFFFF, 150)
            val rr = RectF(rect); rr.inset(s * 0.018f, s * 0.018f)
            c.drawRoundRect(rr, rad * 0.92f, rad * 0.92f, p)
            p.style = Paint.Style.FILL
            // glass gloss
            val g = RectF(rect.left + s * 0.09f, rect.top + s * 0.05f, rect.right - s * 0.09f, rect.top + rect.height() * 0.46f)
            p.color = -1
            p.shader = LinearGradient(0f, g.top, 0f, g.bottom, 0xC8FFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
            c.drawRoundRect(g, rad * 0.75f, rad * 0.75f, p)
            p.shader = null
            p.color = 0xF0FFFFFF.toInt()
            c.drawCircle(rect.left + s * 0.19f, rect.top + s * 0.17f, s * 0.04f, p)
        }

        private fun icon(c: Canvas, s: Float, kind: Kind) {
            val p = paint
            p.reset(); p.isAntiAlias = true
            val cx = s / 2
            val cy = s * 0.5f
            val h = s * 0.44f
            val shade = withAlpha(Palette.bottom(kind), 150)
            val white = 0xF2FFFFFF.toInt()
            when (kind) {
                Kind.BLUE -> {
                    val path = drop(cx, cy, h)
                    p.color = shade; c.save(); c.translate(0f, s * 0.025f); c.drawPath(path, p); c.restore()
                    p.color = -1
                    p.shader = LinearGradient(0f, cy - h / 2, 0f, cy + h / 2, 0xFFFFFFFF.toInt(), 0xFFCFF0FF.toInt(), Shader.TileMode.CLAMP)
                    c.drawPath(path, p); p.shader = null
                    p.color = 0x993FA9E8.toInt(); c.drawCircle(cx + h * 0.1f, cy + h * 0.18f, h * 0.17f, p)
                    p.color = white; c.drawCircle(cx - h * 0.12f, cy + h * 0.1f, h * 0.07f, p)
                }
                Kind.GREEN -> {
                    c.save(); c.rotate(35f, cx, cy)
                    val path = Path().apply {
                        moveTo(cx, cy - h * 0.55f)
                        quadTo(cx + h * 0.52f, cy - h * 0.05f, cx, cy + h * 0.5f)
                        quadTo(cx - h * 0.52f, cy - h * 0.05f, cx, cy - h * 0.55f)
                        close()
                    }
                    p.color = shade; c.save(); c.translate(0f, s * 0.025f); c.drawPath(path, p); c.restore()
                    p.color = -1
                    p.shader = LinearGradient(0f, cy - h / 2, 0f, cy + h / 2, 0xFFFFFFFF.toInt(), 0xFFD8FFCC.toInt(), Shader.TileMode.CLAMP)
                    c.drawPath(path, p); p.shader = null
                    p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.03f; p.strokeCap = Paint.Cap.ROUND
                    p.color = 0xFF3DAE4A.toInt()
                    c.drawLine(cx, cy - h * 0.4f, cx, cy + h * 0.62f, p)
                    c.drawLine(cx, cy, cx + h * 0.2f, cy - h * 0.18f, p)
                    c.drawLine(cx, cy + h * 0.18f, cx - h * 0.2f, cy, p)
                    p.style = Paint.Style.FILL
                    c.restore()
                }
                Kind.YELLOW -> {
                    p.color = shade
                    sun(c, p, cx, cy + s * 0.025f, h)
                    p.color = -1
                    p.shader = RadialGradient(cx - h * 0.1f, cy - h * 0.1f, h * 0.6f, 0xFFFFFFFF.toInt(), 0xFFFFF1B0.toInt(), Shader.TileMode.CLAMP)
                    sun(c, p, cx, cy, h)
                    p.shader = null
                }
                Kind.PURPLE -> {
                    for (pass in 0..1) {
                        val oy = if (pass == 0) s * 0.025f else 0f
                        p.color = if (pass == 0) shade else white
                        for (i in 0 until 5) {
                            val a = (i * 72 - 90) * Math.PI.toFloat() / 180f
                            c.drawCircle(cx + cos(a) * h * 0.24f, cy + oy + sin(a) * h * 0.24f, h * 0.2f, p)
                        }
                    }
                    p.color = -1
                    p.shader = RadialGradient(cx, cy, h * 0.16f, 0xFFFFF59A.toInt(), 0xFFFFB627.toInt(), Shader.TileMode.CLAMP)
                    c.drawCircle(cx, cy, h * 0.15f, p)
                    p.shader = null
                }
                else -> Unit
            }
        }

        private fun sun(c: Canvas, p: Paint, cx: Float, cy: Float, h: Float) {
            c.drawCircle(cx, cy, h * 0.24f, p)
            for (i in 0 until 8) {
                c.save()
                c.rotate(i * 45f, cx, cy)
                c.drawRoundRect(RectF(cx - h * 0.05f, cy - h * 0.5f, cx + h * 0.05f, cy - h * 0.32f), h * 0.05f, h * 0.05f, p)
                c.restore()
            }
        }

        fun drop(cx: Float, cy: Float, h: Float): Path = Path().apply {
            moveTo(cx, cy - h * 0.55f)
            cubicTo(cx + h * 0.12f, cy - h * 0.3f, cx + h * 0.4f, cy - h * 0.05f, cx + h * 0.4f, cy + h * 0.17f)
            cubicTo(cx + h * 0.4f, cy + h * 0.4f, cx + h * 0.22f, cy + h * 0.55f, cx, cy + h * 0.55f)
            cubicTo(cx - h * 0.22f, cy + h * 0.55f, cx - h * 0.4f, cy + h * 0.4f, cx - h * 0.4f, cy + h * 0.17f)
            cubicTo(cx - h * 0.4f, cy - h * 0.05f, cx - h * 0.12f, cy - h * 0.3f, cx, cy - h * 0.55f)
            close()
        }

        private fun magma(c: Canvas, s: Float) {
            val p = paint
            p.reset(); p.isAntiAlias = true
            val inset = s * 0.07f
            val rect = RectF(inset, inset, s - inset, s - inset * 1.35f)
            val rad = s * 0.22f
            p.color = 0x66000000
            c.drawRoundRect(RectF(rect.left, rect.top + s * 0.05f, rect.right, rect.bottom + s * 0.05f), rad, rad, p)
            // molten core
            p.color = -1
            p.shader = RadialGradient(s * 0.5f, s * 0.48f, s * 0.6f,
                intArrayOf(0xFFFFE08A.toInt(), 0xFFFF7A1E.toInt(), 0xFFB3220C.toInt()), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            c.drawRoundRect(rect, rad, rad, p)
            p.shader = null
            // dark crust plates leave glowing cracks between them
            val rng = Random(7)
            c.save()
            c.clipRect(rect)
            val crust = Path()
            p.pathEffect = CornerPathEffect(s * 0.06f)
            val cells = 3
            val w = rect.width() / cells
            for (gy in 0 until cells) for (gx in 0 until cells) {
                val x0 = rect.left + gx * w
                val y0 = rect.top + gy * w
                val j = w * 0.16f
                crust.reset()
                crust.moveTo(x0 + j + rng.nextFloat() * j, y0 + j + rng.nextFloat() * j)
                crust.lineTo(x0 + w - j - rng.nextFloat() * j, y0 + j + rng.nextFloat() * j)
                crust.lineTo(x0 + w - j - rng.nextFloat() * j, y0 + w - j - rng.nextFloat() * j)
                crust.lineTo(x0 + j + rng.nextFloat() * j, y0 + w - j - rng.nextFloat() * j)
                crust.close()
                p.color = -1
                p.shader = LinearGradient(0f, y0, 0f, y0 + w, 0xFF5B1A10.toInt(), 0xFF2A0A06.toInt(), Shader.TileMode.CLAMP)
                c.drawPath(crust, p)
            }
            p.shader = null
            p.pathEffect = null
            c.restore()
            // glow halo
            p.maskFilter = BlurMaskFilter(s * 0.06f, BlurMaskFilter.Blur.OUTER)
            p.color = 0xAAFF8A2A.toInt()
            c.drawRoundRect(rect, rad, rad, p)
            p.maskFilter = null
            // rim + gloss
            p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.03f; p.color = 0x99FFB070.toInt()
            c.drawRoundRect(rect, rad, rad, p)
            p.style = Paint.Style.FILL
            val g = RectF(rect.left + s * 0.1f, rect.top + s * 0.05f, rect.right - s * 0.1f, rect.top + rect.height() * 0.38f)
            p.color = -1
            p.shader = LinearGradient(0f, g.top, 0f, g.bottom, 0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
            c.drawRoundRect(g, rad * 0.7f, rad * 0.7f, p)
            p.shader = null
        }

        private fun stone(c: Canvas, s: Float) {
            glossyTile(c, s, Palette.top(Kind.STONE), Palette.bottom(Kind.STONE))
            val p = paint
            p.reset(); p.isAntiAlias = true
            p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
            p.strokeWidth = s * 0.035f
            p.color = 0xAA3A3F46.toInt()
            val crack = Path().apply {
                moveTo(s * 0.3f, s * 0.2f); lineTo(s * 0.42f, s * 0.42f); lineTo(s * 0.36f, s * 0.58f); lineTo(s * 0.5f, s * 0.76f)
                moveTo(s * 0.42f, s * 0.42f); lineTo(s * 0.64f, s * 0.48f); lineTo(s * 0.74f, s * 0.38f)
            }
            c.drawPath(crack, p)
            p.style = Paint.Style.FILL
            p.color = 0x553A3F46
            c.drawCircle(s * 0.68f, s * 0.7f, s * 0.04f, p)
            c.drawCircle(s * 0.26f, s * 0.66f, s * 0.03f, p)
            // moss
            p.color = 0xCC6FBF4A.toInt()
            c.drawCircle(s * 0.22f, s * 0.8f, s * 0.05f, p)
            c.drawCircle(s * 0.3f, s * 0.83f, s * 0.04f, p)
        }

        private fun turbine(c: Canvas, s: Float, horizontal: Boolean) {
            glossyTile(c, s, 0xFF8FF7E6.toInt(), 0xFF139C9A.toInt())
            val p = paint
            p.reset(); p.isAntiAlias = true
            // tower
            p.color = 0xFFF4FFFF.toInt()
            val path = Path().apply {
                moveTo(s * 0.48f, s * 0.42f); lineTo(s * 0.52f, s * 0.42f); lineTo(s * 0.555f, s * 0.8f); lineTo(s * 0.445f, s * 0.8f); close()
            }
            c.drawPath(path, p)
            // direction chevrons
            p.color = 0xE6FFFFFF.toInt()
            p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.045f; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
            val a = s * 0.07f
            if (horizontal) {
                val y = s * 0.5f
                chevron(c, p, s * 0.17f, y, a, -1, true)
                chevron(c, p, s * 0.83f, y, a, 1, true)
            } else {
                val x = s * 0.5f
                chevron(c, p, x, s * 0.14f, a, -1, false)
                chevron(c, p, x + s * 0.24f, s * 0.8f, a, 1, false)
            }
            p.style = Paint.Style.FILL
        }

        private fun chevron(c: Canvas, p: Paint, x: Float, y: Float, a: Float, dir: Int, horizontal: Boolean) {
            val path = Path()
            if (horizontal) {
                path.moveTo(x - dir * a * 0.5f, y - a); path.lineTo(x + dir * a * 0.5f, y); path.lineTo(x - dir * a * 0.5f, y + a)
            } else {
                path.moveTo(x - a, y - dir * a * 0.5f); path.lineTo(x, y + dir * a * 0.5f); path.lineTo(x + a, y - dir * a * 0.5f)
            }
            c.drawPath(path, p)
        }

        private fun bomb(c: Canvas, s: Float) {
            val p = paint
            p.reset(); p.isAntiAlias = true
            val cx = s * 0.5f
            val cy = s * 0.56f
            val r = s * 0.34f
            p.color = 0x55000000
            c.drawOval(RectF(cx - r * 0.9f, cy + r * 0.75f, cx + r * 0.9f, cy + r * 1.05f), p)
            p.color = -1
            p.shader = RadialGradient(cx - r * 0.35f, cy - r * 0.4f, r * 1.5f,
                intArrayOf(0xFFC9F59A.toInt(), 0xFF4DA83A.toInt(), 0xFF1E5A22.toInt()), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, r, p)
            p.shader = null
            // seed band
            p.color = 0xFF7A4B22.toInt()
            for (i in 0 until 7) {
                val a = (-160f + i * 23f) * Math.PI.toFloat() / 180f
                c.drawCircle(cx + cos(a) * r * 0.72f, cy + r * 0.25f + sin(a) * r * 0.15f, s * 0.025f, p)
            }
            // sprout leaves
            p.color = 0xFF7EE05A.toInt()
            val leafL = Path().apply { moveTo(cx, cy - r * 0.9f); quadTo(cx - r * 0.7f, cy - r * 1.5f, cx - r * 0.75f, cy - r * 0.95f); quadTo(cx - r * 0.35f, cy - r * 0.8f, cx, cy - r * 0.9f) }
            val leafR = Path().apply { moveTo(cx, cy - r * 0.9f); quadTo(cx + r * 0.4f, cy - r * 1.55f, cx + r * 0.75f, cy - r * 1.2f); quadTo(cx + r * 0.4f, cy - r * 0.85f, cx, cy - r * 0.9f) }
            c.drawPath(leafL, p); c.drawPath(leafR, p)
            // gloss
            p.color = -1
            p.shader = LinearGradient(0f, cy - r, 0f, cy, 0xB0FFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
            c.drawOval(RectF(cx - r * 0.62f, cy - r * 0.86f, cx + r * 0.38f, cy - r * 0.15f), p)
            p.shader = null
            p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.025f; p.color = 0x88FFFFFF.toInt()
            c.drawCircle(cx, cy, r, p)
            p.style = Paint.Style.FILL
        }

        private fun flare(c: Canvas, s: Float, color: Kind) {
            val p = paint
            p.reset(); p.isAntiAlias = true
            val cx = s / 2
            val cy = s / 2
            val col = Palette.main(color)
            p.color = -1
            p.shader = RadialGradient(cx, cy, s * 0.5f, withAlpha(col, 200), withAlpha(col, 0), Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, s * 0.5f, p)
            p.color = -1
            p.shader = RadialGradient(cx - s * 0.06f, cy - s * 0.07f, s * 0.3f,
                intArrayOf(0xFFFFFFFF.toInt(), 0xFFFFF4B0.toInt(), col), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, s * 0.27f, p)
            p.shader = null
            p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.03f; p.color = 0xCCFFFFFF.toInt()
            c.drawCircle(cx, cy, s * 0.27f, p)
            p.style = Paint.Style.FILL
            p.color = 0xE6FFFFFF.toInt()
            c.drawCircle(cx - s * 0.1f, cy - s * 0.1f, s * 0.05f, p)
            // small inner icon of the color it destroys
            p.color = withAlpha(Palette.bottom(color), 200)
            c.drawCircle(cx + s * 0.07f, cy + s * 0.07f, s * 0.07f, p)
        }
    }
}
