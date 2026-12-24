package com.maximasoft.ecoblast.ui.game

import com.maximasoft.ecoblast.kit.RemoveAds
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.maximasoft.ecoblast.R
import com.maximasoft.ecoblast.databinding.ActivityGameBinding
import com.maximasoft.ecoblast.eco
import com.maximasoft.ecoblast.feedback.Sfx
import com.maximasoft.ecoblast.game.engine.HudSnapshot
import com.maximasoft.ecoblast.ui.common.CommonDialogs
import com.maximasoft.ecoblast.ui.common.EcoDialog
import com.maximasoft.ecoblast.ui.common.GoalChipView
import com.maximasoft.ecoblast.ui.common.StarsView
import com.maximasoft.ecoblast.ui.common.Ui
import com.maximasoft.ecoblast.ui.common.bouncy
import com.maximasoft.ecoblast.ui.common.dp
import kotlinx.coroutines.launch

class GameActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_LEVEL = "level"
    }

    private lateinit var b: ActivityGameBinding
    private val vm: GameViewModel by viewModels()
    private var lastMoves = -1
    private var dialog: EcoDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        b = ActivityGameBinding.inflate(layoutInflater)
        setContentView(b.root)

        ViewCompat.setOnApplyWindowInsetsListener(b.root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            b.hud.updatePadding(top = bars.top)
            b.bannerHolder.updatePadding(bottom = bars.bottom)
            insets
        }
        val reserve = {
            b.surface.setReserved(b.hud.bottom.toFloat(), (b.root.height - b.bannerHolder.top).coerceAtLeast(0).toFloat())
        }
        b.hud.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> reserve() }
        b.bannerHolder.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> reserve() }

        vm.load(intent.getIntExtra(EXTRA_LEVEL, 1))
        eco.ads.bindBanner(this, b.bannerContainer)

        b.boostBar.label = getString(R.string.eco_boost)
        b.boostBar.readyLabel = getString(R.string.boost_tap)
        b.boostBar.setOnClickListener {
            if (vm.hud.value?.boostReady == true) vm.useBoost()
        }
        b.btnPause.bouncy { showPause() }
        if (RemoveAds.owned()) b.btnFreePower.text = getString(R.string.free_power).replace("\uD83C\uDFAC", "\uD83C\uDF81")
        b.btnFreePower.bouncy {
            eco.ads.showRewarded(this, onReward = { vm.grantFreePower() }, onUnavailable = { adNotReady() })
        }
        onBackPressedDispatcher.addCallback(this) { showPause() }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { vm.engine.collect { b.surface.engine = it } }
                launch { vm.hud.collect { render(it) } }
                launch { vm.freePowerAvailable.collect { b.btnFreePower.isVisible = it } }
                launch { vm.events.collect { handle(it) } }
            }
        }

        if (vm.level == 1 && !eco.store.helpShown) {
            eco.store.helpShown = true
            b.root.post { CommonDialogs.help(this) }
        }
    }

    private fun render(h: HudSnapshot?) {
        b.levelText.text = getString(R.string.level_n, vm.level)
        if (h == null) return
        b.scoreText.text = getString(R.string.score_n, h.score)
        b.movesText.text = h.moves.toString()
        if (h.moves != lastMoves) {
            if (lastMoves >= 0) {
                b.movesBox.scaleX = 1.18f; b.movesBox.scaleY = 1.18f
                b.movesBox.animate().scaleX(1f).scaleY(1f).setDuration(220).start()
            }
            lastMoves = h.moves
            b.movesBox.setBackgroundResource(if (h.moves <= 5) R.drawable.circle_moves_low else R.drawable.circle_moves)
        }
        if (b.goals.childCount != h.goals.size) {
            b.goals.removeAllViews()
            repeat(h.goals.size) {
                b.goals.addView(GoalChipView(this), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = dp(5f); marginEnd = dp(5f)
                })
            }
        }
        h.goals.forEachIndexed { i, g -> (b.goals.getChildAt(i) as GoalChipView).set(g) }
        b.boostBar.set(h.boost, h.boostReady)
    }

    private fun handle(e: GameEvent) {
        dialog?.dismiss()
        when (e) {
            is GameEvent.Won -> showWin(e)
            is GameEvent.OutOfMoves -> showOutOfMoves(e)
        }
    }

    private fun showWin(e: GameEvent.Won) {
        val d = EcoDialog(this).title(getString(R.string.level_complete))
        val stars = StarsView(this, e.stars).apply {
            onStar = { i -> eco.sound.play(Sfx.STAR, 1f, 1f + i * 0.15f); eco.haptics.pulse(0.3f + i * 0.2f) }
        }
        d.view(stars, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8f); bottomMargin = dp(4f)
        })
        d.view(Ui.text(this, getString(R.string.score_n, e.score), 26f, 0xFFFFFFFF.toInt()).apply { gravity = Gravity.CENTER })
        val best = if (e.newBest) getString(R.string.new_best) else getString(R.string.best_n, eco.store.best(e.level))
        d.view(Ui.text(this, best, 16f, 0xFFFFE27A.toInt(), bold = !e.newBest).apply { gravity = Gravity.CENTER })
        if (e.hasNext) {
            d.button(getString(R.string.next_level), R.drawable.btn_green) {
                eco.ads.onLevelTransition(this) { lastMoves = -1; vm.nextLevel() }
            }
        }
        d.button(getString(R.string.menu), R.drawable.btn_blue) {
            eco.ads.onLevelTransition(this) { finish() }
        }
        d.setCancelable(false)
        dialog = d
        d.show()
    }

    private fun showOutOfMoves(e: GameEvent.OutOfMoves) {
        val d = EcoDialog(this).title(getString(R.string.out_of_moves)).message(getString(R.string.out_of_moves_msg))
        if (e.canBuyMoves) {
            d.button(getString(if (RemoveAds.owned()) R.string.fx_moves_added else R.string.watch_ad_moves), R.drawable.btn_orange) {
                eco.ads.showRewarded(this, onReward = { vm.grantExtraMoves() }, onUnavailable = {
                    adNotReady()
                    showOutOfMoves(e)
                })
            }
        }
        d.button(getString(R.string.retry), R.drawable.btn_green) {
            eco.ads.onLevelTransition(this) { lastMoves = -1; vm.restart() }
        }
        d.button(getString(R.string.menu), R.drawable.btn_blue) {
            eco.ads.onLevelTransition(this) { finish() }
        }
        d.setCancelable(false)
        dialog = d
        d.show()
    }

    private fun showPause() {
        if (dialog?.isShowing == true) return
        val d = EcoDialog(this).title(getString(R.string.paused))
            .button(getString(R.string.resume), R.drawable.btn_green)
            .button(getString(R.string.restart), R.drawable.btn_orange) { lastMoves = -1; vm.restart() }
            .button(getString(R.string.how_to_play), R.drawable.btn_purple) { CommonDialogs.help(this) }
            .button(getString(R.string.settings), R.drawable.btn_blue) { CommonDialogs.settings(this) }
            .button(getString(R.string.menu), R.drawable.btn_red) { finish() }
        dialog = d
        d.show()
    }

    private fun adNotReady() {
        Toast.makeText(this, R.string.ad_not_ready, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        dialog?.dismiss()
        super.onDestroy()
    }
}
