package com.tyler.clipboardvault

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.FileNotFoundException

/** Saved images use .img regardless of encoding; report the type from their header. */
class ClipImageProvider : FileProvider() {
    override fun getType(uri: Uri): String {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            openFile(uri, "r")?.use { BitmapFactory.decodeFileDescriptor(it.fileDescriptor, null, bounds) }
        } catch (_: FileNotFoundException) {
            // A widget row or a clipboard URI can outlive a deleted history entry.
        }
        return bounds.outMimeType ?: "application/octet-stream"
    }
}
