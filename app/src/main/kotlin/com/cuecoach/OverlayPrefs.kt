package com.cuecoach

import android.content.Context
import android.content.SharedPreferences

/** Persistent settings for the transparent 8-ball pool overlay. */
class OverlayPrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("cuecoach_overlay", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    var opacity: Float
        get() = prefs.getFloat(KEY_OPACITY, 0.78f).coerceIn(0.1f, 1.0f)
        set(value) = prefs.edit().putFloat(KEY_OPACITY, value.coerceIn(0.1f, 1.0f)).apply()

    var showMiniBubble: Boolean
        get() = prefs.getBoolean(KEY_MINI_BUBBLE, true)
        set(value) = prefs.edit().putBoolean(KEY_MINI_BUBBLE, value).apply()

    var autoPauseOutsideGame: Boolean
        get() = prefs.getBoolean(KEY_AUTO_PAUSE, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_PAUSE, value).apply()

    var targetPackage: String
        get() = prefs.getString(KEY_TARGET_PACKAGE, DEFAULT_GAME_PACKAGE) ?: DEFAULT_GAME_PACKAGE
        set(value) = prefs.edit().putString(KEY_TARGET_PACKAGE, value.trim()).apply()

    companion object {
        const val DEFAULT_GAME_PACKAGE = "com.miniclip.eightballpool"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_OPACITY = "opacity"
        private const val KEY_MINI_BUBBLE = "mini_bubble"
        private const val KEY_AUTO_PAUSE = "auto_pause"
        private const val KEY_TARGET_PACKAGE = "target_package"
    }
}
