package com.dot.wallpaper

import android.content.Context
import android.content.SharedPreferences

/** The existing home preferences remain intact; lock appearance is independent. */
internal object ScreenProfile {
    fun preferences(context: Context, lock: Boolean): SharedPreferences =
        context.getSharedPreferences(if (lock) "dot_lock" else "dot", Context.MODE_PRIVATE)

    fun visibleByDefault(key: String, lock: Boolean): Boolean =
        if (!lock) true else key in setOf("battery", "weather", "steps")

    fun verticalOffset(lock: Boolean): Int = if (lock) 180 else 0

    fun horizontalOffset(prefs: SharedPreferences, scale: Float): Float {
        val side = prefs.getString("rail_side", "Left")
        val anchor = if (side == "Right") 380f - 160f * scale else 0f
        return anchor + prefs.getInt("rail_x", 0)
    }
}
