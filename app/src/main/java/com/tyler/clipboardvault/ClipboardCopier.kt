package com.tyler.clipboardvault

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

/** Puts a stored clip (text or image) back onto the system clipboard. */
object ClipboardCopier {

    /** When we last set the clipboard ourselves, so the service can ignore the echo. */
    @Volatile
    var lastCopyMs: Long = 0L
        private set

    fun copy(context: Context, item: ClipItem) {
        lastCopyMs = System.currentTimeMillis()
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = if (item.isImage && item.imagePath != null) {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                File(item.imagePath)
            )
            ClipData.newUri(context.contentResolver, "Clipboard Vault", uri)
        } else {
            ClipData.newPlainText("Clipboard Vault", item.text)
        }
        cm.setPrimaryClip(clip)
        Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
    }
}
