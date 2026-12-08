package com.maximasoft.ecoblast.game.logic

import com.maximasoft.ecoblast.game.model.Block
import com.maximasoft.ecoblast.game.model.Goal
import com.maximasoft.ecoblast.game.model.GoalProgress
import com.maximasoft.ecoblast.game.model.GoalType
import com.maximasoft.ecoblast.game.model.Kind
import com.maximasoft.ecoblast.game.model.LevelSpec
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.random.Random

/** Land under the blocks. Dry earth → watered (river) → forest. */
object Terrain {
    const val DRY = 0
    const val WET = 1
    const val FOREST = 2
}

/** Everything the board tells the presentation layer. All callbacks have empty defaults. */
interface BoardListener {
    /** [mergeInto] is the cell a new power-up forms at (the block flies there) or -1 for a plain pop. */
    fun onBlockPopped(block: Block, r: Int, c: Int, delay: Float, mergeInto: Int) {}
    fun onTerrainChanged(r: Int, c: Int, from: Int, to: Int, delay: Float) {}
    fun onObstacleHit(block: Block, r: Int, c: Int, broken: Boolean, delay: Float) {}
    fun onPowerCreated(block: Block, r: Int, c: Int, fromGroup: Boolean) {}
    fun onPowerFired(block: Block, r: Int, c: Int) {}
    fun onGroupPopped(kind: Kind, size: Int, r: Int, c: Int, points: Int) {}
    fun onInvalidTap(block: Block, r: Int, c: Int) {}
    fun onShuffled() {}
    fun onBoostUsed(cells: List<Int>) {}
    fun onActionFinished() {}
}

/**
 * Pure game rules (no Android code, unit-testable): tap-to-blast groups, power-ups and their chain
 * reactions, terraforming, magma, gravity/refill, Eco-Boost and goals.
 */
class Board(val spec: LevelSpec, private val rng: Random) {

    companion object {
        const val TURBINE_MIN = 5
        const val BOMB_MIN = 7
        const val FLARE_MIN = 9
        const val BOOST_PER_SUN = 0.045f
        const val BOOST_CELLS = 10
        const val CHAIN_DELAY = 0.18f
        private val DR = intArrayOf(-1, 1, 0, 0)
        private val DC = intArrayOf(0, 0, -1, 1)
    }

    val rows = spec.rows
    val cols = spec.cols
    val size = rows * cols
    val grid = arrayOfNulls<Block>(size)
    val terrain = IntArray(size)

    var movesLeft = spec.moves
        private set
    var score = 0
        private set
    var obstaclesBroken = 0
        private set
    var boost = 0f
        private set
    val collected = IntArray(Kind.entries.size)

    var listener: BoardListener = object : BoardListener {}

    private var nextId = 1
    private class Pending(val block: Block, var t: Float)
    private val pending = ArrayList<Pending>()
    private var actionOpen = false

    /** True while a chain reaction of power-ups is still running. Input must wait. */
    val busy: Boolean get() = pending.isNotEmpty()

    init {
        for (i in 0 until size) grid[i] = newColorBlock()
        // Magma starts in the lower two thirds of the board.
        var placed = 0
        for (i in (0 until size).shuffled(rng)) {
            if (placed >= spec.magma) break
            if (i / cols >= rows / 3) {
                grid[i] = Block(nextId++, Kind.MAGMA); placed++
            }
        }
        (0 until size).shuffled(rng).take(spec.wet).forEach { terrain[it] = Terrain.WET }
        for (i in 0 until size) grid[i]?.let { it.x = (i % cols).toFloat(); it.y = (i / cols).toFloat() }
        ensureMoves(notify = false)
    }

    fun idx(r: Int, c: Int) = r * cols + c
    fun inside(r: Int, c: Int) = r in 0 until rows && c in 0 until cols

    private inline fun forEachNeighbor(i: Int, action: (Int) -> Unit) {
        val r = i / cols
        val c = i % cols
        for (d in 0 until 4) {
            val nr = r + DR[d]
            val nc = c + DC[d]
            if (inside(nr, nc)) action(idx(nr, nc))
        }
    }

    private fun newColorBlock() = Block(nextId++, spec.colors[rng.nextInt(spec.colors.size)])

    // ---------------------------------------------------------------- queries

