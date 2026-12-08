package com.maximasoft.ecoblast.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import com.maximasoft.ecoblast.game.model.GoalProgress
import com.maximasoft.ecoblast.game.model.GoalType
import com.maximasoft.ecoblast.game.model.Kind
import com.maximasoft.ecoblast.game.render.BlockArt
import com.maximasoft.ecoblast.game.render.Palette
import com.maximasoft.ecoblast.game.render.TerrainArt
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private val textPaint = { sizePx: Float ->
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Ui.heavy
        textSize = sizePx
        textAlign = Paint.Align.CENTER
    }
}

/** A single procedurally drawn block, for help pages and dialogs. */
class BlockIconView(context: Context, private val kind: Kind, private val flare: Kind = Kind.YELLOW) : View(context) {
    private var bmp: Bitmap? = null
    private val p = Paint(Paint.FILTER_BITMAP_FLAG)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        bmp?.recycle()
        bmp = BlockArt.renderIcon(kind, flare, min(w, h).coerceAtLeast(8))
    }

    override fun onDraw(canvas: Canvas) {
        bmp?.let { canvas.drawBitmap(it, (width - it.width) / 2f, (height - it.height) / 2f, p) }
    }
}

/** Icon for a goal type (blocks, terrain, magma...). */
object GoalIcons {
    fun render(type: GoalType, size: Int): Bitmap = when (type) {
        GoalType.BLUE -> BlockArt.renderIcon(Kind.BLUE, Kind.BLUE, size)
        GoalType.GREEN -> BlockArt.renderIcon(Kind.GREEN, Kind.BLUE, size)
        GoalType.YELLOW -> BlockArt.renderIcon(Kind.YELLOW, Kind.BLUE, size)
        GoalType.PURPLE -> BlockArt.renderIcon(Kind.PURPLE, Kind.BLUE, size)
        GoalType.MAGMA -> BlockArt.renderIcon(Kind.MAGMA, Kind.BLUE, size)
        GoalType.FOREST -> {
            val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = -1
            p.shader = RadialGradient(size * 0.5f, size * 0.7f, size * 0.55f, 0xFF8EDB62.toInt(), 0xFF3E9C3A.toInt(), Shader.TileMode.CLAMP)
            c.drawOval(RectF(size * 0.06f, size * 0.55f, size * 0.94f, size * 0.95f), p)
            val tree = TerrainArt.tree((size * 0.9f).toInt())
            c.drawBitmap(tree, size * 0.05f, 0f, null)
            tree.recycle()
            b
        }
        GoalType.WATER -> {
            val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val s = size.toFloat()
            p.color = -1
            p.shader = LinearGradient(0f, 0f, 0f, s, 0xFF9BE6FF.toInt(), 0xFF1C74D4.toInt(), Shader.TileMode.CLAMP)
            c.drawPath(BlockArt.drop(s / 2, s / 2, s * 0.9f), p)
            p.shader = null
            p.color = 0xCCFFFFFF.toInt()
            c.drawCircle(s * 0.4f, s * 0.6f, s * 0.07f, p)
            b
        }
        GoalType.SCORE -> {
            val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            StarsView.drawStar(Canvas(b), size / 2f, size / 2f, size * 0.48f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.SUN })
            b
        }
    }
}

/** HUD goal chip: icon with "12/30" under it, or a check mark when done. */
class GoalChipView(context: Context) : View(context) {
    private var progress: GoalProgress? = null
    private var icon: Bitmap? = null
    private var iconType: GoalType? = null
    private var bump = 0f
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = textPaint(context.dp(14f).toFloat()).apply { color = 0xFFFFFFFF.toInt() }
    private val stroke = textPaint(context.dp(14f).toFloat()).apply {
        style = Paint.Style.STROKE; strokeWidth = context.dp(3f).toFloat(); color = 0xCC17402A.toInt()
    }

