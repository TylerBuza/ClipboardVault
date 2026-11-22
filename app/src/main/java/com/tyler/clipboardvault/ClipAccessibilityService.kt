package com.tyler.clipboardvault

import android.accessibilityservice.AccessibilityService
import android.content.ClipboardManager
import android.content.Context
import android.view.accessibility.AccessibilityEvent

/**
 * Optional listener for devices that permit background clipboard reads.
 * An accessibility service does not override the stock Android 10+ focus check.
 *
 * This service does NOT read screen content (canRetrieveWindowContent is
 * false); it only listens for clipboard changes.
 */
class ClipAccessibilityService : AccessibilityService() {

    private var clipboard: ClipboardManager? = null
    private val listener = ClipboardManager.OnPrimaryClipChangedListener {
        ClipboardWatcher.capture(this)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        ClipStore.init(this)
        clipboard = (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).also {
            it.addPrimaryClipChangedListener(listener)
        }
        // Make sure the persistent notification / foreground service is running.
        ClipboardService.start(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Capture is driven by the clipboard listener above. Reading here as
        // well covers a few OEM builds where the listener is throttled.
        ClipboardWatcher.capture(this)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        try {
            clipboard?.removePrimaryClipChangedListener(listener)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }
}
