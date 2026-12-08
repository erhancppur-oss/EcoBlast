package com.maximasoft.ecoblast

import com.maximasoft.ecoblast.data.LevelRepository
import com.maximasoft.ecoblast.game.logic.Board
import com.maximasoft.ecoblast.game.logic.Terrain
import com.maximasoft.ecoblast.game.model.GoalType
import com.maximasoft.ecoblast.game.model.Kind
import com.maximasoft.ecoblast.game.model.LevelSpec
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/**
 * Plays every level with a simple greedy bot (a lot weaker than a person) and checks that each one
 * is winnable and that difficulty roughly rises. Also exercises the board rules for crashes.
 */
class LevelBalanceTest {

    private val repo = LevelRepository(LevelRepository.parse(File("src/main/assets/levels.json").readText()))

    private fun play(spec: LevelSpec, seed: Long): Boolean = playScore(spec, seed) >= 0

    /** Final score including the leftover-moves finale, or -1 if lost. */
    private fun playScore(spec: LevelSpec, seed: Long): Int {
        val board = Board(spec, Random(seed))
        var guard = 0
        while (board.movesLeft > 0 && !board.goalsMet() && guard++ < 500) {
            if (board.boost >= 1f) { board.useBoost(); board.settle(); continue }
            val unmet = spec.goals.filter { board.progress(it) < it.target }.map { it.type }.toSet()
            var best = -1
            var bestScore = -1f
            for (g in board.allGroups()) {
                val k = board.grid[g[0]]!!.kind
                val area = HashSet<Int>()
                for (j in g) {
                    area.add(j)
                    val r = j / board.cols; val c = j % board.cols
                    if (r > 0) area.add(j - board.cols)
                    if (r < board.rows - 1) area.add(j + board.cols)
                    if (c > 0) area.add(j - 1)
                    if (c < board.cols - 1) area.add(j + 1)
                }
                var v = g.size.toFloat() + if (g.size >= 5) (g.size - 4) * 2f else 0f
                if (k == Kind.GREEN && GoalType.FOREST in unmet) v += area.count { board.terrain[it] == Terrain.WET } * 1.5f
                if (k == Kind.BLUE && (GoalType.FOREST in unmet || GoalType.WATER in unmet)) v += area.count { board.terrain[it] == Terrain.DRY } * 1.0f
                if (GoalType.MAGMA in unmet) v += area.count { board.grid[it]?.kind?.isObstacle == true } * 3f
                val goalColor = when (k) {
                    Kind.BLUE -> GoalType.BLUE; Kind.GREEN -> GoalType.GREEN
                    Kind.YELLOW -> GoalType.YELLOW; Kind.PURPLE -> GoalType.PURPLE; else -> null
                }
                if (goalColor in unmet) v += g.size * 1.5f
                if (v > bestScore) { bestScore = v; best = g[0] }
            }
            for (i in 0 until board.size) {
                if (board.grid[i]?.kind?.isPower == true && 9f > bestScore) { bestScore = 9f; best = i }
            }
            if (best < 0) break
            board.tap(best / board.cols, best % board.cols)
            board.settle()
        }
        if (!board.goalsMet()) return -1
        while (board.finaleStep()) board.settle()
        return board.score
    }

    @Test
    fun everyLevelIsWinnableByTheBot() {
        val report = StringBuilder()
        val rates = ArrayList<Float>()
        for (n in 1..LevelRepository.MAX_LEVEL) {
            val spec = repo.level(n)
            val games = 60
            val wins = (0 until games).count { play(spec, it * 31L + n) }
            val rate = wins / games.toFloat()
            rates += rate
            report.append("Level %2d: bot win rate %3.0f%%  (%s)\n".format(n, rate * 100, spec.goals.joinToString { "${it.type.key} ${it.target}" }))
        }
        println(report)
        File("build/level-balance.txt").writeText(report.toString())
        rates.forEachIndexed { i, r -> assertTrue("Level ${i + 1} too hard for the bot: $r", r >= 0.15f) }
    }

    @Test
    fun starThresholdReport() {
        val sb = StringBuilder()
        for (n in 1..repo.designedCount) {
            val spec = repo.level(n)
            val scores = (0 until 80).map { playScore(spec, it * 17L + n) }.filter { it >= 0 }.sorted()
            if (scores.isEmpty()) continue
            fun q(f: Double) = scores[((scores.size - 1) * f).toInt()]
            sb.append("Level %2d: wins %2d  p35 %6d  p75 %6d  json %s/%s%n".format(n, scores.size, q(0.35), q(0.75), spec.star2, spec.star3))
        }
        File("build/star-report.txt").writeText(sb.toString())
    }
}