    fun set(p: GoalProgress) {
        val old = progress
        progress = p
        if (old != null && old.value != p.value) bump = 1f
        if (iconType != p.goal.type) { iconType = p.goal.type; icon?.recycle(); icon = null }
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(context.dp(64f), context.dp(64f))
    }

    override fun onDraw(canvas: Canvas) {
        val p = progress ?: return
        val type = iconType ?: return
        val s = min(width, height).toFloat()
        val iconSize = (s * 0.62f).toInt()
        if (icon == null) icon = GoalIcons.render(type, iconSize)
        val cx = width / 2f
        bg.color = 0x33000000
        canvas.drawRoundRect(RectF(s * 0.04f, s * 0.02f, width - s * 0.04f, s * 0.98f), s * 0.22f, s * 0.22f, bg)
        val k = 1f + 0.25f * bump
        canvas.save()
        canvas.scale(k, k, cx, s * 0.36f)
        icon?.let { canvas.drawBitmap(it, cx - it.width / 2f, s * 0.05f, bmpPaint) }
        canvas.restore()
        val label = if (p.done) "✓" else "${p.value}/${p.goal.target}"
        txt.color = if (p.done) 0xFF9CFF7A.toInt() else 0xFFFFFFFF.toInt()
        val sz = if (label.length > 5) s * 0.2f else s * 0.24f
        txt.textSize = sz; stroke.textSize = sz
        canvas.drawText(label, cx, s * 0.92f, stroke)
        canvas.drawText(label, cx, s * 0.92f, txt)
        if (bump > 0f) { bump = (bump - 0.08f).coerceAtLeast(0f); postInvalidateOnAnimation() }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        icon?.recycle(); icon = null
    }
}

/** Eco-Boost bar: fills smoothly with sun energy; glows and pulses when ready to tap. */
class BoostBarView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    var label = "Eco-Boost"
    var readyLabel = "TAP!"
    private var target = 0f
    private var shown = 0f
    private var ready = false
    private var t = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = textPaint(context.dp(13f).toFloat()).apply { color = 0xFFFFFFFF.toInt() }
    private val stroke = textPaint(context.dp(13f).toFloat()).apply {
        style = Paint.Style.STROKE; strokeWidth = context.dp(3f).toFloat(); color = 0xAA5A3A00.toInt()
    }
    private val sunPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun set(value: Float, isReady: Boolean) {
        target = value.coerceIn(0f, 1f)
        ready = isReady
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        t += 0.016f
        shown += (target - shown) * 0.15f
        if (kotlin.math.abs(shown - target) < 0.002f) shown = target
        val h = height.toFloat()
        val w = width.toFloat()
        val r = h / 2f
        val left = h * 0.55f
        val track = RectF(left, h * 0.18f, w - h * 0.08f, h * 0.82f)
        p.shader = null
        p.color = 0x55000000
        canvas.drawRoundRect(track, r, r, p)
        if (shown > 0.01f) {
            val fill = RectF(track.left, track.top, track.left + (track.width() * shown).coerceAtLeast(track.height()), track.bottom)
            p.color = -1
            p.shader = LinearGradient(fill.left, 0f, fill.right, 0f, 0xFFFFF06A.toInt(), 0xFFFF9A1E.toInt(), Shader.TileMode.CLAMP)
            canvas.drawRoundRect(fill, r, r, p)
            // moving shimmer
            val sx = fill.left + ((t * 0.6f) % 1f) * fill.width()
            p.color = -1
            p.shader = LinearGradient(sx - h, 0f, sx + h, 0f, intArrayOf(0x00FFFFFF, 0x88FFFFFF.toInt(), 0x00FFFFFF), null, Shader.TileMode.CLAMP)
            canvas.save(); canvas.clipRect(fill); canvas.drawRoundRect(fill, r, r, p); canvas.restore()
            p.color = -1
            p.shader = LinearGradient(0f, fill.top, 0f, fill.centerY(), 0x88FFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
            canvas.drawRoundRect(RectF(fill.left + r * 0.4f, fill.top + h * 0.04f, fill.right - r * 0.4f, fill.centerY()), r, r, p)
        }
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = h * 0.06f
        p.color = if (ready) 0xFFFFFFFF.toInt() else 0xB3FFFFFF.toInt()
        canvas.drawRoundRect(track, r, r, p)
        p.style = Paint.Style.FILL

        // sun badge at the left
        val cx = h * 0.5f
        val cy = h * 0.5f
        val pulse = if (ready) 1f + 0.12f * sin(t * 9f) else 1f
        sunPaint.color = Palette.SUN
        canvas.save()
        canvas.rotate(t * 40f, cx, cy)
        for (i in 0 until 8) {
            val a = i * Math.PI.toFloat() / 4f
            canvas.drawCircle(cx + cos(a) * h * 0.36f * pulse, cy + sin(a) * h * 0.36f * pulse, h * 0.07f, sunPaint)
        }
        canvas.restore()
        sunPaint.color = -1
        sunPaint.shader = RadialGradient(cx - h * 0.08f, cy - h * 0.08f, h * 0.3f, 0xFFFFFFFF.toInt(), 0xFFFFB627.toInt(), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, h * 0.26f * pulse, sunPaint)
        sunPaint.shader = null

        val s = if (ready) readyLabel else label
        txt.textSize = h * 0.38f; stroke.textSize = h * 0.38f
        val ty = h * 0.5f + h * 0.13f
        canvas.drawText(s, (track.left + track.right) / 2f, ty, stroke)
        canvas.drawText(s, (track.left + track.right) / 2f, ty, txt)

        if (ready || shown != target) postInvalidateOnAnimation()
    }
}