    /** The connected same-color group containing (r, c), or empty if it isn't a color block. */
    fun groupAt(r: Int, c: Int): List<Int> {
        if (!inside(r, c)) return emptyList()
        val start = idx(r, c)
        val k = grid[start]?.kind ?: return emptyList()
        if (!k.isColor) return emptyList()
        val seen = BooleanArray(size)
        val out = ArrayList<Int>()
        val stack = ArrayDeque<Int>()
        stack.addLast(start); seen[start] = true
        while (stack.isNotEmpty()) {
            val j = stack.removeLast()
            out.add(j)
            forEachNeighbor(j) { n ->
                if (!seen[n] && grid[n]?.kind == k) { seen[n] = true; stack.addLast(n) }
            }
        }
        return out
    }

    /** Every tappable group (size >= 2), each listed once. */
    fun allGroups(): List<List<Int>> {
        val seen = BooleanArray(size)
        val out = ArrayList<List<Int>>()
        for (i in 0 until size) {
            if (seen[i]) continue
            val g = groupAt(i / cols, i % cols)
            g.forEach { seen[it] = true }
            if (g.size >= 2) out.add(g)
        }
        return out
    }

    fun hasMoves(): Boolean {
        for (i in 0 until size) {
            val b = grid[i] ?: continue
            if (b.kind.isPower) return true
            if (!b.kind.isColor) continue
            val r = i / cols
            val c = i % cols
            if (c + 1 < cols && grid[i + 1]?.kind == b.kind) return true
            if (r + 1 < rows && grid[i + cols]?.kind == b.kind) return true
        }
        return false
    }

    fun progress(g: Goal): Int = when (g.type) {
        GoalType.FOREST -> terrain.count { it == Terrain.FOREST }
        GoalType.WATER -> terrain.count { it >= Terrain.WET }
        GoalType.BLUE -> collected[Kind.BLUE.ordinal]
        GoalType.GREEN -> collected[Kind.GREEN.ordinal]
        GoalType.YELLOW -> collected[Kind.YELLOW.ordinal]
        GoalType.PURPLE -> collected[Kind.PURPLE.ordinal]
        GoalType.MAGMA -> obstaclesBroken
        GoalType.SCORE -> score
    }

    fun goalProgress(): List<GoalProgress> = spec.goals.map { GoalProgress(it, min(progress(it), it.target)) }

    fun goalsMet(): Boolean = spec.goals.all { progress(it) >= it.target }

    fun indexOf(b: Block): Int {
        for (i in 0 until size) if (grid[i] === b) return i
        return -1
    }

    // ---------------------------------------------------------------- actions

    /** Player taps a cell. Returns true if a move was spent. */
    fun tap(r: Int, c: Int): Boolean {
        if (busy || movesLeft <= 0 || !inside(r, c)) return false
        val i = idx(r, c)
        val b = grid[i] ?: return false
        if (b.kind.isPower) {
            movesLeft--
            actionOpen = true
            b.triggered = true
            fire(b)
            finishIfIdle()
            return true
        }
        if (!b.kind.isColor) { listener.onInvalidTap(b, r, c); return false }
        val group = groupAt(r, c)
        if (group.size < 2) { listener.onInvalidTap(b, r, c); return false }
        movesLeft--
        actionOpen = true
        popGroup(group, i, b.kind)
        finishIfIdle()
        return true
    }

    private fun popGroup(group: List<Int>, tapped: Int, kind: Kind) {
        val n = group.size
        val power: Kind? = when {
            n >= FLARE_MIN -> Kind.FLARE
            n >= BOMB_MIN -> Kind.BOMB
            n >= TURBINE_MIN -> if (rng.nextBoolean()) Kind.TURBINE_H else Kind.TURBINE_V
            else -> null
        }
        val points = n * n * 5 + n * 10
        score += points

        // Obstacles touching the group get one hit each.
        val hits = LinkedHashSet<Int>()
        for (j in group) forEachNeighbor(j) { nb -> if (grid[nb]?.kind?.isObstacle == true) hits.add(nb) }

        for (j in group) {
            val blk = grid[j] ?: continue
            grid[j] = null
            listener.onBlockPopped(blk, j / cols, j % cols, 0f, if (power != null) tapped else -1)
            applyColor(kind, j, 0f)
        }
        for (h in hits) hitObstacle(h, 0.05f)
        listener.onGroupPopped(kind, n, tapped / cols, tapped % cols, points)

        if (power != null) {
            val pb = Block(nextId++, power, flareColor = kind)
            pb.x = (tapped % cols).toFloat(); pb.y = (tapped / cols).toFloat()
            grid[tapped] = pb
            listener.onPowerCreated(pb, tapped / cols, tapped % cols, true)
        }
    }

