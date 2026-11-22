package com.tyler.clipboardvault

import android.app.NotificationManager
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/**
 * Invisible, no-UI activity launched by the "Item copied" notification.
 *
 * It exists only to gain window focus for a split second — which is the one way
 * an app can read the clipboard on stock Android 10+, where background reads are
 * blocked. It captures whatever was just copied, shows a brief toast, clears the
 * prompt notification, and immediately finishes back to the app you were using.
 * There is no visible list: from the user's view it's just a quick flash.
 */
class SaveClipActivity : AppCompatActivity() {

    private var handled = false

    override fun onResume() {
        super.onResume()
        AppState.onActivityResumed()
    }

    override fun onPause() {
        AppState.onActivityPaused()
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        overridePendingTransition(0, 0)
        // Deliberately no setContentView — the window stays fully transparent.
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || handled) return
        handled = true

        ClipStore.init(this)
        val saved = ClipboardWatcher.capture(this)

        // Pull the matching copy from a keyboard's history too, if rooted.
        if (RootCapture.isRooted()) {
            val app = applicationContext
            Thread { RootCapture.sync(app) }.start()
        }

        getSystemService(NotificationManager::class.java)
            ?.cancel(ClipboardService.SAVE_NOTIF_ID)

        Toast.makeText(
            this,
            when (saved) {
                ClipboardWatcher.Result.SAVED -> R.string.clip_saved
                ClipboardWatcher.Result.SENSITIVE -> R.string.sensitive_skipped
                else -> R.string.nothing_to_save
            },
            Toast.LENGTH_SHORT
        ).show()

        finish()
        overridePendingTransition(0, 0)
    }
}
