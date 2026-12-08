package com.maximasoft.ecoblast.game.model

/** Every kind of block that can sit in a board cell. */
enum class Kind(
    val isColor: Boolean = false,
    val isPower: Boolean = false,
    val isObstacle: Boolean = false,
    val key: String = "",
) {
    BLUE(isColor = true, key = "blue"),      // Water
    GREEN(isColor = true, key = "green"),    // Forest
    YELLOW(isColor = true, key = "yellow"),  // Solar energy
    PURPLE(isColor = true, key = "purple"),  // Blossom
    MAGMA(isObstacle = true, key = "magma"),
    STONE(isObstacle = true, key = "stone"),
    TURBINE_H(isPower = true),
    TURBINE_V(isPower = true),
    BOMB(isPower = true),
    FLARE(isPower = true);

    companion object {
        fun color(key: String): Kind =
            entries.firstOrNull { it.isColor && it.key == key }
                ?: throw IllegalArgumentException("Unknown block color: $key")
    }
}

/**
 * A block on the board. Logic only uses [kind], [flareColor] and [triggered]; the remaining fields are
 * the block's visual state (in cell units), animated by the engine.
 */
class Block(val id: Int, var kind: Kind, var flareColor: Kind = Kind.BLUE) {
    var x = 0f
    var y = 0f
    var vy = 0f
    var squash = 0f
    var squashV = 0f
    var appear = 1f
    var wiggle = 0f
    var triggered = false
}

enum class GoalType(val key: String) {
    FOREST("forest"),
    WATER("water"),
    BLUE("blue"),
    GREEN("green"),
    YELLOW("yellow"),
    PURPLE("purple"),
    MAGMA("magma"),
    SCORE("score");

    companion object {
        fun of(key: String): GoalType = entries.first { it.key == key }
    }
}

data class Goal(val type: GoalType, val target: Int)

data class GoalProgress(val goal: Goal, val value: Int) {
    val done: Boolean get() = value >= goal.target
}

data class LevelSpec(
    val number: Int,
    val rows: Int,
    val cols: Int,
    val moves: Int,
    val colors: List<Kind>,
    val magma: Int,
    val magmaSpawn: Float,
    val magmaCap: Int,
    val wet: Int,
    val goals: List<Goal>,
    val star2: Int,
    val star3: Int,
    val seed: Long,
) {
    fun starsFor(score: Int): Int = when {
        score >= star3 -> 3
        score >= star2 -> 2
        else -> 1
    }
}
