package com.tyler.clipboardvault

/** A single recorded clipboard entry (text or image). */
data class ClipItem(
    val id: Long,
    val text: String,
    val timestamp: Long,
    val pinned: Boolean,
    val type: String = TYPE_TEXT,
    /** Local file path of the saved image (image clips only). */
    val imagePath: String? = null,
    /** Source content-URI string, used to de-duplicate image captures. */
    val sourceUri: String? = null
) {
    val isImage: Boolean get() = type == TYPE_IMAGE

    companion object {
        const val TYPE_TEXT = "text"
        const val TYPE_IMAGE = "image"
    }
}
