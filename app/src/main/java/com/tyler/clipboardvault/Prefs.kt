package com.tyler.clipboardvault

import android.content.Context

/** Small SharedPreferences wrapper for user toggles. */
object Prefs {
    private const val FILE = "clipboardvault_prefs"
    private const val KEY_OVERLAY = "overlay_enabled"
    private const val KEY_SAVE_PROMPT = "save_prompt_enabled"
    private const val KEY_BG_CONFIRMED = "bg_capture_confirmed"
    private const val KEY_CLIP_TIMESTAMP = "captured_clip_timestamp"
    private const val KEY_LAST_GBOARD_TS = "last_gboard_ts"

    private fun prefs(context: Context) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun lastCapture(context: Context): Long = prefs(context).getLong(KEY_CLIP_TIMESTAMP, 0)

    fun setLastCapture(context: Context, timestamp: Long) {
        prefs(context).edit().putLong(KEY_CLIP_TIMESTAMP, timestamp).apply()
    }

    fun isOverlayEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_OVERLAY, true)

    fun setOverlayEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_OVERLAY, enabled).apply()
    }

    /** Whether to show the "Copied — tap to save" notification on each copy. */
    fun isSavePromptEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SAVE_PROMPT, true)

    fun setSavePromptEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SAVE_PROMPT, enabled).apply()
    }

    /** Set once we've observed a successful background clipboard read (permissive ROM / old OS). */
    fun isBgConfirmed(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BG_CONFIRMED, false)

    fun setBgConfirmed(context: Context) {
        prefs(context).edit().putBoolean(KEY_BG_CONFIRMED, true).apply()
    }

    /** Newest Gboard clip timestamp already imported, so we only pull newer ones. */
    fun lastGboardTs(context: Context): Long =
        prefs(context).getLong(KEY_LAST_GBOARD_TS, 0L)

    fun setLastGboardTs(context: Context, ts: Long) {
        prefs(context).edit().putLong(KEY_LAST_GBOARD_TS, ts).apply()
    }
}
