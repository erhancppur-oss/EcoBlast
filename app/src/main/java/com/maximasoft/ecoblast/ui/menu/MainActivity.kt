package com.maximasoft.ecoblast.ui.menu

import com.maximasoft.ecoblast.kit.RemoveAds
import com.maximasoft.ecoblast.ui.common.dp
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.maximasoft.ecoblast.EcoBlastApp
import com.maximasoft.ecoblast.R
import com.maximasoft.ecoblast.data.LevelRepository
import com.maximasoft.ecoblast.databinding.ActivityMainBinding
import com.maximasoft.ecoblast.eco
import com.maximasoft.ecoblast.ui.common.CommonDialogs
import com.maximasoft.ecoblast.ui.common.bouncy
import com.maximasoft.ecoblast.ui.game.GameActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.min

data class MenuState(val level: Int, val stars: Int)

class MenuViewModel(app: Application) : AndroidViewModel(app) {
    private val store = (app as EcoBlastApp).store
    private val _state = MutableStateFlow(read())
    val state: StateFlow<MenuState> = _state.asStateFlow()

    fun refresh() { _state.value = read() }

    private fun read() = MenuState(min(store.unlocked, LevelRepository.MAX_LEVEL), store.totalStars())
}

class MainActivity : AppCompatActivity() {
    private lateinit var b: ActivityMainBinding
    private val vm: MenuViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)

        ViewCompat.setOnApplyWindowInsetsListener(b.root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            b.content.updatePadding(top = bars.top)
            b.bannerHolder.updatePadding(bottom = bars.bottom)
            insets
        }
        b.bannerHolder.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            b.bottomSpace.minimumHeight = v.height
        }

        eco.ads.gatherConsent(this)
        eco.ads.bindBanner(this, b.bannerContainer)

        b.btnPlay.bouncy { startGame(vm.state.value.level) }
        b.btnLevels.bouncy { CommonDialogs.levelSelect(this) { startGame(it) } }
        b.btnHelp.bouncy { CommonDialogs.help(this) }
        b.btnSettings.bouncy { CommonDialogs.settings(this) }
        // buy once, all ads off
        noAds = android.widget.TextView(this, null, 0, R.style.EcoText).apply {
            gravity = android.view.Gravity.CENTER
            textSize = 15.5f
            maxLines = 2
            setBackgroundResource(R.drawable.btn_red)
            setPadding(dp(12f), dp(9f), dp(12f), dp(14f))
            bouncy { RemoveAds.open(this@MainActivity) }
        }
        val lp = android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12f) }
        b.content.addView(noAds, b.content.indexOfChild(b.btnSettings) + 1, lp)
        RemoveAds.addListener(adsChanged)

        // Idle "breathing" on the play button.
        b.btnPlay.post { breathe(b.btnPlay) }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                vm.state.collect { s ->
                    b.levelLabel.text = getString(R.string.level_n, s.level)
                    b.starsText.text = getString(R.string.stars_total, s.stars)
                }
            }
        }
    }

    private fun breathe(v: View) {
        if (isFinishing) return
        v.animate().scaleX(1.04f).scaleY(1.04f).setDuration(700).withEndAction {
            v.animate().scaleX(1f).scaleY(1f).setDuration(700).withEndAction { breathe(v) }.start()
        }.start()
    }

    private lateinit var noAds: android.widget.TextView
    private val adsChanged = RemoveAds.Changed { showOwned() }

    private fun showOwned() {
        noAds.text = RemoveAds.label(this)
        noAds.isEnabled = !RemoveAds.owned()
        noAds.alpha = if (RemoveAds.owned()) 0.75f else 1f
    }

    override fun onDestroy() {
        RemoveAds.removeListener(adsChanged)
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        showOwned()
        vm.refresh()
    }

    private fun startGame(level: Int) {
        startActivity(Intent(this, GameActivity::class.java).putExtra(GameActivity.EXTRA_LEVEL, level))
    }
}
