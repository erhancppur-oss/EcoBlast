package com.maximasoft.ecoblast.game.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.maximasoft.ecoblast.game.logic.Terrain
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Procedural land tiles under the blocks: cracked dry earth, river water and lush forest. */
class TerrainArt {
    companion object {
        const val VARIANTS = 3

        @JvmStatic
        @Synchronized
        fun tree(size: Int): Bitmap {
            val bmp = Bitmap.createBitmap(size.coerceAtLeast(8), size.coerceAtLeast(8), Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val s = bmp.width.toFloat()
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = 0x44000000
            c.drawOval(RectF(s * 0.2f, s * 0.84f, s * 0.8f, s * 0.98f), p)
            p.color = 0xFF8A5A2B.toInt()
            c.drawRoundRect(RectF(s * 0.44f, s * 0.55f, s * 0.56f, s * 0.92f), s * 0.04f, s * 0.04f, p)
            val blobs = arrayOf(floatArrayOf(0.5f, 0.32f, 0.26f), floatArrayOf(0.32f, 0.5f, 0.2f), floatArrayOf(0.68f, 0.5f, 0.2f), floatArrayOf(0.5f, 0.55f, 0.2f))
            for (b in blobs) {
                p.color = -1
                p.shader = RadialGradient(s * (b[0] - 0.06f), s * (b[1] - 0.08f), s * b[2] * 1.3f, 0xFF9BEA6A.toInt(), 0xFF2E8B36.toInt(), Shader.TileMode.CLAMP)
                c.drawCircle(s * b[0], s * b[1], s * b[2], p)
            }
            p.shader = null
            p.color = 0x66FFFFFF
            c.drawCircle(s * 0.42f, s * 0.24f, s * 0.07f, p)
            return bmp
        }
    }

    var cellPx = 0
        private set
    private val tiles = Array(3) { arrayOfNulls<Bitmap>(VARIANTS) }
    var treeBitmap: Bitmap? = null
        private set

    fun build(size: Int) {
        if (size == cellPx || size <= 0) return
        cellPx = size
        for (t in 0..2) for (v in 0 until VARIANTS) {
            tiles[t][v]?.recycle()
            tiles[t][v] = render(t, v, size)
        }
        treeBitmap?.recycle()
        treeBitmap = tree((size * 0.42f).toInt())
    }

    fun tile(type: Int, r: Int, c: Int): Bitmap? = tiles[type][((r * 7 + c * 13) % VARIANTS + VARIANTS) % VARIANTS]

    private fun render(type: Int, variant: Int, size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val s = size.toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rng = Random(type * 31 + variant * 7 + 3)
        val gap = s * 0.025f
        val rect = RectF(gap, gap, s - gap, s - gap)
        val rad = s * 0.12f
        when (type) {
            Terrain.DRY -> {
                p.color = -1
                p.shader = LinearGradient(0f, 0f, 0f, s, 0xFFD8B07A.toInt(), 0xFFAE7F4A.toInt(), Shader.TileMode.CLAMP)
                c.drawRoundRect(rect, rad, rad, p)
                p.shader = null
                // cracks
                p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
                p.strokeWidth = s * 0.022f; p.color = 0x996B4523.toInt()
                val path = Path()
                repeat(3) {
                    var x = rect.left + rng.nextFloat() * rect.width()
                    var y = rect.top + rng.nextFloat() * rect.height()
                    path.moveTo(x, y)
                    var a = rng.nextFloat() * 6.28f
                    repeat(3) {
                        a += (rng.nextFloat() - 0.5f) * 1.6f
                        x = (x + cos(a) * s * 0.18f).coerceIn(rect.left, rect.right)
                        y = (y + sin(a) * s * 0.18f).coerceIn(rect.top, rect.bottom)
                        path.lineTo(x, y)
                    }
                }
                c.drawPath(path, p)
                p.style = Paint.Style.FILL
                repeat(4) {
                    p.color = if (rng.nextBoolean()) 0x55FFF0D0 else 0x40653F1E
                    c.drawCircle(rect.left + rng.nextFloat() * rect.width(), rect.top + rng.nextFloat() * rect.height(), s * (0.015f + rng.nextFloat() * 0.025f), p)
                }
            }
            Terrain.WET -> {
                p.color = -1
                p.shader = LinearGradient(0f, 0f, s, s, 0xFF6FD0F0.toInt(), 0xFF2A8FC6.toInt(), Shader.TileMode.CLAMP)
                c.drawRoundRect(rect, rad, rad, p)
                p.shader = null
                p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
                p.strokeWidth = s * 0.03f
                repeat(3) {
                    p.color = 0x66FFFFFF
                    val x = rect.left + rng.nextFloat() * rect.width() * 0.7f
                    val y = rect.top + s * 0.15f + rng.nextFloat() * rect.height() * 0.7f
                    val w = s * (0.18f + rng.nextFloat() * 0.15f)
                    c.drawArc(RectF(x, y, x + w, y + w * 0.4f), 200f, 140f, false, p)
                }
                p.style = Paint.Style.FILL
                // muddy banks
                p.color = 0x337A5A2E
                c.drawCircle(rect.left + s * 0.1f, rect.bottom - s * 0.1f, s * 0.08f, p)
            }
            else -> {
                p.color = -1
                p.shader = LinearGradient(0f, 0f, 0f, s, 0xFF8EDB62.toInt(), 0xFF3E9C3A.toInt(), Shader.TileMode.CLAMP)
                c.drawRoundRect(rect, rad, rad, p)
                p.shader = null
                // grass tufts
                p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = s * 0.025f
                repeat(6) {
                    val x = rect.left + s * 0.08f + rng.nextFloat() * (rect.width() - s * 0.16f)
                    val y = rect.top + s * 0.15f + rng.nextFloat() * (rect.height() - s * 0.2f)
                    p.color = if (rng.nextBoolean()) 0xAA2F7A2A.toInt() else 0xAAC8F59A.toInt()
                    c.drawLine(x, y, x - s * 0.03f, y - s * 0.07f, p)
                    c.drawLine(x, y, x + s * 0.01f, y - s * 0.09f, p)
                    c.drawLine(x, y, x + s * 0.04f, y - s * 0.06f, p)
                }
                p.style = Paint.Style.FILL
                repeat(2) {
                    p.color = if (rng.nextBoolean()) 0xFFFFF27A.toInt() else 0xFFFFFFFF.toInt()
                    c.drawCircle(rect.left + s * 0.1f + rng.nextFloat() * rect.width() * 0.8f, rect.top + s * 0.1f + rng.nextFloat() * rect.height() * 0.8f, s * 0.025f, p)
                }
            }
        }
        // soft inner highlight
        p.color = -1
        p.shader = LinearGradient(0f, rect.top, 0f, rect.top + s * 0.4f, 0x33FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawRoundRect(rect, rad, rad, p)
        p.shader = null
        return bmp
    }
}