/** Three stars that pop in one after another (level complete pop-up). */
class StarsView(context: Context, private val earned: Int) : View(context) {
    private var start = -1L
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var onStar: ((Int) -> Unit)? = null
    private var announced = 0

    companion object {
        fun drawStar(c: Canvas, cx: Float, cy: Float, r: Float, p: Paint) {
            val path = Path()
            for (i in 0 until 10) {
                val a = (i * 36 - 90) * Math.PI.toFloat() / 180f
                val rr = if (i % 2 == 0) r else r * 0.46f
                if (i == 0) path.moveTo(cx + cos(a) * rr, cy + sin(a) * rr) else path.lineTo(cx + cos(a) * rr, cy + sin(a) * rr)
            }
            path.close()
            c.drawPath(path, p)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, context.dp(96f))
    }

    override fun onDraw(canvas: Canvas) {
        if (start < 0) start = System.currentTimeMillis()
        val el = (System.currentTimeMillis() - start) / 1000f
        val h = height.toFloat()
        val gap = h * 1.05f
        val cx0 = width / 2f
        var animating = false
        for (i in 0 until 3) {
            val x = cx0 + (i - 1) * gap
            val y = if (i == 1) h * 0.48f else h * 0.56f
            val r = if (i == 1) h * 0.46f else h * 0.38f
            p.shader = null
            p.color = 0x55000000
            drawStar(canvas, x, y + h * 0.04f, r, p)
            p.color = 0x40FFFFFF
            drawStar(canvas, x, y, r, p)
            if (i < earned) {
                val t0 = 0.25f + i * 0.35f
                val k = ((el - t0) / 0.3f).coerceIn(0f, 1f)
                if (k < 1f) animating = true
                if (k > 0f) {
                    if (announced <= i) { announced = i + 1; onStar?.invoke(i) }
                    val sc = if (k < 0.7f) k / 0.7f * 1.3f else 1.3f - (k - 0.7f) / 0.3f * 0.3f
                    p.color = -1
                    p.shader = RadialGradient(x - r * 0.3f, y - r * 0.3f, r * 1.4f, 0xFFFFFAC8.toInt(), 0xFFFFB627.toInt(), Shader.TileMode.CLAMP)
                    drawStar(canvas, x, y, r * sc, p)
                    p.shader = null
                }
            }
        }
        if (animating || announced < earned) postInvalidateOnAnimation()
    }
}
