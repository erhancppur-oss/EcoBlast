package com.maximasoft.ecoblast.ui.menu

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import com.maximasoft.ecoblast.game.model.Kind
import com.maximasoft.ecoblast.game.render.BlockArt
import com.maximasoft.ecoblast.game.render.TerrainArt
import com.maximasoft.ecoblast.ui.common.Ui
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Animated menu backdrop: sunny sky with turning rays, hills that slowly terraform from dry earth to
 * green forest and back, growing trees, and glossy blocks floating up like bubbles.
 */
class MenuBackgroundView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private var t = 0f
    private var last = 0L
    private var sky: Shader? = null
    private val hill1 = Path()
    private val hill2 = Path()
    private val blocks = HashMap<Kind, Bitmap>()
    private var tree: Bitmap? = null

    private class Floater(var x: Float, var y: Float, val kind: Kind, val size: Float, val speed: Float, val phase: Float)
    private val floaters = ArrayList<Floater>()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        sky = LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(0xFF2E9BE0.toInt(), 0xFF7FD3F5.toInt(), 0xFFD7F7DC.toInt()), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        hill(hill1, w.toFloat(), h.toFloat(), h * 0.8f, h * 0.05f, 1.4f, 0.3f)
        hill(hill2, w.toFloat(), h.toFloat(), h * 0.88f, h * 0.04f, 2.2f, 1.9f)
        blocks.values.forEach { it.recycle() }
        blocks.clear()
        val bs = (w * 0.13f).toInt()
        for (k in listOf(Kind.BLUE, Kind.GREEN, Kind.YELLOW, Kind.PURPLE)) blocks[k] = BlockArt.render(k, k, bs)
        tree?.recycle()
        tree = TerrainArt.tree((w * 0.11f).toInt())
        floaters.clear()
        val rng = Random(42)
        val kinds = listOf(Kind.BLUE, Kind.GREEN, Kind.YELLOW, Kind.PURPLE)
        repeat(11) {
            floaters += Floater(rng.nextFloat() * w, rng.nextFloat() * h, kinds[rng.nextInt(4)], 0.45f + rng.nextFloat() * 0.6f,
                h * (0.03f + rng.nextFloat() * 0.05f), rng.nextFloat() * 6.28f)
        }
    }

    private fun hill(path: Path, w: Float, h: Float, base: Float, amp: Float, freq: Float, ph: Float) {
        path.reset(); path.moveTo(0f, h)
        var x = 0f
        while (x <= w + 10f) {
            path.lineTo(x, base - amp * (0.6f * sin(x / w * PI.toFloat() * freq + ph) + 0.4f * sin(x / w * PI.toFloat() * freq * 2.3f + ph * 2f)))
            x += 12f
        }
        path.lineTo(w, h); path.close()
    }

    override fun onDraw(canvas: Canvas) {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceAtMost(0.05f)
        last = now
        t += dt
        val w = width.toFloat()
        val h = height.toFloat()

        p.color = -1
        p.shader = sky
        canvas.drawRect(0f, 0f, w, h, p)
        // sun with turning rays
        val sx = w * 0.8f
        val sy = h * 0.12f
        p.color = -1
        p.shader = RadialGradient(sx, sy, w * 0.5f, intArrayOf(0xAAFFF6C8.toInt(), 0x44FFE58A, 0x00FFE58A), floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(sx, sy, w * 0.5f, p)
        p.shader = null
        canvas.save()
        canvas.rotate(t * 8f, sx, sy)
        p.color = 0x22FFFFFF
        val ray = Path()
        for (i in 0 until 12) {
            ray.reset()
            ray.moveTo(sx, sy)
            val a1 = (i * 30f) * PI.toFloat() / 180f
            val a2 = (i * 30f + 12f) * PI.toFloat() / 180f
            ray.lineTo(sx + kotlin.math.cos(a1) * w, sy + sin(a1) * w)
            ray.lineTo(sx + kotlin.math.cos(a2) * w, sy + sin(a2) * w)
            ray.close()
            canvas.drawPath(ray, p)
        }
        canvas.restore()
        p.color = -1
        p.shader = RadialGradient(sx - w * 0.02f, sy - w * 0.02f, w * 0.09f, 0xFFFFFFFF.toInt(), 0xFFFFC93C.toInt(), Shader.TileMode.CLAMP)
        canvas.drawCircle(sx, sy, w * 0.08f, p)
        p.shader = null

        // floating glossy blocks (bubbles)
        for (f in floaters) {
            f.y -= f.speed * dt
            if (f.y < -w * 0.2f) { f.y = h + w * 0.1f }
            val bmp = blocks[f.kind] ?: continue
            val x = f.x + sin(t * 0.8f + f.phase) * w * 0.03f
            canvas.save()
            canvas.translate(x, f.y)
            canvas.rotate(sin(t + f.phase) * 12f)
            canvas.scale(f.size, f.size)
            bmpPaint.alpha = 170
            canvas.drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, bmpPaint)
            canvas.restore()
        }
        bmpPaint.alpha = 255

        // terraforming hills: dry → green → dry
        val g = (0.5f + 0.5f * sin(t * 0.35f)).coerceIn(0f, 1f)
        p.color = lerp(0xFFC9A26B.toInt(), 0xFF7FCB62.toInt(), g)
        canvas.drawPath(hill1, p)
        p.color = lerp(0xFFA97C47.toInt(), 0xFF4FAE45.toInt(), g)
        canvas.drawPath(hill2, p)
        tree?.let { tr ->
            for (i in 0 until 6) {
                val k = ((g - i * 0.1f) / 0.4f).coerceIn(0f, 1f)
                if (k <= 0f) continue
                val x = w * (0.08f + i * 0.17f)
                val base = h * (0.86f + (i % 2) * 0.03f)
                val s = k
                canvas.save()
                canvas.translate(x, base)
                canvas.rotate(sin(t * 1.5f + i) * 4f)
                canvas.scale(s, s)
                canvas.drawBitmap(tr, -tr.width / 2f, -tr.height.toFloat(), bmpPaint)
                canvas.restore()
            }
        }
        postInvalidateOnAnimation()
    }

    private fun lerp(a: Int, b: Int, t: Float): Int = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt(),
    )

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        blocks.values.forEach { it.recycle() }
        blocks.clear()
        tree?.recycle(); tree = null
    }
}

