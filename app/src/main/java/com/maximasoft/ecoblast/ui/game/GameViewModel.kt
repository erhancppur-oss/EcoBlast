package com.maximasoft.ecoblast.ui.game

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.maximasoft.ecoblast.EcoBlastApp
import com.maximasoft.ecoblast.R
import com.maximasoft.ecoblast.data.LevelRepository
import com.maximasoft.ecoblast.game.engine.EngineCallbacks
import com.maximasoft.ecoblast.game.engine.FxTexts
import com.maximasoft.ecoblast.game.engine.GameEngine
import com.maximasoft.ecoblast.game.engine.HudSnapshot
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

sealed interface GameEvent {
    data class Won(val level: Int, val score: Int, val stars: Int, val newBest: Boolean, val hasNext: Boolean) : GameEvent
    data class OutOfMoves(val canBuyMoves: Boolean) : GameEvent
}

/**
 * MVVM: owns the [GameEngine] for the current level (survives configuration changes), exposes HUD
 * state as StateFlows and one-shot results as events, and saves progress.
 */
class GameViewModel(app: Application) : AndroidViewModel(app), EngineCallbacks {

    companion object {
        const val MAX_EXTRA_MOVES = 2
    }

    private val eco = app as EcoBlastApp

    private val _engine = MutableStateFlow<GameEngine?>(null)
    val engine: StateFlow<GameEngine?> = _engine.asStateFlow()

    private val _hud = MutableStateFlow<HudSnapshot?>(null)
    val hud: StateFlow<HudSnapshot?> = _hud.asStateFlow()

    private val _freePowerAvailable = MutableStateFlow(true)
    val freePowerAvailable: StateFlow<Boolean> = _freePowerAvailable.asStateFlow()

    private val _events = Channel<GameEvent>(Channel.BUFFERED)
    val events: Flow<GameEvent> = _events.receiveAsFlow()

    var level = 0
        private set
    private var attempt = 0
    private var extraMovesUsed = 0

    fun load(n: Int) {
        if (n == level && _engine.value != null) return
        level = n.coerceIn(1, LevelRepository.MAX_LEVEL)
        attempt = 0
        newEngine()
    }

    fun restart() {
        attempt++
        newEngine()
    }

    fun nextLevel() = load((level + 1).coerceAtMost(LevelRepository.MAX_LEVEL))

    private fun newEngine() {
        extraMovesUsed = 0
        _freePowerAvailable.value = true
        _hud.value = null
        val spec = eco.levels.level(level)
        val ctx = getApplication<Application>()
        val texts = FxTexts(
            great = ctx.getString(R.string.fx_great),
            awesome = ctx.getString(R.string.fx_awesome),
            ecoCombo = ctx.getString(R.string.fx_eco_combo),
            shuffle = ctx.getString(R.string.fx_shuffle),
            healed = ctx.getString(R.string.fx_planet_healed),
            boost = ctx.getString(R.string.fx_eco_boost),
            turbine = ctx.getString(R.string.fx_turbine),
            bomb = ctx.getString(R.string.fx_bomb),
            flare = ctx.getString(R.string.fx_flare),
            lastMoves = ctx.getString(R.string.fx_last_moves),
            movesAdded = ctx.getString(R.string.fx_moves_added),
            gift = ctx.getString(R.string.fx_gift),
            levelTitle = ctx.getString(R.string.level_n, level),
        )
        _engine.value = GameEngine(spec, spec.seed + attempt * 7919L, eco.feedback, texts, this)
    }

    fun useBoost() { _engine.value?.useBoost() }

    fun grantExtraMoves() {
        extraMovesUsed++
        _engine.value?.addMoves(5)
    }

    fun grantFreePower() {
        _freePowerAvailable.value = false
        _engine.value?.giftPower()
    }

    // ------------------------------------------------------------------ engine callbacks (game thread)

    override fun onHud(h: HudSnapshot) { _hud.value = h }

    override fun onWon(score: Int) {
        val spec = eco.levels.level(level)
        val stars = spec.starsFor(score)
        val newBest = eco.store.recordWin(level, score, stars)
        _events.trySend(GameEvent.Won(level, score, stars, newBest, level < LevelRepository.MAX_LEVEL))
    }

    override fun onOutOfMoves() {
        _events.trySend(GameEvent.OutOfMoves(extraMovesUsed < MAX_EXTRA_MOVES))
    }
}
