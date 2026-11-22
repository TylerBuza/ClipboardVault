package com.tyler.clipboardvault

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.AtomicFile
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
        try {
            val arr = JSONArray(AtomicFile(file).openRead().bufferedReader().use { it.readText() })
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
        idGen.set(maxId)
    }

    @Synchronized
    private fun save(): Boolean {
        return try {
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
            val data = arr.toString().toByteArray(Charsets.UTF_8)
            val atomic = AtomicFile(file)
            val stream = atomic.startWrite()
            try {
                stream.write(data)
                atomic.finishWrite(stream)
            } catch (e: Exception) {
                atomic.failWrite(stream)
                throw e
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun newestTimestamp(): Long = items.maxOfOrNull { it.timestamp } ?: 0L

    /** Caller holds the store lock. Remove image files only after the JSON commit. */
    private inline fun commit(change: () -> Unit): Boolean {
        val previous = ArrayList(items)
        change()
        if (!save()) {
            items.clear()
            items.addAll(previous)
            return false
        }
        val retainedImages = items.mapNotNullTo(HashSet()) { it.imagePath }
        previous.filter { it.imagePath != null && it.imagePath !in retainedImages }.forEach(::deleteImageFile)
        notifyListeners()
        return true
    }

    @Synchronized
    fun find(id: Long): ClipItem? = items.find { it.id == id }

    enum class EditResult { SAVED, BLANK, DUPLICATE, UNAVAILABLE, WRITE_FAILED }

    @Synchronized
    fun editText(id: Long, text: String): EditResult {
        val index = items.indexOfFirst { it.id == id && !it.isImage }
        if (index < 0) return EditResult.UNAVAILABLE
        if (text.isBlank()) return EditResult.BLANK
        val original = items[index]
        if (original.text == text) return EditResult.SAVED
        if (items.any { !it.isImage && it.text == text }) return EditResult.DUPLICATE
        return if (commit { items[index] = original.copy(text = text) }) EditResult.SAVED else EditResult.WRITE_FAILED
    }

    /** Records a copied string. Duplicates move to the top instead of repeating. */
    @Synchronized
    fun add(text: String): Boolean {
        if (text.isBlank()) return false
        val existingIndex = items.indexOfFirst { !it.isImage && it.text == text }
        if (existingIndex >= 0 && items[existingIndex].timestamp == newestTimestamp()) return true
        return commit {
            if (existingIndex >= 0) {
                val existing = items.removeAt(existingIndex)
                items.add(0, existing.copy(timestamp = System.currentTimeMillis()))
            } else {
                items.add(0, ClipItem(idGen.incrementAndGet(), text, System.currentTimeMillis(), false))
            }
            trimToSize()
        }
    }

    /** Records a copied image by copying its bytes into private storage. */
    @Synchronized
    fun addImage(uri: Uri): Boolean {
        val ctx = appContext ?: return false
        val sig = uri.toString()
        val existingIndex = items.indexOfFirst { it.isImage && it.sourceUri == sig }
        if (existingIndex >= 0) {
            if (items[existingIndex].timestamp == newestTimestamp()) return true
            return commit {
                val existing = items.removeAt(existingIndex)
                items.add(0, existing.copy(timestamp = System.currentTimeMillis()))
            }
        }

        val dir = File(file.parentFile, IMAGE_DIR)
        if (!dir.exists()) dir.mkdirs()
        val id = idGen.incrementAndGet()
        val dest = File(dir, "$id.img")
        try {
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { out -> input.copyTo(out) }
            } ?: run { dest.delete(); return false }
        } catch (e: Exception) {
            dest.delete()
            return false
        }
        if (dest.length() == 0L) {
            dest.delete()
            return false
        }
        val image = ClipItem(
            id = id, text = "Image", timestamp = System.currentTimeMillis(), pinned = false,
            type = ClipItem.TYPE_IMAGE, imagePath = dest.absolutePath, sourceUri = sig
        )
        val saved = commit { items.add(0, image); trimToSize() }
        if (!saved || !items.contains(image)) dest.delete()
        return saved
    }

    /** Inserts a clip imported from an external history (e.g. Gboard), preserving
     *  its original timestamp/pinned state. Skips if the same text already exists. */
    @Synchronized
    fun addImported(text: String, timestamp: Long, pinned: Boolean) {
        if (text.isBlank()) return
        if (items.any { !it.isImage && it.text == text }) return
        commit {
            items.add(0, ClipItem(idGen.incrementAndGet(), text, timestamp, pinned))
            trimToSize()
        }
    }

    @Synchronized
    fun delete(id: Long) {
        val index = items.indexOfFirst { it.id == id }
        if (index >= 0) {
            commit { items.removeAt(index) }
        }
    }

    @Synchronized
    fun togglePin(id: Long) {
        val index = items.indexOfFirst { it.id == id }
        if (index >= 0) {
            val item = items[index]
            commit {
                items[index] = item.copy(pinned = !item.pinned)
                trimToSize()
            }
        }
    }

    /** Clears everything except pinned clips. */
    @Synchronized
    fun clearUnpinned() {
        if (items.any { !it.pinned }) commit { items.removeAll { !it.pinned } }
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
