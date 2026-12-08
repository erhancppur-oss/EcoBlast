package com.maximasoft.ecoblast.data

import android.content.Context
import com.maximasoft.ecoblast.game.model.Goal
import com.maximasoft.ecoblast.game.model.GoalType
import com.maximasoft.ecoblast.game.model.Kind
import com.maximasoft.ecoblast.game.model.LevelSpec
import org.json.JSONObject
import kotlin.math.min
import kotlin.random.Random

/**
 * Levels 1..N come from assets/levels.json (hand-designed). Levels after that are produced by a
 * seeded generator, so the game never runs out of content.
 */
class LevelRepository(private val designed: List<LevelSpec>) {

    constructor(context: Context) : this(
        parse(context.assets.open("levels.json").bufferedReader().use { it.readText() })
    )

    val designedCount: Int get() = designed.size

    fun level(n: Int): LevelSpec = if (n in 1..designed.size) designed[n - 1] else generate(n)

    companion object {
        const val MAX_LEVEL = 60

        fun parse(json: String): List<LevelSpec> {
            val arr = JSONObject(json).getJSONArray("levels")
            return (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val colors = o.getJSONArray("colors").let { a -> (0 until a.length()).map { Kind.color(a.getString(it)) } }
                val goals = o.getJSONArray("goals").let { a ->
                    (0 until a.length()).map {
                        val g = a.getJSONObject(it)
                        Goal(GoalType.of(g.getString("type")), g.getInt("count"))
                    }
                }
                val stars = o.getJSONArray("stars")
                LevelSpec(
                    number = i + 1,
                    rows = o.getInt("rows"),
                    cols = o.getInt("cols"),
                    moves = o.getInt("moves"),
                    colors = colors,
                    magma = o.optInt("magma", 0),
                    magmaSpawn = o.optDouble("magmaSpawn", 0.0).toFloat(),
                    magmaCap = o.optInt("magmaCap", o.optInt("magma", 0)),
                    wet = o.optInt("wet", 0),
                    goals = goals,
                    star2 = stars.getInt(0),
                    star3 = stars.getInt(1),
                    seed = o.optLong("seed", 1000L + i * 7919L),
                )
            }
        }
    }

    /** Endless levels: difficulty keeps rising slowly, goal mix rotates. */
    private fun generate(n: Int): LevelSpec {
        val rng = Random(n * 104729L)
        val tier = n - designed.size // 1, 2, 3...
        val rows = 9
        val cols = 9
        val t = min(tier, 24) // difficulty plateaus around level 44
        val magma = min(8 + t / 4, 14)
        val goals = ArrayList<Goal>()
        when (n % 4) {
            0 -> {
                goals += Goal(GoalType.FOREST, min(58 + t / 6, 62))
                goals += Goal(GoalType.MAGMA, min(15 + t / 8, 18))
            }
            1 -> {
                goals += Goal(GoalType.FOREST, min(60 + t / 6, 64))
                goals += Goal(GoalType.YELLOW, min(34 + t / 6, 38))
            }
            2 -> {
                goals += Goal(GoalType.MAGMA, min(13 + t / 8, 18))
                goals += Goal(GoalType.WATER, min(63 + t / 6, 68))
            }
            else -> {
                goals += Goal(GoalType.FOREST, min(55 + t / 6, 59))
                goals += Goal(GoalType.PURPLE, min(33 + t / 6, 37))
                goals += Goal(GoalType.MAGMA, min(10 + t / 10, 12))
            }
        }
        val moves = 30 + rng.nextInt(3)
        return LevelSpec(
            number = n,
            rows = rows,
            cols = cols,
            moves = moves,
            colors = listOf(Kind.BLUE, Kind.GREEN, Kind.YELLOW, Kind.PURPLE),
            magma = magma,
            magmaSpawn = 0.04f + t * 0.001f,
            magmaCap = magma + 4,
            wet = 0,
            goals = goals,
            star2 = 15000,
            star3 = 19500,
            seed = n * 7919L,
        )
    }
}
