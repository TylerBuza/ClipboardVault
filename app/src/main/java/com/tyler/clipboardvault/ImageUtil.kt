package com.tyler.clipboardvault

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/** Decodes a stored clipboard image, downsampled to keep memory reasonable. */
object ImageUtil {

    fun decodeSampled(path: String?, reqWidth: Int, reqHeight: Int): Bitmap? {
        if (path.isNullOrEmpty()) return null
        if (!File(path).exists()) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            var sample = 1
            while (bounds.outWidth / sample > reqWidth || bounds.outHeight / sample > reqHeight) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(path, opts)
        } catch (e: Exception) {
            null
        }
    }
}
