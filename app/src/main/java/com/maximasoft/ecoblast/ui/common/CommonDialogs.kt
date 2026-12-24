package com.maximasoft.ecoblast.ui.common

import com.maximasoft.ecoblast.kit.RemoveAds
import android.app.Activity
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.widget.SwitchCompat
import com.maximasoft.ecoblast.BuildConfig
import com.maximasoft.ecoblast.R
import com.maximasoft.ecoblast.data.LevelRepository
import com.maximasoft.ecoblast.eco
import com.maximasoft.ecoblast.game.model.Kind

/** Pop-ups shared by the menu and the game screen. */
object CommonDialogs {

    fun help(activity: Activity, onClose: () -> Unit = {}) {
        val ctx = activity
        val list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        list.addView(Ui.text(ctx, ctx.getString(R.string.help_basic), 16f, 0xFFFFF3B0.toInt()).apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, ctx.dp(8f))
        })
        val rows = listOf(
            Kind.BLUE to R.string.help_blue,
            Kind.GREEN to R.string.help_green,
            Kind.YELLOW to R.string.help_yellow,
            Kind.PURPLE to R.string.help_purple,
            Kind.MAGMA to R.string.help_magma,
            Kind.TURBINE_H to R.string.help_turbine,
            Kind.BOMB to R.string.help_bomb,
            Kind.FLARE to R.string.help_flare,
        )
        for ((kind, text) in rows) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.panel_inner)
                val p = ctx.dp(8f)
                setPadding(p, p, p * 2, p)
            }
            row.addView(BlockIconView(ctx, kind, Kind.YELLOW), LinearLayout.LayoutParams(ctx.dp(52f), ctx.dp(52f)))
            row.addView(Ui.text(ctx, ctx.getString(text), 14.5f, bold = false).apply { setPadding(ctx.dp(10f), 0, 0, 0) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            list.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = ctx.dp(6f)
            })
        }
        val scroll = ScrollView(ctx).apply { addView(list); isVerticalScrollBarEnabled = false }
        val maxH = (ctx.resources.displayMetrics.heightPixels * 0.55f).toInt()
        val d = EcoDialog(ctx)
            .title(ctx.getString(R.string.how_to_play))
            .view(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxH))
            .button(ctx.getString(R.string.got_it), R.drawable.btn_green)
        d.setOnDismissListener { onClose() }
        d.show()
    }

    fun settings(activity: Activity) {
        val ctx = activity
        val app = ctx.eco
        fun switchRow(label: Int, checked: Boolean, onChange: (Boolean) -> Unit) = SwitchCompat(ctx).apply {
            text = ctx.getString(label)
            textSize = 20f
            typeface = Ui.heavy
            setTextColor(0xFFFFFFFF.toInt())
            isChecked = checked
            val p = ctx.dp(12f)
            setPadding(p, p, p, p)
            setBackgroundResource(R.drawable.panel_inner)
            setOnCheckedChangeListener { _, v -> onChange(v) }
        }
        val lp = { LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dp(8f) } }
        val d = EcoDialog(ctx).title(ctx.getString(R.string.settings))
        d.view(switchRow(R.string.sound, app.store.soundOn) { app.store.soundOn = it; app.sound.enabled = it }, lp())
        d.view(switchRow(R.string.music, app.store.musicOn) { app.store.musicOn = it; app.music.enabled = it }, lp())
        d.view(switchRow(R.string.vibration, app.store.vibrationOn) {
            app.store.vibrationOn = it; app.haptics.enabled = it
            if (it) app.haptics.pulse(0.6f)
        }, lp())
        d.button(RemoveAds.label(ctx), R.drawable.btn_orange, dismiss = false) { RemoveAds.open(activity) }
        if (app.ads.privacyOptionsRequired) {
            d.button(ctx.getString(R.string.privacy_options), R.drawable.btn_blue, dismiss = false) { app.ads.showPrivacyOptions(activity) }
        }
        d.view(Ui.text(ctx, ctx.getString(R.string.developed_by) + "\n" + ctx.getString(R.string.version_n, BuildConfig.VERSION_NAME), 13f, 0xCCFFFFFF.toInt(), bold = false).apply {
            gravity = Gravity.CENTER
            setPadding(0, ctx.dp(14f), 0, 0)
        })
        d.button(ctx.getString(R.string.close), R.drawable.btn_green)
        d.show()
    }

    fun levelSelect(activity: Activity, onPick: (Int) -> Unit) {
        val ctx = activity
        val store = ctx.eco.store
        val unlocked = store.unlocked
        val columns = 5
        val grid = GridLayout(ctx).apply { columnCount = columns }
        val cell = ((ctx.resources.displayMetrics.widthPixels * 0.88f - ctx.dp(44f)) / columns).toInt().coerceAtMost(ctx.dp(68f))
        var dialog: EcoDialog? = null
        for (n in 1..LevelRepository.MAX_LEVEL) {
            val open = n <= unlocked
            val stars = store.stars(n)
            val label = SpannableStringBuilder()
            if (open) {
                label.append(n.toString())
                val st = "\n" + "★".repeat(stars) + "☆".repeat(3 - stars)
                val start = label.length
                label.append(st)
                label.setSpan(RelativeSizeSpan(0.55f), start, label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                label.setSpan(ForegroundColorSpan(0xFFFFE27A.toInt()), start, label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            } else {
                label.append("🔒")
            }
            val bg = when {
                !open -> R.drawable.btn_locked
                n == unlocked -> R.drawable.btn_orange
                stars > 0 -> R.drawable.btn_green
                else -> R.drawable.btn_blue
            }
            val b = Ui.text(ctx, label, 18f).apply {
                gravity = Gravity.CENTER
                setBackgroundResource(bg)
                setLineSpacing(0f, 0.85f)
                setPadding(0, 0, 0, ctx.dp(5f))
                bouncy {
                    if (open) { dialog?.dismiss(); onPick(n) }
                    else Toast.makeText(ctx, R.string.locked_level, Toast.LENGTH_SHORT).show()
                }
            }
            grid.addView(b, GridLayout.LayoutParams().apply {
                width = cell - ctx.dp(6f)
                height = cell - ctx.dp(2f)
                setMargins(ctx.dp(3f), ctx.dp(3f), ctx.dp(3f), ctx.dp(3f))
            })
        }
        val scroll = ScrollView(ctx).apply {
            addView(grid)
            isVerticalScrollBarEnabled = false
        }
        val maxH = (ctx.resources.displayMetrics.heightPixels * 0.55f).toInt()
        dialog = EcoDialog(ctx)
            .title(ctx.getString(R.string.levels))
            .view(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, maxH).apply { gravity = Gravity.CENTER_HORIZONTAL })
            .button(ctx.getString(R.string.close), R.drawable.btn_red)
        dialog.show()
        // Scroll to the current level.
        scroll.post {
            val row = (unlocked - 1) / columns
            scroll.scrollTo(0, (row - 1).coerceAtLeast(0) * cell)
        }
    }
}