    /** Color side effects of a popped block: water, forest, sun energy. */
    private fun applyColor(kind: Kind, i: Int, delay: Float) {
        collected[kind.ordinal]++
        when (kind) {
            Kind.BLUE -> { water(i, delay); forEachNeighbor(i) { water(it, delay + 0.04f) } }
            Kind.GREEN -> { plant(i, delay); forEachNeighbor(i) { plant(it, delay + 0.04f) } }
            Kind.YELLOW -> boost = min(1f, boost + BOOST_PER_SUN)
            Kind.PURPLE -> score += 15
            else -> Unit
        }
    }

    private fun water(i: Int, delay: Float) { if (terrain[i] == Terrain.DRY) setTerrain(i, Terrain.WET, delay) }
    private fun plant(i: Int, delay: Float) { if (terrain[i] == Terrain.WET) setTerrain(i, Terrain.FOREST, delay) }

    private fun setTerrain(i: Int, t: Int, delay: Float) {
        val from = terrain[i]
        if (from == t || t > Terrain.FOREST) return
        terrain[i] = t
        score += if (t == Terrain.FOREST) 50 else 20
        listener.onTerrainChanged(i / cols, i % cols, from, t, delay)
    }

    private fun hitObstacle(j: Int, delay: Float) {
        val t = grid[j] ?: return
        val r = j / cols
        val c = j % cols
        if (t.kind == Kind.MAGMA) {
            t.kind = Kind.STONE
            score += 40
            listener.onObstacleHit(t, r, c, false, delay)
        } else if (t.kind == Kind.STONE) {
            grid[j] = null
            obstaclesBroken++
            score += 120
            listener.onObstacleHit(t, r, c, true, delay)
        }
    }

    private fun fire(b: Block) {
        val i = indexOf(b)
        if (i < 0) return
        val r = i / cols
        val c = i % cols
        grid[i] = null
        score += 60
        listener.onPowerFired(b, r, c)
        val hit = HashSet<Int>()
        when (b.kind) {
            Kind.TURBINE_H -> for (cc in 0 until cols) if (cc != c) affect(idx(r, cc), abs(cc - c) * 0.03f, hit)
            Kind.TURBINE_V -> for (rr in 0 until rows) if (rr != r) affect(idx(rr, c), abs(rr - r) * 0.03f, hit)
            Kind.BOMB -> {
                for (dr in -1..1) for (dc in -1..1) {
                    val rr = r + dr
                    val cc = c + dc
                    if (!inside(rr, cc)) continue
                    val j = idx(rr, cc)
                    if (j != i) affect(j, 0.03f, hit)
                    setTerrain(j, Terrain.FOREST, 0.08f)
                }
            }
            Kind.FLARE -> {
                for (j in 0 until size) {
                    val t = grid[j] ?: continue
                    if (t.kind == b.flareColor) {
                        val d = hypot((j / cols - r).toFloat(), (j % cols - c).toFloat())
                        affect(j, 0.08f + d * 0.04f, hit)
                    }
                }
            }
            else -> Unit
        }
    }

    private fun affect(j: Int, delay: Float, hit: MutableSet<Int>) {
        val t = grid[j] ?: return
        when {
            t.kind.isPower -> if (!t.triggered) {
                t.triggered = true
                pending.add(Pending(t, CHAIN_DELAY + delay))
            }
            t.kind.isColor -> {
                grid[j] = null
                score += 30
                listener.onBlockPopped(t, j / cols, j % cols, delay, -1)
                applyColor(t.kind, j, delay)
            }
            t.kind.isObstacle -> if (hit.add(j)) hitObstacle(j, delay)
        }
    }

    /** Advances chain reactions. Call every frame. */
    fun update(dt: Float) {
        if (pending.isEmpty()) return
        for (p in pending) p.t -= dt
        while (true) {
            val p = pending.firstOrNull { it.t <= 0f } ?: break
            pending.remove(p)
            fire(p.block)
        }
        finishIfIdle()
    }

    /** Runs all pending chain reactions instantly (tests / bots). */
    fun settle() { while (busy) update(0.05f) }

