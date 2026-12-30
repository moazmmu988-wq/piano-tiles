package com.moaz.pianotiles

import android.content.Context

/** Local bests and the chosen theme. Nothing leaves the device. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("piano_tiles", Context.MODE_PRIVATE)

    var bestEndless: Int
        get() = prefs.getInt("best_endless", 0)
        set(v) = prefs.edit().putInt("best_endless", v).apply()

    var bestClassicScore: Int
        get() = prefs.getInt("best_classic_score", 0)
        set(v) = prefs.edit().putInt("best_classic_score", v).apply()

    /** Fastest completed classic run, in seconds. 0 means never completed. */
    var bestClassicTime: Float
        get() = prefs.getFloat("best_classic_time", 0f)
        set(v) = prefs.edit().putFloat("best_classic_time", v).apply()

    var themeIndex: Int
        get() = prefs.getInt("theme_index", 0)
        set(v) = prefs.edit().putInt("theme_index", v).apply()

    fun record(mode: Mode, score: Int, time: Float): Boolean {
        var improved = false
        when (mode) {
            Mode.ENDLESS -> if (score > bestEndless) {
                bestEndless = score
                improved = true
            }
            Mode.CLASSIC -> {
                if (score > bestClassicScore) {
                    bestClassicScore = score
                    improved = true
                }
                if (time > 0f && (bestClassicTime <= 0f || time < bestClassicTime)) {
                    bestClassicTime = time
                    improved = true
                }
            }
        }
        return improved
    }

    fun bestFor(mode: Mode): Int = if (mode == Mode.CLASSIC) bestClassicScore else bestEndless
}
