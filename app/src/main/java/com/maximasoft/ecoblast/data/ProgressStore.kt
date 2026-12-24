package com.maximasoft.ecoblast.data

import android.content.Context
import androidx.core.content.edit

/** Saved progress and settings (SharedPreferences). */
class ProgressStore(context: Context) {
    private val p = context.getSharedPreferences("eco_blast", Context.MODE_PRIVATE)

    var unlocked: Int
        get() = p.getInt("unlocked", 1)
        set(v) = p.edit { putInt("unlocked", v) }

    fun stars(level: Int): Int = p.getInt("stars_$level", 0)

    fun best(level: Int): Int = p.getInt("best_$level", 0)

    /** Saves a win. Returns true if it is a new best score. */
    fun recordWin(level: Int, score: Int, stars: Int): Boolean {
        val newBest = score > best(level)
        p.edit {
            if (stars > stars(level)) putInt("stars_$level", stars)
            if (newBest) putInt("best_$level", score)
            if (level + 1 > unlocked) putInt("unlocked", level + 1)
        }
        return newBest
    }

    fun totalStars(): Int = (1 until unlocked + 1).sumOf { stars(it) }

    var soundOn: Boolean
        get() = p.getBoolean("sound", true)
        set(v) = p.edit { putBoolean("sound", v) }

    var musicOn: Boolean
        get() = p.getBoolean("music", true)
        set(v) = p.edit { putBoolean("music", v) }

    var vibrationOn: Boolean
        get() = p.getBoolean("vibration", true)
        set(v) = p.edit { putBoolean("vibration", v) }

    var helpShown: Boolean
        get() = p.getBoolean("help_shown", false)
        set(v) = p.edit { putBoolean("help_shown", v) }

    /** Counts finished levels for the "interstitial every 2 level transitions" rule. */
    fun nextTransition(): Int {
        val n = p.getInt("transitions", 0) + 1
        p.edit { putInt("transitions", n) }
        return n
    }
}
