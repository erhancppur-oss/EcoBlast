package com.maximasoft.ecoblast.game.engine

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.maximasoft.ecoblast.feedback.Feedback
import com.maximasoft.ecoblast.feedback.Sfx
import com.maximasoft.ecoblast.game.fx.Beams
import com.maximasoft.ecoblast.game.fx.FloatingTexts
import com.maximasoft.ecoblast.game.fx.ParticleSystem
import com.maximasoft.ecoblast.game.fx.ScreenShake
import com.maximasoft.ecoblast.game.logic.Board
import com.maximasoft.ecoblast.game.logic.BoardListener
import com.maximasoft.ecoblast.game.logic.Terrain
import com.maximasoft.ecoblast.game.model.Block
import com.maximasoft.ecoblast.game.model.GoalProgress
import com.maximasoft.ecoblast.game.model.Kind
import com.maximasoft.ecoblast.game.model.LevelSpec
import com.maximasoft.ecoblast.game.render.BlockArt
import com.maximasoft.ecoblast.game.render.Palette
import com.maximasoft.ecoblast.game.render.TerrainArt
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Localized texts the engine pops on screen. */
class FxTexts(
    val great: String, val awesome: String, val ecoCombo: String, val shuffle: String,
    val healed: String, val boost: String, val turbine: String, val bomb: String, val flare: String,
    val lastMoves: String, val movesAdded: String, val gift: String, val levelTitle: String,
)

data class HudSnapshot(
    val moves: Int,
    val score: Int,
    val goals: List<GoalProgress>,
    val boost: Float,
    val boostReady: Boolean,
)

interface EngineCallbacks {
    fun onHud(h: HudSnapshot)
    fun onWon(score: Int)
    fun onOutOfMoves()
}

/**
 * Owns one level: the [Board] rules plus all animation, effects and drawing. Runs entirely on the game
 * loop thread; other threads talk to it through [post].
 */