    private fun finishIfIdle() {
        if (!actionOpen || pending.isNotEmpty()) return
        actionOpen = false
        collapse()
        ensureMoves(notify = true)
        listener.onActionFinished()
    }

    private fun collapse() {
        for (c in 0 until cols) {
            var write = rows - 1
            for (r in rows - 1 downTo 0) {
                val b = grid[idx(r, c)] ?: continue
                if (write != r) {
                    grid[idx(write, c)] = b
                    grid[idx(r, c)] = null
                }
                write--
            }
            val missing = write + 1
            for (r in 0..write) {
                val b = spawnBlock()
                b.x = c.toFloat()
                b.y = (r - missing).toFloat() - 0.35f
                b.vy = 0f
                grid[idx(r, c)] = b
            }
        }
    }

    private fun spawnBlock(): Block {
        if (spec.magmaSpawn > 0f && rng.nextFloat() < spec.magmaSpawn) {
            val onBoard = grid.count { it?.kind?.isObstacle == true }
            if (onBoard < spec.magmaCap) return Block(nextId++, Kind.MAGMA)
        }
        return newColorBlock()
    }

    private fun ensureMoves(notify: Boolean) {
        if (hasMoves()) return
        val cells = (0 until size).filter { grid[it]?.kind?.isColor == true }
        var tries = 0
        while (!hasMoves() && tries < 40 && cells.size > 1) {
            val blocks = cells.map { grid[it]!! }.shuffled(rng)
            cells.forEachIndexed { k, cell -> grid[cell] = blocks[k] }
            tries++
        }
        if (!hasMoves()) {
            // Force a pair: recolor a neighbor of some color block.
            loop@ for (i in cells) {
                var done = false
                forEachNeighbor(i) { n ->
                    val nb = grid[n]
                    if (!done && nb != null && nb.kind.isColor) { nb.kind = grid[i]!!.kind; done = true }
                }
                if (done) break@loop
            }
            if (!hasMoves()) {
                // Board is all obstacles around isolated cells: turn one obstacle into a turbine.
                val j = (0 until size).firstOrNull { grid[it] != null }
                if (j != null) grid[j]!!.kind = Kind.TURBINE_H
            }
        }
        if (notify) listener.onShuffled()
    }

    /** Eco-Boost: terraforms random land (watered cells grow forest first) and cools every magma. */
    fun useBoost(): Boolean {
        if (boost < 1f || busy || movesLeft <= 0) return false
        boost = 0f
        actionOpen = true
        val wet = (0 until size).filter { terrain[it] == Terrain.WET }.shuffled(rng)
        val dry = (0 until size).filter { terrain[it] == Terrain.DRY }.shuffled(rng)
        val cells = (wet + dry).take(BOOST_CELLS)
        cells.forEachIndexed { k, j -> setTerrain(j, terrain[j] + 1, k * 0.05f) }
        for (j in 0 until size) if (grid[j]?.kind?.isObstacle == true) hitObstacle(j, 0.15f)
        listener.onBoostUsed(cells)
        finishIfIdle()
        return true
    }

    /** Rewarded gift: turns a random color block into [kind]. */
    fun grantPower(kind: Kind): Boolean {
        if (busy) return false
        val cells = (0 until size).filter { grid[it]?.kind?.isColor == true }
        if (cells.isEmpty()) return false
        val j = cells[rng.nextInt(cells.size)]
        val old = grid[j]!!
        val pb = Block(nextId++, kind, flareColor = old.kind)
        pb.x = old.x; pb.y = old.y
        grid[j] = pb
        listener.onPowerCreated(pb, j / cols, j % cols, false)
        return true
    }

    fun addMoves(n: Int) { movesLeft += n }

    /** Level-won finale: converts one leftover move into a turbine that fires. */
    fun finaleStep(): Boolean {
        if (busy || movesLeft <= 0) return false
        val cells = (0 until size).filter { grid[it]?.kind?.isColor == true }
        if (cells.isEmpty()) return false
        movesLeft--
        score += 150
        val j = cells[rng.nextInt(cells.size)]
        val old = grid[j]!!
        val nb = Block(nextId++, if (rng.nextBoolean()) Kind.TURBINE_H else Kind.TURBINE_V, old.kind)
        nb.x = old.x; nb.y = old.y
        grid[j] = nb
        listener.onPowerCreated(nb, j / cols, j % cols, false)
        nb.triggered = true
        actionOpen = true
        pending.add(Pending(nb, 0.3f))
        return true
    }
}
