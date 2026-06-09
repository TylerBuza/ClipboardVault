package com.tyler.clipboardvault

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

/**
 * Singleton holding the clipboard history (text + images), persisted to a JSON
 * file in the app's private storage. Image bytes are copied into files/images/.
 * All public mutators are synchronized, persist immediately, then notify
 * listeners on the main thread.
 */
object ClipStore {

    private const val FILE_NAME = "clips.json"
    private const val IMAGE_DIR = "images"
    private const val MAX_UNPINNED = 500

    private lateinit var file: File
    private val items = ArrayList<ClipItem>()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val idGen = AtomicLong(0)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var initialized = false
    private var appContext: Context? = null

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        appContext = context.applicationContext
        file = File(context.applicationContext.filesDir, FILE_NAME)
        load()
        initialized = true
    }

    @Synchronized
    private fun load() {
        items.clear()
        var maxId = 0L
        if (file.exists()) {
            try {
                val arr = JSONArray(file.readText())
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val item = ClipItem(
                        id = o.getLong("id"),
                        text = o.getString("text"),
                        timestamp = o.getLong("timestamp"),
                        pinned = o.optBoolean("pinned", false),
                        type = o.optString("type", ClipItem.TYPE_TEXT),
                        imagePath = if (o.isNull("imagePath")) null else o.getString("imagePath"),
                        sourceUri = if (o.isNull("sourceUri")) null else o.getString("sourceUri")
                    )
                    items.add(item)
                    if (item.id > maxId) maxId = item.id
                }
            } catch (_: Exception) {
                items.clear()
            }
        }
        idGen.set(maxId)
    }

    @Synchronized
    private fun save() {
        try {
            val arr = JSONArray()
            for (it in items) {
                val o = JSONObject()
                o.put("id", it.id)
                o.put("text", it.text)
                o.put("timestamp", it.timestamp)
                o.put("pinned", it.pinned)
                o.put("type", it.type)
                o.put("imagePath", it.imagePath)
                o.put("sourceUri", it.sourceUri)
                arr.put(o)
            }
            file.writeText(arr.toString())
        } catch (_: Exception) {
        }
    }

    private fun newestTimestamp(): Long = items.maxOfOrNull { it.timestamp } ?: 0L

    /** Records a copied string. Duplicates move to the top instead of repeating. */
    @Synchronized
    fun add(text: String) {
        if (text.isBlank()) return
        val existingIndex = items.indexOfFirst { !it.isImage && it.text == text }
        if (existingIndex >= 0) {
            // Already the most recent? Then do nothing (avoids churn from repeated reads).
            if (items[existingIndex].timestamp == newestTimestamp()) return
            val existing = items.removeAt(existingIndex)
            items.add(0, existing.copy(timestamp = System.currentTimeMillis()))
        } else {
            items.add(0, ClipItem(idGen.incrementAndGet(), text, System.currentTimeMillis(), false))
        }
        trimToSize()
        save()
        notifyListeners()
    }

    /** Records a copied image by copying its bytes into private storage. */
    @Synchronized
    fun addImage(uri: Uri) {
        val ctx = appContext ?: return
        val sig = uri.toString()
        val existingIndex = items.indexOfFirst { it.isImage && it.sourceUri == sig }
        if (existingIndex >= 0) {
            if (items[existingIndex].timestamp == newestTimestamp()) return
            val existing = items.removeAt(existingIndex)
            items.add(0, existing.copy(timestamp = System.currentTimeMillis()))
            save()
            notifyListeners()
            return
        }

        val dir = File(file.parentFile, IMAGE_DIR)
        if (!dir.exists()) dir.mkdirs()
        val id = idGen.incrementAndGet()
        val dest = File(dir, "$id.img")
        try {
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { out -> input.copyTo(out) }
            } ?: run { dest.delete(); return }
        } catch (e: Exception) {
            dest.delete()
            return
        }
        if (dest.length() == 0L) {
            dest.delete()
            return
        }
        items.add(
            0,
            ClipItem(
                id = id,
                text = "Image",
                timestamp = System.currentTimeMillis(),
                pinned = false,
                type = ClipItem.TYPE_IMAGE,
                imagePath = dest.absolutePath,
                sourceUri = sig
            )
        )
        trimToSize()
        save()
        notifyListeners()
    }

    /** Inserts a clip imported from an external history (e.g. Gboard), preserving
     *  its original timestamp/pinned state. Skips if the same text already exists. */
    @Synchronized
    fun addImported(text: String, timestamp: Long, pinned: Boolean) {
        if (text.isBlank()) return
        if (items.any { !it.isImage && it.text == text }) return
        items.add(0, ClipItem(idGen.incrementAndGet(), text, timestamp, pinned))
        trimToSize()
        save()
        notifyListeners()
    }

    /** Inserts an image clip already saved to [file]. Skips duplicates by [sourceUri]. */
    @Synchronized
    fun addImportedImage(file: File, timestamp: Long, pinned: Boolean, sourceUri: String) {
        if (items.any { it.isImage && it.sourceUri == sourceUri }) {
            file.delete()
            return
        }
        items.add(
            0,
            ClipItem(
                id = idGen.incrementAndGet(),
                text = "Image",
                timestamp = timestamp,
                pinned = pinned,
                type = ClipItem.TYPE_IMAGE,
                imagePath = file.absolutePath,
                sourceUri = sourceUri
            )
        )
        trimToSize()
        save()
        notifyListeners()
    }

    @Synchronized
    fun delete(id: Long) {
        val index = items.indexOfFirst { it.id == id }
        if (index >= 0) {
            deleteImageFile(items.removeAt(index))
            save()
            notifyListeners()
        }
    }

    @Synchronized
    fun togglePin(id: Long) {
        val index = items.indexOfFirst { it.id == id }
        if (index >= 0) {
            val item = items[index]
            items[index] = item.copy(pinned = !item.pinned)
            save()
            notifyListeners()
        }
    }

    /** Clears everything except pinned clips. */
    @Synchronized
    fun clearUnpinned() {
        val removed = items.filter { !it.pinned }
        if (removed.isNotEmpty()) {
            items.removeAll(removed.toHashSet())
            removed.forEach { deleteImageFile(it) }
            save()
            notifyListeners()
        }
    }

    /** Snapshot for the UI: pinned first, then newest first. */
    @Synchronized
    fun all(): List<ClipItem> =
        items.sortedWith(
            compareByDescending<ClipItem> { it.pinned }.thenByDescending { it.timestamp }
        )

    private fun trimToSize() {
        val unpinned = items.filter { !it.pinned }.sortedByDescending { it.timestamp }
        if (unpinned.size > MAX_UNPINNED) {
            val toRemove = unpinned.drop(MAX_UNPINNED).toHashSet()
            items.removeAll(toRemove)
            toRemove.forEach { deleteImageFile(it) }
        }
    }

    private fun deleteImageFile(item: ClipItem) {
        if (item.isImage && item.imagePath != null) {
            runCatching { File(item.imagePath).delete() }
        }
    }

    fun addListener(l: () -> Unit) = listeners.add(l)
    fun removeListener(l: () -> Unit) = listeners.remove(l)

    private fun notifyListeners() {
        mainHandler.post {
            listeners.forEach { it() }
            appContext?.let { ClipWidgetProvider.notifyDataChanged(it) }
        }
    }
}
