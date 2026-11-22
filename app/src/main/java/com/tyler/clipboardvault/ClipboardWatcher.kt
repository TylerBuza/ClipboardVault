package com.tyler.clipboardvault

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context

object ClipboardWatcher {
    enum class Result { SAVED, UNCHANGED, SENSITIVE, UNAVAILABLE, NOT_SAVED }

    @Synchronized
    fun capture(context: Context): Result {
        val cm = context.getSystemService(ClipboardManager::class.java)
        val clip = try {
            cm.primaryClip
        } catch (_: SecurityException) {
            null
        } ?: return Result.UNAVAILABLE
        if (clip.itemCount == 0) return Result.UNAVAILABLE
        val desc = clip.description
        if (desc.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true) return Result.SENSITIVE
        // A focused window (including a dismissed dialog) can see the same system
        // clip many times. A fresh copy gets a fresh timestamp, even for identical text.
        if (desc.timestamp > 0 && desc.timestamp == Prefs.lastCapture(context)) return Result.UNCHANGED

        ClipStore.init(context)
        val item = clip.getItemAt(0)
        val uri = item.uri
        if (uri?.authority == "${context.packageName}.fileprovider") return Result.UNCHANGED
        val saved = when {
            uri?.scheme == ContentResolver.SCHEME_CONTENT && desc.hasMimeType("image/*") ->
                ClipStore.addImage(uri)
            else -> {
                // Preserve link-only clips as links; do not open arbitrary files to coerce them.
                val text = item.text?.toString() ?: uri?.toString()
                !text.isNullOrBlank() && ClipStore.add(text)
            }
        }
        if (!saved) return Result.NOT_SAVED
        if (desc.timestamp > 0) Prefs.setLastCapture(context, desc.timestamp)
        return Result.SAVED
    }
}