/** Game logo drawn in code: gradient "ECO-BLAST" with a thick outline and a leaf, plus "TERRAFORMING". */
class LogoView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ui.heavy; textAlign = Paint.Align.CENTER }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Ui.heavy; textAlign = Paint.Align.CENTER; style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND
    }
    private val leaf = Paint(Paint.ANTI_ALIAS_FLAG)
    private var t = 0f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (w * 0.42f).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        t += 0.016f
        val w = width.toFloat()
        val h = height.toFloat()
        val bob = sin(t * 2f) * h * 0.02f
        val title = "ECO-BLAST"
        var size = h * 0.5f
        fill.textSize = size
        val maxW = w * 0.92f
        val tw = fill.measureText(title)
        if (tw > maxW) size *= maxW / tw
        fill.textSize = size
        outline.textSize = size
        val y = h * 0.58f + bob

        canvas.save()
        canvas.rotate(-3f, w / 2, y)
        outline.strokeWidth = size * 0.2f
        outline.color = 0xFF0F4A2A.toInt()
        canvas.drawText(title, w / 2, y + size * 0.06f, outline)
        outline.strokeWidth = size * 0.1f
        outline.color = 0xFFFFFFFF.toInt()
        canvas.drawText(title, w / 2, y, outline)
        fill.color = -1
        fill.shader = LinearGradient(0f, y - size, 0f, y, intArrayOf(0xFFFFF27A.toInt(), 0xFF9BEA4A.toInt(), 0xFF26A84A.toInt()), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        canvas.drawText(title, w / 2, y, fill)
        fill.shader = null
        // leaf sprouting from the top
        val lx = w / 2 + fill.measureText(title) * 0.47f
        val ly = y - size * 0.85f
        canvas.rotate(sin(t * 2.5f) * 8f, lx, ly + size * 0.2f)
        val path = Path().apply {
            moveTo(lx, ly + size * 0.2f)
            quadTo(lx - size * 0.05f, ly - size * 0.25f, lx + size * 0.32f, ly - size * 0.3f)
            quadTo(lx + size * 0.28f, ly + size * 0.05f, lx, ly + size * 0.2f)
        }
        outline.strokeWidth = size * 0.06f
        outline.color = 0xFF0F4A2A.toInt()
        canvas.drawPath(path, outline)
        leaf.color = -1
        leaf.shader = LinearGradient(lx, ly - size * 0.3f, lx, ly + size * 0.2f, 0xFFC8FF8A.toInt(), 0xFF2FA84A.toInt(), Shader.TileMode.CLAMP)
        canvas.drawPath(path, leaf)
        canvas.restore()

        val sub = "TERRAFORMING"
        val ss = size * 0.34f
        fill.textSize = ss; outline.textSize = ss
        fill.letterSpacing = 0.25f; outline.letterSpacing = 0.25f
        val sy = y + size * 0.55f
        outline.strokeWidth = ss * 0.25f
        outline.color = 0xFF0F4A2A.toInt()
        canvas.drawText(sub, w / 2, sy, outline)
        fill.color = 0xFFFFFFFF.toInt()
        canvas.drawText(sub, w / 2, sy, fill)
        fill.letterSpacing = 0f; outline.letterSpacing = 0f
        postInvalidateOnAnimation()
    }
}
