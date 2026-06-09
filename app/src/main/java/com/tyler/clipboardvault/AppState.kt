package com.tyler.clipboardvault

/** Tracks whether any of our activities currently hold the foreground. */
object AppState {
    @Volatile
    private var foreground = 0

    fun onActivityResumed() {
        foreground++
    }

    fun onActivityPaused() {
        if (foreground > 0) foreground--
    }

    /** True when no ClipboardVault activity is in the foreground. */
    fun isInBackground(): Boolean = foreground <= 0
}