class GameEngine(
    val spec: LevelSpec,
    seed: Long,
    private val feedback: Feedback,
    private val fx: FxTexts,
    private val callbacks: EngineCallbacks,
) : BoardListener {

    enum class Phase { INTRO, PLAYING, FINALE, WON, LOST }

    private companion object {
        const val GRAVITY = 42f          // cells / s²
        const val SPRING_K = 320f
        const val SPRING_D = 13f
        const val HINT_DELAY = 5.5f
    }

    val board = Board(spec, Random(seed)).also { it.listener = this }
    private val rng = Random(seed * 31 + 17)
    private val commands = ConcurrentLinkedQueue<() -> Unit>()

    // ---- layout
    private var width = 0
    private var height = 0
    private var topReserve = 0f
    private var bottomReserve = 0f
    private var cs = 0f
    private var bx = 0f
    private var by = 0f
    private var laidOut = false
    private val boardRect = RectF()
    private val panelRect = RectF()

    // ---- art & effects
    private val blockArt = BlockArt()
    private val terrainArt = TerrainArt()
    private val particles = ParticleSystem()
    private val floating = FloatingTexts()
    private val shake = ScreenShake()
    private val beams = Beams()

    private class Ghost(
        val kind: Kind, val flare: Kind, val x0: Float, val y0: Float, var delay: Float,
        val tx: Float, val ty: Float, val merge: Boolean,
    ) {
        var t = 0f
        var started = false
        var beamX = Float.NaN
        var beamY = Float.NaN
    }

    private val ghosts = ArrayList<Ghost>()
    private val terrainAnim = FloatArray(board.size) { 1f }
    private val terrainFrom = IntArray(board.size)

    // ---- state
    var phase = Phase.INTRO
        private set
    private var phaseTime = 0f
    private var time = 0f
    private var idle = 0f
    private var hint: Set<Int> = emptySet()
    private var lastHud: HudSnapshot? = null
    private var warnedLastMoves = false
    private var resultSent = false
    private var pendingGifts = 0
    private var fireX = Float.NaN
    private var fireY = Float.NaN
    private var fireIsFlare = false
    private var fireColor = 0

    // ---- paints
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dst = RectF()
    private var skyShader: Shader? = null
    private var sunShader: Shader? = null
    private val hillFar = Path()
    private val hillNear = Path()

    fun post(cmd: () -> Unit) { commands.add(cmd) }

    // ------------------------------------------------------------------ public commands (any thread)

    fun tap(px: Float, py: Float) = post { handleTap(px, py) }

    fun layout(w: Int, h: Int, top: Float, bottom: Float) = post { doLayout(w, h, top, bottom) }

    fun useBoost() = post {
        if (phase == Phase.PLAYING && settled()) board.useBoost()
    }

    fun addMoves(n: Int) = post {
        board.addMoves(n)
        if (phase == Phase.LOST) { setPhase(Phase.PLAYING); resultSent = false }
        warnedLastMoves = board.movesLeft <= 5
        bigText(fx.movesAdded, 0xFF7DF0A0.toInt())
        feedback.sfx(Sfx.POWER)
    }

    fun giftPower() = post { pendingGifts++ }

    // ------------------------------------------------------------------ layout

    private fun doLayout(w: Int, h: Int, top: Float, bottom: Float) {
        if (w <= 0 || h <= 0) return
        width = w; height = h; topReserve = top; bottomReserve = bottom
        val margin = w * 0.035f
        val availW = w - margin * 2
        val availH = (h - top - bottom - margin * 2).coerceAtLeast(h * 0.4f)
        cs = min(availW / (board.cols + 0.4f), availH / (board.rows + 0.4f))
        bx = (w - cs * board.cols) / 2f
        by = top + margin + (availH - cs * board.rows) / 2f
        boardRect.set(bx, by, bx + cs * board.cols, by + cs * board.rows)
        val pad = cs * 0.18f
        panelRect.set(boardRect.left - pad, boardRect.top - pad, boardRect.right + pad, boardRect.bottom + pad)
        blockArt.build(cs.toInt())
        terrainArt.build(cs.toInt())

        skyShader = LinearGradient(0f, 0f, 0f, h.toFloat(),
            intArrayOf(0xFF3FAEE8.toInt(), 0xFF8EDDF7.toInt(), 0xFFCFF5D8.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        sunShader = RadialGradient(w * 0.82f, h * 0.08f, w * 0.45f,
            intArrayOf(0xCCFFF6C8.toInt(), 0x55FFE58A, 0x00FFE58A), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
        hill(hillFar, w.toFloat(), h.toFloat(), h * 0.78f, h * 0.05f, 1.3f, 0.6f)
        hill(hillNear, w.toFloat(), h.toFloat(), h * 0.86f, h * 0.05f, 2.1f, 2.2f)

        if (!laidOut) {
            laidOut = true
            // Intro: every block drops in, column by column.
            for (i in 0 until board.size) {
                val b = board.grid[i] ?: continue
                val r = i / board.cols
                val c = i % board.cols
                b.x = c.toFloat()
                b.y = r - board.rows - 1.2f - c * 0.22f
                b.vy = 0f
            }
            bigText(fx.levelTitle, 0xFFFFE27A.toInt(), 1.6f)
            publishHud()
        }
    }

    private fun hill(path: Path, w: Float, h: Float, base: Float, amp: Float, freq: Float, phase: Float) {
        path.reset()
        path.moveTo(0f, h)
        var x = 0f
        while (x <= w + 10f) {
            path.lineTo(x, base - amp * (0.6f * sin(x / w * PI.toFloat() * freq + phase) + 0.4f * sin(x / w * PI.toFloat() * freq * 2.3f + phase * 2f)))
            x += 12f
        }
        path.lineTo(w, h)
        path.close()
    }

    // ------------------------------------------------------------------ input

    private fun handleTap(px: Float, py: Float) {
        if (phase != Phase.PLAYING || board.busy || cs <= 0f) return
        val c = floor((px - bx) / cs).toInt()
        val r = floor((py - by) / cs).toInt()
        if (!board.inside(r, c)) return
        val b = board.grid[board.idx(r, c)] ?: return
        if (abs(b.y - r) > 0.08f) return
        idle = 0f
        hint = emptySet()
        board.tap(r, c)
    }

    // ------------------------------------------------------------------ update

    fun update(dtRaw: Float) {
        while (true) { val cmd = commands.poll() ?: break; cmd() }
        if (!laidOut) return
        val dt = dtRaw.coerceIn(0f, 0.05f)
        time += dt
        phaseTime += dt

        board.update(dt)
        animateBlocks(dt)
        updateGhosts(dt)
        updateTerrain(dt)
        ambient(dt)
        particles.update(dt)
        floating.update(dt)
        beams.update(dt)
        shake.update(dt, cs * 0.35f)

        if (pendingGifts > 0 && settled() && phase == Phase.PLAYING) {
            val kind = listOf(Kind.BOMB, Kind.TURBINE_H, Kind.TURBINE_V, Kind.BOMB)[rng.nextInt(4)]
            if (board.grantPower(kind)) {
                pendingGifts--
                bigText(fx.gift, 0xFFFFC2F0.toInt())
            }
        }

        updatePhase(dt)
        publishHud()
    }

    private fun setPhase(p: Phase) { phase = p; phaseTime = 0f }

    private fun updatePhase(dt: Float) {
        when (phase) {
            Phase.INTRO -> if (phaseTime > 0.5f && settled()) setPhase(Phase.PLAYING)
            Phase.PLAYING -> if (settled()) {
                when {
                    board.goalsMet() -> {
                        setPhase(Phase.FINALE)
                        bigText(fx.healed, 0xFF8CFF7A.toInt(), 1.5f)
                        feedback.sfx(Sfx.COMBO)
                        feedback.hapticWave()
                        confetti()
                    }
                    board.movesLeft <= 0 -> {
                        setPhase(Phase.LOST)
                        feedback.sfx(Sfx.LOSE)
                        feedback.haptic(0.4f)
                    }
                    else -> {
                        idle += dt
                        if (idle > HINT_DELAY && hint.isEmpty()) {
                            hint = board.allGroups().maxByOrNull { it.size }?.toSet() ?: emptySet()
                        }
                    }
                }
            }
            Phase.FINALE -> if (phaseTime > 1.1f && settled()) {
                if (board.finaleStep()) {
                    phaseTime = 0.85f
                } else {
                    setPhase(Phase.WON)
                    feedback.sfx(Sfx.WIN)
                    confetti()
                }
            }
            Phase.WON -> if (phaseTime > 0.7f && !resultSent) { resultSent = true; callbacks.onWon(board.score) }
            Phase.LOST -> if (phaseTime > 0.45f && !resultSent) { resultSent = true; callbacks.onOutOfMoves() }
        }
        if (phase == Phase.PLAYING && !warnedLastMoves && board.movesLeft in 1..5 && spec.moves > 8) {
            warnedLastMoves = true
            bigText(fx.lastMoves, 0xFFFF8A6A.toInt())
        }
    }

    private fun publishHud() {
        val snap = HudSnapshot(
            moves = board.movesLeft,
            score = board.score,
            goals = board.goalProgress(),
            boost = board.boost,
            boostReady = board.boost >= 1f && phase == Phase.PLAYING,
        )
        if (snap != lastHud) { lastHud = snap; callbacks.onHud(snap) }
    }

    private fun settled(): Boolean {
        if (board.busy || ghosts.isNotEmpty()) return false
        for (i in 0 until board.size) {
            val b = board.grid[i] ?: continue
            if (b.y != (i / board.cols).toFloat() || b.x != (i % board.cols).toFloat()) return false
        }
        return true
    }

    private fun animateBlocks(dt: Float) {
        for (i in 0 until board.size) {
            val b = board.grid[i] ?: continue
            val ty = (i / board.cols).toFloat()
            val tx = (i % board.cols).toFloat()
            if (b.y < ty) {
                b.vy += GRAVITY * dt
                b.y += b.vy * dt
                if (b.y >= ty) {
                    val impact = b.vy
                    b.y = ty
                    b.vy = 0f
                    b.squashV += min(impact * 0.11f, 2.8f)
                }
            } else if (b.y > ty) {
                b.y = max(ty, b.y - max((b.y - ty) * dt * 10f, dt * 0.6f))
            }
            if (b.x != tx) {
                b.x += (tx - b.x) * min(1f, dt * 11f)
                if (abs(tx - b.x) < 0.01f) b.x = tx
            }
            if (b.squash != 0f || b.squashV != 0f) {
                b.squashV += (-SPRING_K * b.squash - SPRING_D * b.squashV) * dt
                b.squash += b.squashV * dt
                if (abs(b.squash) < 0.002f && abs(b.squashV) < 0.02f) { b.squash = 0f; b.squashV = 0f }
            }
            if (b.appear < 1f) b.appear = min(1f, b.appear + dt * 3.5f)
            if (b.wiggle > 0f) b.wiggle = max(0f, b.wiggle - dt * 2.5f)
        }
    }

    private fun updateGhosts(dt: Float) {
        val it = ghosts.iterator()
        while (it.hasNext()) {
            val g = it.next()
            if (g.delay > 0f) { g.delay -= dt; continue }
            if (!g.started) {
                g.started = true
                if (!g.merge) burst(g.kind, g.flare, px(g.x0), py(g.y0), 1f)
                if (!g.beamX.isNaN()) beams.add(g.beamX, g.beamY, px(g.x0), py(g.y0), Palette.main(g.flare), cs * 0.16f, 0.3f)
            }
            g.t += dt
            val dur = if (g.merge) 0.17f else 0.11f
            if (g.t >= dur) {
                if (g.merge) sparkle(px(g.tx), py(g.ty), 3)
                it.remove()
            }
        }
    }

    private fun updateTerrain(dt: Float) {
        for (i in 0 until board.size) {
            val a = terrainAnim[i]
            if (a >= 1f) continue
            val n = min(1f, a + dt * 3.2f)
            terrainAnim[i] = n
            if (a < 0f && n >= 0f) terrainBurst(i)
        }
    }

    private fun ambient(dt: Float) {
        // Embers above magma, rare sparkles above forest.
        for (i in 0 until board.size) {
            val b = board.grid[i] ?: continue
            if (b.kind == Kind.MAGMA && rng.nextFloat() < dt * 1.6f) {
                particles.emit(ParticleSystem.EMBER, px(b.x) + rnd(-0.3f, 0.3f) * cs, py(b.y) - cs * 0.2f,
                    rnd(-0.2f, 0.2f) * cs, -rnd(0.6f, 1.2f) * cs, rnd(0.6f, 1.1f), cs * rnd(0.03f, 0.06f), 0xFFFFA53A.toInt())
            }
        }
    }

    // ------------------------------------------------------------------ board events

    override fun onBlockPopped(block: Block, r: Int, c: Int, delay: Float, mergeInto: Int) {
        val merge = mergeInto >= 0
        val g = Ghost(
            block.kind, block.flareColor, block.x, block.y, delay,
            if (merge) (mergeInto % board.cols).toFloat() else 0f,
            if (merge) (mergeInto / board.cols).toFloat() else 0f,
            merge,
        )
        if (fireIsFlare && !merge) { g.beamX = fireX; g.beamY = fireY }
        ghosts.add(g)
        if (block.kind == Kind.YELLOW) {
            // Sun energy flies up to the Eco-Boost bar.
            val x = px(block.x)
            val y = py(block.y)
            repeat(2) {
                particles.emit(ParticleSystem.STAR, x, y, rnd(-1f, 1f) * cs, -rnd(6f, 9f) * cs, 0.8f, cs * 0.28f, Palette.SUN,
                    gravity = cs * 2f, rotation = rnd(0f, 360f), spin = rnd(-300f, 300f))
            }
        }
    }

    override fun onTerrainChanged(r: Int, c: Int, from: Int, to: Int, delay: Float) {
        val i = board.idx(r, c)
        if (terrainAnim[i] >= 1f) terrainFrom[i] = from
        terrainAnim[i] = -delay - 0.001f
    }

    override fun onObstacleHit(block: Block, r: Int, c: Int, broken: Boolean, delay: Float) {
        val x = px(block.x)
        val y = py(block.y)
        if (broken) {
            ghosts.add(Ghost(Kind.STONE, Kind.BLUE, block.x, block.y, delay, 0f, 0f, false))
            feedback.sfx(Sfx.STONE)
            feedback.haptic(0.35f)
            floating.add("+120", x, y, 0xFFE0E6EE.toInt(), cs * 0.42f)
        } else {
            block.wiggle = 0.8f
            block.squashV += 1.5f
            repeat(7) {
                particles.emit(ParticleSystem.SMOKE, x + rnd(-0.3f, 0.3f) * cs, y + rnd(-0.2f, 0.2f) * cs,
                    rnd(-0.4f, 0.4f) * cs, -rnd(0.8f, 1.6f) * cs, rnd(0.6f, 1f), cs * rnd(0.12f, 0.2f), 0xCCFFFFFF.toInt(), dragK = 1.2f)
            }
            repeat(6) {
                particles.emit(ParticleSystem.EMBER, x, y, rnd(-2f, 2f) * cs, -rnd(1f, 3f) * cs, rnd(0.4f, 0.7f), cs * 0.05f,
                    0xFFFF9A3A.toInt(), gravity = cs * 8f)
            }
            feedback.sfx(Sfx.STEAM, 0.8f)
            feedback.haptic(0.2f)
        }
    }

    override fun onPowerCreated(block: Block, r: Int, c: Int, fromGroup: Boolean) {
        block.appear = 0f
        val x = px(c.toFloat())
        val y = py(r.toFloat())
        particles.emit(ParticleSystem.RING, x, y, 0f, 0f, 0.4f, cs * 1.1f, 0xFFFFFFFF.toInt())
        sparkle(x, y, 8)
        if (phase != Phase.FINALE) {
            val name = when (block.kind) {
                Kind.TURBINE_H, Kind.TURBINE_V -> fx.turbine
                Kind.BOMB -> fx.bomb
                else -> fx.flare
            }
            floating.add(name, x.coerceIn(boardRect.left + cs * 1.6f, boardRect.right - cs * 1.6f), y + cs * 0.55f,
                Palette.main(block.kind), cs * 0.42f, life = 1.0f, rise = cs * 0.5f)
            feedback.sfx(Sfx.POWER)
        }
    }

    override fun onPowerFired(block: Block, r: Int, c: Int) {
        val x = px(c.toFloat())
        val y = py(r.toFloat())
        fireX = x; fireY = y
        fireIsFlare = block.kind == Kind.FLARE
        fireColor = Palette.main(block.flareColor)
        hint = emptySet()
        when (block.kind) {
            Kind.TURBINE_H, Kind.TURBINE_V -> {
                val horiz = block.kind == Kind.TURBINE_H
                if (horiz) beams.add(boardRect.left, y, boardRect.right, y, 0xFF8FF7E6.toInt(), cs * 0.7f, 0.4f)
                else beams.add(x, boardRect.top, x, boardRect.bottom, 0xFF8FF7E6.toInt(), cs * 0.7f, 0.4f)
                repeat(36) {
                    val t = rnd(-1f, 1f)
                    val sp = rnd(10f, 18f) * cs * (if (t < 0) -1f else 1f)
                    if (horiz) particles.emit(ParticleSystem.SPARK, x, y + rnd(-0.3f, 0.3f) * cs, sp, rnd(-1f, 1f) * cs, rnd(0.3f, 0.55f), cs * rnd(0.05f, 0.1f), 0xFFE8FFFF.toInt(), dragK = 2f)
                    else particles.emit(ParticleSystem.SPARK, x + rnd(-0.3f, 0.3f) * cs, y, rnd(-1f, 1f) * cs, sp, rnd(0.3f, 0.55f), cs * rnd(0.05f, 0.1f), 0xFFE8FFFF.toInt(), dragK = 2f)
                }
                repeat(10) {
                    particles.emit(ParticleSystem.LEAF, x, y, rnd(-6f, 6f) * cs, rnd(-6f, 6f) * cs, rnd(0.8f, 1.2f), cs * 0.22f,
                        if (rng.nextBoolean()) Palette.LEAF else 0xFFB8F27A.toInt(), gravity = cs * 3f, dragK = 2f, rotation = rnd(0f, 360f), spin = rnd(-500f, 500f))
                }
                feedback.sfx(Sfx.TURBINE)
                shake.add(0.35f)
                feedback.haptic(0.55f)
            }
            Kind.BOMB -> {
                particles.emit(ParticleSystem.RING, x, y, 0f, 0f, 0.5f, cs * 2.4f, 0xFFB8F27A.toInt())
                particles.emit(ParticleSystem.RING, x, y, 0f, 0f, 0.35f, cs * 1.6f, 0xFFFFFFFF.toInt())
                repeat(26) {
                    val a = rnd(0f, 6.283f)
                    val sp = rnd(3f, 9f) * cs
                    particles.emit(ParticleSystem.LEAF, x, y, cos(a) * sp, sin(a) * sp - cs * 2f, rnd(0.9f, 1.5f), cs * rnd(0.18f, 0.3f),
                        if (rng.nextBoolean()) Palette.LEAF else 0xFF8BE06A.toInt(), gravity = cs * 4f, dragK = 1.8f, rotation = rnd(0f, 360f), spin = rnd(-400f, 400f))
                }
                repeat(10) {
                    particles.emit(ParticleSystem.SMOKE, x + rnd(-1f, 1f) * cs, y + rnd(-1f, 1f) * cs, rnd(-1f, 1f) * cs, -rnd(0.5f, 1.5f) * cs,
                        rnd(0.6f, 1f), cs * rnd(0.3f, 0.5f), 0x99E6FFD8.toInt(), dragK = 1.5f)
                }
                feedback.sfx(Sfx.BOMB)
                shake.add(0.6f)
                feedback.haptic(0.9f)
            }
            Kind.FLARE -> {
                particles.emit(ParticleSystem.RING, x, y, 0f, 0f, 0.7f, cs * 5f, fireColor)
                particles.emit(ParticleSystem.RING, x, y, 0f, 0f, 0.5f, cs * 3f, 0xFFFFFFFF.toInt())
                repeat(30) {
                    val a = rnd(0f, 6.283f)
                    val sp = rnd(4f, 12f) * cs
                    particles.emit(ParticleSystem.STAR, x, y, cos(a) * sp, sin(a) * sp, rnd(0.6f, 1.1f), cs * rnd(0.2f, 0.35f),
                        if (rng.nextBoolean()) fireColor else 0xFFFFF4B0.toInt(), dragK = 2f, rotation = rnd(0f, 360f), spin = rnd(-400f, 400f))
                }
                feedback.sfx(Sfx.FLARE)
                shake.add(0.5f)
                feedback.hapticWave()
            }
            else -> Unit
        }
    }

    override fun onGroupPopped(kind: Kind, size: Int, r: Int, c: Int, points: Int) {
        val x = px(c.toFloat())
        val y = py(r.toFloat())
        feedback.sfx(Sfx.POP, 0.9f, 1.25f - min(size, 10) * 0.04f + rnd(-0.04f, 0.04f))
        if (size >= 5) feedback.sfx(Sfx.POP_BIG, 0.9f)
        when (kind) {
            Kind.BLUE -> feedback.sfx(Sfx.WATER, 0.7f, rnd(0.9f, 1.15f))
            Kind.GREEN -> feedback.sfx(Sfx.LEAF, 0.8f, rnd(0.9f, 1.1f))
            Kind.YELLOW -> feedback.sfx(Sfx.SUN, 0.6f, rnd(0.95f, 1.1f))
            Kind.PURPLE -> feedback.sfx(Sfx.STAR, 0.45f, rnd(0.9f, 1.2f))
            else -> Unit
        }
        feedback.haptic(0.1f + size * 0.06f)
        if (size >= 4) shake.add(min(0.5f, 0.08f * (size - 3)))
        floating.add("+$points", x, y, Palette.main(kind), cs * (0.42f + min(size, 12) * 0.02f))
        val combo = when {
            size >= Board.FLARE_MIN -> fx.awesome
            size >= Board.BOMB_MIN -> fx.ecoCombo
            size >= Board.TURBINE_MIN -> fx.great
            else -> null
        }
        if (combo != null) {
            bigText(combo, Palette.main(kind), high = true)
            feedback.sfx(Sfx.COMBO, 0.8f)
        }
    }

    override fun onInvalidTap(block: Block, r: Int, c: Int) {
        block.wiggle = 1f
        feedback.sfx(Sfx.CLICK, 0.4f, 0.7f)
        feedback.haptic(0.05f)
    }

    override fun onShuffled() {
        bigText(fx.shuffle, 0xFFFFFFFF.toInt())
        feedback.sfx(Sfx.SHUFFLE)
    }

    override fun onBoostUsed(cells: List<Int>) {
        bigText(fx.boost, Palette.SUN, 1.3f)
        feedback.sfx(Sfx.BOOST)
        feedback.hapticWave()
        shake.add(0.3f)
        for (j in cells) {
            val x = px((j % board.cols).toFloat())
            val y = py((j / board.cols).toFloat())
            beams.add(x, boardRect.top - cs, x, y, Palette.SUN, cs * 0.35f, 0.6f)
            sparkle(x, y, 4)
        }
    }

    override fun onActionFinished() {
        fireIsFlare = false
    }

    // ------------------------------------------------------------------ effects helpers

    private fun px(cx: Float) = bx + (cx + 0.5f) * cs
    private fun py(cy: Float) = by + (cy + 0.5f) * cs
    private fun rnd(a: Float, b: Float) = a + rng.nextFloat() * (b - a)

    private fun bigText(text: String, color: Int, scale: Float = 1f, high: Boolean = false) {
        if (cs <= 0f) return
        val y = if (high) boardRect.top + cs * 1.1f else boardRect.top + boardRect.height() * 0.42f
        floating.add(text, (boardRect.left + boardRect.right) / 2f, y,
            color, cs * 0.9f * scale, life = 1.25f, rise = cs * 1.2f, big = true)
    }

    private fun sparkle(x: Float, y: Float, n: Int) {
        repeat(n) {
            val a = rnd(0f, 6.283f)
            val sp = rnd(1.5f, 4f) * cs
            particles.emit(ParticleSystem.STAR, x, y, cos(a) * sp, sin(a) * sp, rnd(0.4f, 0.7f), cs * rnd(0.15f, 0.25f),
                0xFFFFFFFF.toInt(), dragK = 3f, rotation = rnd(0f, 360f), spin = rnd(-300f, 300f))
        }
    }

    private fun confetti() {
        if (cs <= 0f) return
        val cols = intArrayOf(Palette.WATER, Palette.LEAF, Palette.SUN, 0xFFD07CFF.toInt(), 0xFFFFFFFF.toInt())
        repeat(90) {
            val x = rnd(0f, width.toFloat())
            particles.emit(ParticleSystem.PETAL, x, boardRect.top - cs * rnd(0.5f, 3f), rnd(-1f, 1f) * cs, rnd(1f, 4f) * cs,
                rnd(1.6f, 2.6f), cs * rnd(0.16f, 0.26f), cols[rng.nextInt(cols.size)], gravity = cs * 2f, dragK = 0.6f,
                rotation = rnd(0f, 360f), spin = rnd(-360f, 360f))
        }
    }

    private fun burst(kind: Kind, flare: Kind, x: Float, y: Float, power: Float) {
        val s = cs
        when (kind) {
            Kind.BLUE -> {
                repeat(10) {
                    val a = rnd(PI.toFloat() * 1.05f, PI.toFloat() * 1.95f)
                    val sp = rnd(3f, 7f) * s * power
                    particles.emit(ParticleSystem.DROP, x, y, cos(a) * sp, sin(a) * sp, rnd(0.45f, 0.8f), s * rnd(0.13f, 0.22f),
                        if (rng.nextBoolean()) Palette.WATER else 0xFFA8E6FF.toInt(), gravity = s * 18f)
                }
            }
            Kind.GREEN -> repeat(8) {
                val a = rnd(0f, 6.283f)
                val sp = rnd(2f, 5f) * s * power
                particles.emit(ParticleSystem.LEAF, x, y, cos(a) * sp, sin(a) * sp - s * 1.5f, rnd(0.8f, 1.3f), s * rnd(0.18f, 0.26f),
                    if (rng.nextBoolean()) Palette.LEAF else 0xFF9BEA6A.toInt(), gravity = s * 4f, dragK = 1.6f,
                    rotation = rnd(0f, 360f), spin = rnd(-420f, 420f))
            }
            Kind.YELLOW -> repeat(6) {
                val a = rnd(0f, 6.283f)
                val sp = rnd(2f, 5f) * s * power
                particles.emit(ParticleSystem.STAR, x, y, cos(a) * sp, sin(a) * sp, rnd(0.5f, 0.8f), s * rnd(0.18f, 0.28f),
                    if (rng.nextBoolean()) Palette.SUN else 0xFFFFF4B0.toInt(), dragK = 2f, rotation = rnd(0f, 360f), spin = rnd(-300f, 300f))
            }
            Kind.PURPLE -> repeat(9) {
                val a = rnd(0f, 6.283f)
                val sp = rnd(2f, 5f) * s * power
                particles.emit(ParticleSystem.PETAL, x, y, cos(a) * sp, sin(a) * sp - s, rnd(0.8f, 1.2f), s * rnd(0.14f, 0.2f),
                    if (rng.nextBoolean()) 0xFFE7A6FF.toInt() else 0xFFFFC8F0.toInt(), gravity = s * 3f, dragK = 1.5f,
                    rotation = rnd(0f, 360f), spin = rnd(-300f, 300f))
            }
            Kind.STONE, Kind.MAGMA -> {
                repeat(11) {
                    val a = rnd(PI.toFloat(), PI.toFloat() * 2f)
                    val sp = rnd(3f, 7f) * s
                    particles.emit(ParticleSystem.SHARD, x, y, cos(a) * sp, sin(a) * sp, rnd(0.5f, 0.9f), s * rnd(0.12f, 0.22f),
                        if (rng.nextBoolean()) 0xFF9AA1AB.toInt() else 0xFF6C737D.toInt(), gravity = s * 20f, rotation = rnd(0f, 360f), spin = rnd(-600f, 600f))
                }
                repeat(4) {
                    particles.emit(ParticleSystem.SMOKE, x, y, rnd(-1f, 1f) * s, -rnd(0.3f, 1f) * s, rnd(0.5f, 0.8f), s * 0.25f, 0x88D8D2C8.toInt(), dragK = 2f)
                }
            }
            else -> Unit
        }
        val col = if (kind == Kind.FLARE) Palette.main(flare) else Palette.main(kind)
        repeat(5) {
            val a = rnd(0f, 6.283f)
            val sp = rnd(2f, 6f) * s
            particles.emit(ParticleSystem.SPARK, x, y, cos(a) * sp, sin(a) * sp, rnd(0.25f, 0.45f), s * rnd(0.05f, 0.09f), col, dragK = 3f)
        }
        particles.emit(ParticleSystem.RING, x, y, 0f, 0f, 0.3f, s * 0.75f, col)
    }

    private fun terrainBurst(i: Int) {
        val x = px((i % board.cols).toFloat())
        val y = py((i / board.cols).toFloat())
        when (board.terrain[i]) {
            Terrain.WET -> {
                repeat(4) {
                    particles.emit(ParticleSystem.DROP, x + rnd(-0.3f, 0.3f) * cs, y + cs * 0.3f, rnd(-1.5f, 1.5f) * cs, -rnd(2f, 4f) * cs,
                        rnd(0.35f, 0.55f), cs * 0.12f, 0xFFBDEBFF.toInt(), gravity = cs * 16f)
                }
                particles.emit(ParticleSystem.RING, x, y + cs * 0.25f, 0f, 0f, 0.45f, cs * 0.6f, 0xFFBDEBFF.toInt())
            }
            Terrain.FOREST -> {
                repeat(4) {
                    particles.emit(ParticleSystem.LEAF, x + rnd(-0.3f, 0.3f) * cs, y + cs * 0.3f, rnd(-1.2f, 1.2f) * cs, -rnd(2f, 3.5f) * cs,
                        rnd(0.6f, 0.9f), cs * 0.16f, 0xFF7EE05A.toInt(), gravity = cs * 4f, dragK = 1.2f, rotation = rnd(0f, 360f), spin = rnd(-300f, 300f))
                }
                sparkle(x, y + cs * 0.3f, 2)
                feedback.sfx(Sfx.LEAF, 0.35f, rnd(1.1f, 1.4f))
            }
        }
    }

    // ------------------------------------------------------------------ drawing

    fun draw(c: Canvas) {
        if (!laidOut || cs <= 0f) {
            c.drawColor(0xFF7CCDEB.toInt())
            return
        }
        drawBackground(c)

        c.save()
        c.translate(shake.offsetX, shake.offsetY)
        c.rotate(shake.angle, width / 2f, height / 2f)

        // panel
        paint.shader = null
        paint.color = 0x40000000
        val rad = cs * 0.45f
        c.drawRoundRect(panelRect.left, panelRect.top + cs * 0.12f, panelRect.right, panelRect.bottom + cs * 0.12f, rad, rad, paint)
        paint.color = -1
        paint.shader = LinearGradient(0f, panelRect.top, 0f, panelRect.bottom, 0x8CFFFFFF.toInt(), 0x40FFFFFF, Shader.TileMode.CLAMP)
        c.drawRoundRect(panelRect, rad, rad, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = cs * 0.05f
        paint.color = 0xD9FFFFFF.toInt()
        c.drawRoundRect(panelRect, rad, rad, paint)
        paint.style = Paint.Style.FILL

        drawTerrain(c)

        c.save()
        c.clipRect(boardRect.left - cs * 0.1f, boardRect.top, boardRect.right + cs * 0.1f, boardRect.bottom + cs * 0.12f)
        drawBlocks(c)
        drawGhosts(c)
        drawTrees(c)
        c.restore()

        beams.draw(c)
        particles.draw(c)
        floating.draw(c)
        c.restore()
    }

    private fun drawBackground(c: Canvas) {
        paint.color = -1
        paint.shader = skyShader
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.color = -1
        paint.shader = sunShader
        c.drawRect(0f, 0f, width.toFloat(), height * 0.6f, paint)
        paint.shader = null

        // drifting clouds
        for (k in 0 until 3) {
            val speed = 8f + k * 5f
            val cx = ((time * speed + k * width * 0.43f) % (width * 1.4f)) - width * 0.2f
            val cy = height * (0.06f + k * 0.05f)
            val r = width * (0.06f + k * 0.012f)
            paint.color = 0x80FFFFFF.toInt()
            c.drawCircle(cx, cy, r, paint)
            c.drawCircle(cx + r * 0.9f, cy + r * 0.2f, r * 0.8f, paint)
            c.drawCircle(cx - r * 0.9f, cy + r * 0.25f, r * 0.7f, paint)
        }

        // Hills turn from dry to green as the player terraforms.
        var wet = 0
        var forest = 0
        for (t in board.terrain) { if (t == Terrain.FOREST) forest++ else if (t == Terrain.WET) wet++ }
        val g = ((forest + wet * 0.4f) / board.size).coerceIn(0f, 1f)
        paint.color = lerpColor(0xFFC9A26B.toInt(), 0xFF7FCB62.toInt(), g)
        c.drawPath(hillFar, paint)
        paint.color = lerpColor(0xFFA97C47.toInt(), 0xFF4FAE45.toInt(), g)
        c.drawPath(hillNear, paint)

        // floating light motes
        for (k in 0 until 14) {
            val sp = 12f + (k % 5) * 6f
            val x = (k * 97.3f + sin(time * 0.6f + k) * 20f) % width
            val y = height - ((time * sp + k * 151f) % (height * 1.1f))
            paint.color = 0x55FFFFFF
            c.drawCircle(x, y, cs * (0.05f + (k % 3) * 0.025f), paint)
        }
    }

    private fun lerpColor(a: Int, b: Int, t: Float): Int {
        val r = (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt()
        val g = (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt()
        val bl = (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt()
        return Color.rgb(r, g, bl)
    }

    private fun drawTerrain(c: Canvas) {
        for (i in 0 until board.size) {
            val r = i / board.cols
            val col = i % board.cols
            val left = bx + col * cs
            val top = by + r * cs
            val a = terrainAnim[i]
            val cur = board.terrain[i]
            if (a < 1f) {
                terrainArt.tile(terrainFrom[i], r, col)?.let {
                    bmpPaint.alpha = 255
                    dst.set(left, top, left + cs, top + cs)
                    c.drawBitmap(it, null, dst, bmpPaint)
                }
            }
            if (a > 0f) {
                terrainArt.tile(cur, r, col)?.let {
                    val k = if (a >= 1f) 1f else easeOutBack(a)
                    val sz = cs * (0.55f + 0.45f * k)
                    bmpPaint.alpha = (min(1f, a * 1.6f) * 255).toInt()
                    dst.set(left + (cs - sz) / 2, top + (cs - sz) / 2, left + (cs + sz) / 2, top + (cs + sz) / 2)
                    c.drawBitmap(it, null, dst, bmpPaint)
                }
            }
            if (cur == Terrain.WET && a >= 1f) {
                // moving glint on the river
                val ph = time * 1.3f + (r * 0.7f + col * 0.45f)
                paint.color = ((0x38 + 0x30 * sin(ph)).toInt().coerceIn(0, 255) shl 24) or 0xFFFFFF
                val gx = left + cs * (0.3f + 0.4f * ((ph * 0.25f) % 1f))
                c.drawOval(gx - cs * 0.12f, top + cs * 0.78f, gx + cs * 0.12f, top + cs * 0.86f, paint)
            }
        }
        bmpPaint.alpha = 255
    }

    private fun drawTrees(c: Canvas) {
        val tree = terrainArt.treeBitmap ?: return
        for (i in 0 until board.size) {
            if (board.terrain[i] != Terrain.FOREST) continue
            val a = terrainAnim[i]
            if (a <= 0f) continue
            val r = i / board.cols
            val col = i % board.cols
            val k = if (a >= 1f) 1f else easeOutBack(a)
            val sz = cs * 0.4f * k
            val left = bx + col * cs - cs * 0.02f
            val bottom = by + (r + 1) * cs - cs * 0.02f
            c.save()
            c.rotate(sin(time * 1.8f + i) * 4f, left + sz / 2, bottom)
            dst.set(left, bottom - sz, left + sz, bottom)
            c.drawBitmap(tree, null, dst, bmpPaint)
            c.restore()
        }
    }

    private fun drawBlocks(c: Canvas) {
        val pulse = 1f + 0.07f * sin(time * 8f)
        for (i in 0 until board.size) {
            val b = board.grid[i] ?: continue
            var sx = 1f + b.squash
            var sy = 1f - b.squash
            val ap = if (b.appear >= 1f) 1f else easeOutBack(b.appear)
            sx *= ap; sy *= ap
            if (i in hint && phase == Phase.PLAYING) { sx *= pulse; sy *= pulse }
            val wig = if (b.wiggle > 0f) sin(b.wiggle * 40f) * b.wiggle * cs * 0.08f else 0f
            drawBlock(c, b.kind, b.flareColor, b.x, b.y, sx, sy, 255, wig, anchorBottom = true)
        }
    }

    private fun drawGhosts(c: Canvas) {
        for (g in ghosts) {
            if (g.delay > 0f) {
                val jit = if (g.delay < 0.35f) sin(time * 70f + g.x0 * 3f) * cs * 0.04f else 0f
                drawBlock(c, g.kind, g.flare, g.x0, g.y0, 1f, 1f, 255, jit, anchorBottom = false)
                continue
            }
            if (g.merge) {
                val p = (g.t / 0.17f).coerceIn(0f, 1f)
                val e = p * p
                val x = g.x0 + (g.tx - g.x0) * e
                val y = g.y0 + (g.ty - g.y0) * e
                drawBlock(c, g.kind, g.flare, x, y, 1f - 0.45f * p, 1f - 0.45f * p, (255 * (1f - p * 0.5f)).toInt(), 0f, anchorBottom = false)
            } else {
                val p = (g.t / 0.11f).coerceIn(0f, 1f)
                val s = 1f + 0.35f * p
                drawBlock(c, g.kind, g.flare, g.x0, g.y0, s, s, (255 * (1f - p)).toInt(), 0f, anchorBottom = false)
                paint.color = ((200 * (1f - p)).toInt() shl 24) or 0xFFFFFF
                c.drawCircle(px(g.x0), py(g.y0), cs * 0.42f * s, paint)
            }
        }
    }

    private fun drawBlock(c: Canvas, kind: Kind, flare: Kind, x: Float, y: Float, sx: Float, sy: Float, alpha: Int, dx: Float, anchorBottom: Boolean) {
        val bmp = blockArt.bitmap(kind, flare)
        val cx = bx + (x + 0.5f) * cs + dx
        val dw = cs * sx
        val dh = cs * sy
        val top = if (anchorBottom) by + (y + 1f) * cs - dh else by + (y + 0.5f) * cs - dh / 2f
        val cy = top + dh / 2f
        if (kind == Kind.FLARE) blockArt.drawLive(c, kind, flare, cx, cy, dw, time, true)
        bmpPaint.alpha = alpha.coerceIn(0, 255)
        dst.set(cx - dw / 2f, top, cx + dw / 2f, top + dh)
        c.drawBitmap(bmp, null, dst, bmpPaint)
        bmpPaint.alpha = 255
        if (kind.isPower) blockArt.drawLive(c, kind, flare, cx, cy, dw, time, false)
        if (kind == Kind.MAGMA) {
            // pulsing heat glow
            paint.color = ((40 + 35 * sin(time * 4f + x * 2f + y)).toInt().coerceIn(0, 255) shl 24) or 0xFFB347
            c.drawCircle(cx, cy, dw * 0.3f, paint)
        }
    }

    private fun easeOutBack(t: Float): Float {
        val c1 = 1.70158f
        val c3 = c1 + 1f
        val u = t - 1f
        return 1f + c3 * u * u * u + c1 * u * u
    }
}
