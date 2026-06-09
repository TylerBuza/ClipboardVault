package com.tyler.clipboardvault

import android.accessibilityservice.AccessibilityService
import android.content.ClipboardManager
import android.content.Context
import android.view.accessibility.AccessibilityEvent

/**
 * The always-on capture mechanism. Since Android 10, only the foreground app,
 * the active keyboard, or a running accessibility service may read the
 * clipboard. By registering the clipboard listener from within this enabled
 * accessibility service, Clipboard Vault can record clips even while you're using
 * other apps — the same approach used by clipboard-manager apps on the Play
 * Store.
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
