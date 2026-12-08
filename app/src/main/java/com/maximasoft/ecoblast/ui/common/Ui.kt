package com.maximasoft.ecoblast.ui.common

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import com.maximasoft.ecoblast.R
import com.maximasoft.ecoblast.eco
import com.maximasoft.ecoblast.feedback.Sfx

fun Context.dp(v: Float): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()

/** Squishy press animation + click sound for every game button. */
@SuppressLint("ClickableViewAccessibility")
fun View.bouncy(onClick: () -> Unit) {
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.92f).scaleY(0.9f).setDuration(80).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                v.animate().scaleX(1f).scaleY(1f).setInterpolator(OvershootInterpolator(3f)).setDuration(260).start()
        }
        false
    }
    setOnClickListener {
        context.eco.sound.play(Sfx.CLICK, 0.7f)
        context.eco.haptics.pulse(0.08f)
        onClick()
    }
}

object Ui {
    val heavy: Typeface = Typeface.create("sans-serif-black", Typeface.BOLD)

    fun text(ctx: Context, s: CharSequence, sizeSp: Float, color: Int = Color.WHITE, bold: Boolean = true): TextView =
        TextView(ctx).apply {
            text = s
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            if (bold) typeface = heavy
            setShadowLayer(ctx.dp(3f).toFloat(), 0f, ctx.dp(2f).toFloat(), 0x99000000.toInt())
        }

    fun button(ctx: Context, label: CharSequence, bg: Int, sizeSp: Float = 20f, onClick: () -> Unit): TextView =
        text(ctx, label, sizeSp).apply {
            gravity = Gravity.CENTER
            setBackgroundResource(bg)
            val h = ctx.dp(22f)
            setPadding(h, ctx.dp(11f), h, ctx.dp(15f))
            bouncy(onClick)
        }
}

/** Game-styled pop-up: glossy green panel, title, free content and a column of buttons. */
class EcoDialog(context: Context) : Dialog(context) {
    private val root: LinearLayout
    private val titleView: TextView
    val content: LinearLayout
    private val buttons: LinearLayout

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        val ctx = context
        root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.panel_dialog)
            val p = ctx.dp(22f)
            setPadding(p, ctx.dp(18f), p, ctx.dp(26f))
            gravity = Gravity.CENTER_HORIZONTAL
        }
        titleView = Ui.text(ctx, "", 30f, 0xFFFFF3B0.toInt()).apply {
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        content = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        buttons = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        root.addView(titleView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = ctx.dp(10f)
        })
        setContentView(root)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val w = (context.resources.displayMetrics.widthPixels * 0.88f).toInt().coerceAtMost(context.dp(440f))
            setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT)
            setDimAmount(0.55f)
        }
    }

    fun title(t: CharSequence) = apply { titleView.text = t; titleView.visibility = View.VISIBLE }

    fun message(t: CharSequence, sizeSp: Float = 17f) = apply {
        content.addView(Ui.text(context, t, sizeSp, 0xFFF2FFF6.toInt(), bold = false).apply {
            gravity = Gravity.CENTER
            setPadding(0, context.dp(6f), 0, context.dp(6f))
        })
    }

    fun view(v: View, params: LinearLayout.LayoutParams? = null) = apply {
        if (params != null) content.addView(v, params) else content.addView(v)
    }

    fun button(label: CharSequence, bg: Int, dismiss: Boolean = true, onClick: () -> Unit = {}) = apply {
        val b = Ui.button(context, label, bg) {
            if (dismiss) dismiss()
            onClick()
        }
        buttons.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.dp(10f)
        })
    }

    override fun show() {
        super.show()
        root.scaleX = 0.6f; root.scaleY = 0.6f; root.alpha = 0f
        root.animate().scaleX(1f).scaleY(1f).alpha(1f).setInterpolator(OvershootInterpolator(2.2f)).setDuration(420).start()
    }
}
