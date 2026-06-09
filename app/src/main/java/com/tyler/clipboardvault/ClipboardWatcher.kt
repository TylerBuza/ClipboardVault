package com.tyler.clipboardvault

import android.content.ClipboardManager
import android.content.Context

/** Reads the current primary clip (text or image) and records it. */
object ClipboardWatcher {

    /**
     * Attempts to read and record the current clip.
     * @return true if the clipboard was readable (we had focus / permission),
     *         false if the read was denied (we're in the background) or empty.
     */
    fun capture(context: Context): Boolean {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return false
        val clip = cm.primaryClip ?: return false // denied (background) or empty
        if (clip.itemCount == 0) return false

        ClipStore.init(context)
        val item = clip.getItemAt(0)
        val uri = item.uri

        // Ignore clips we put on the clipboard ourselves (image copy-back).
        if (uri != null && uri.authority == "${context.packageName}.fileprovider") return true

        val desc = clip.description
        val looksLikeImage = uri != null && desc != null &&
            (0 until desc.mimeTypeCount).any { desc.getMimeType(it).startsWith("image/") }

        if (looksLikeImage) {
            ClipStore.addImage(uri!!)
            return true
        }

        val text = item.coerceToText(context)?.toString()?.trim()
        if (!text.isNullOrEmpty()) ClipStore.add(text)
        return true
    }
}
