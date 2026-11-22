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

    fun copy(context: Context, item: ClipItem): Boolean {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = if (item.isImage) {
            val file = item.imagePath?.let(::File)
            if (file == null || !file.isFile) {
                Toast.makeText(context, R.string.image_unavailable, Toast.LENGTH_SHORT).show()
                return false
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            ClipData.newUri(context.contentResolver, "Clipboard Vault", uri)
        } else {
            ClipData.newPlainText("Clipboard Vault", item.text)
        }
        try {
            cm.setPrimaryClip(clip)
        } catch (_: RuntimeException) {
            // A large text clip can exceed Binder's transaction limit.
            Toast.makeText(context, R.string.copy_failed, Toast.LENGTH_SHORT).show()
            return false
        }
        lastCopyMs = System.currentTimeMillis()
        Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
        return true
    }
}
