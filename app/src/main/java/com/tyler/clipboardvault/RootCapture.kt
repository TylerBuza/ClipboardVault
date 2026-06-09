package com.tyler.clipboardvault

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File

/**
 * Root-only background capture. Stock Android blocks third-party apps from
 * reading the clipboard in the background, but keyboards (IMEs) are allowed to —
 * and most keyboards record every copy into a SQLite history database. On a
 * rooted device we read those databases directly (no focus required), giving
 * true background capture of everything you copy.
 *
 * Supported keyboards (auto-discovered): Gboard, Samsung Keyboard (Honeyboard),
 * Microsoft SwiftKey. For each, we find any "*clip*" database, then detect the
 * text / timestamp / pinned / image columns generically so schema differences
 * across versions don't break it.
 */
object RootCapture {

    /** Keyboard app data directories to look for clipboard databases in. */
    private val DATA_DIRS = listOf(
        "/data/data/com.google.android.inputmethod.latin", // Gboard
        "/data/data/com.samsung.android.honeyboard",       // Samsung Keyboard
        "/data/data/com.touchtype.swiftkey",               // Microsoft SwiftKey
        "/data/data/com.touchtype.swiftkey.beta"
    )

    private val TEXT_COLS = listOf(
        "text", "clip_text", "cliptext", "clip", "clip_data", "content",
        "snippet", "body", "value", "data"
    )
    private val TS_COLS = listOf(
        "timestamp", "time", "date", "created", "created_at",
        "modified", "modified_at", "copy_time", "copied_at"
    )
    private val PIN_COLS = listOf(
        "item_type", "is_pinned", "pinned", "is_fixed", "fixed", "is_locked", "locked"
    )
    private val URI_COLS = listOf("uri", "image_uri", "image", "image_path", "file_path", "path")

    @Volatile
    private var rooted: Boolean? = null

    /** Last known root status for UI/gating. Fast and main-thread-safe; false until [probe]. */
    fun isRooted(): Boolean = rooted ?: false

    /**
     * Verifies root by invoking `su` (prompts Magisk once, then cached). Modern
     * Magisk is systemless, so checking for an su *file* is unreliable — we exec
     * it. MUST be called off the main thread.
     */
    fun probe(): Boolean {
        rooted?.let { return it }
        val result = try {
            val process = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
            val out = process.inputStream.bufferedReader().readText()
            process.waitFor()
            out.contains("uid=0")
        } catch (e: Exception) {
            false
        }
        rooted = result
        return result
    }

    /** Pulls new clips from every supported keyboard's history. MUST be off the main thread. */
    @Synchronized
    fun sync(context: Context) {
        if (!probe()) return
        ClipStore.init(context)
        for (dir in DATA_DIRS) {
            runCatching { syncDir(context, dir) }
        }
    }

    private fun syncDir(context: Context, dataDir: String) {
        val dbDir = "$dataDir/databases"
        val names = suExec("ls \"$dbDir\" 2>/dev/null")
            .lineSequence()
            .map { it.trim() }
            .filter { it.endsWith(".db") && it.lowercase().contains("clip") }
            .toList()
        for (name in names) {
            runCatching { importDb(context, "$dbDir/$name") }
        }
    }

    private fun importDb(context: Context, dbPath: String) {
        val cacheDir = File(context.cacheDir, "kbsync").apply { mkdirs() }
        val copy = File(cacheDir, "src.db")
        val wal = File(cacheDir, "src.db-wal")
        val shm = File(cacheDir, "src.db-shm")
        try {
            if (!suCat(dbPath, copy)) return
            suCat("$dbPath-wal", wal)
            suCat("$dbPath-shm", shm)

            SQLiteDatabase.openDatabase(copy.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                val tables = mutableListOf<String>()
                db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
                    while (c.moveToNext()) tables.add(c.getString(0))
                }
                for (table in tables) {
                    if (!table.lowercase().contains("clip")) continue
                    runCatching { importTable(context, db, table) }
                }
            }
        } finally {
            copy.delete(); wal.delete(); shm.delete()
        }
    }

    private fun importTable(context: Context, db: SQLiteDatabase, table: String) {
        // Discover this table's columns.
        val cols = mutableListOf<String>()
        db.rawQuery("PRAGMA table_info(\"$table\")", null).use { c ->
            val nameIdx = c.getColumnIndex("name")
            while (c.moveToNext()) cols.add(c.getString(nameIdx))
        }
        val lower = cols.associateBy { it.lowercase() }
        val textCol = TEXT_COLS.firstNotNullOfOrNull { lower[it] } ?: return
        val tsCol = TS_COLS.firstNotNullOfOrNull { lower[it] }
        val pinCol = PIN_COLS.firstNotNullOfOrNull { lower[it] }
        val uriCol = URI_COLS.firstNotNullOfOrNull { lower[it] }

        db.rawQuery("SELECT * FROM \"$table\"", null).use { c ->
            val ti = c.getColumnIndex(textCol)
            val tsi = tsCol?.let { c.getColumnIndex(it) } ?: -1
            val pi = pinCol?.let { c.getColumnIndex(it) } ?: -1
            val ui = uriCol?.let { c.getColumnIndex(it) } ?: -1
            while (c.moveToNext()) {
                val text = if (ti >= 0 && !c.isNull(ti)) c.getString(ti) else null
                val ts = normalizeTimestamp(if (tsi >= 0 && !c.isNull(tsi)) c.getLong(tsi) else 0L)
                val pinned = pi >= 0 && c.getInt(pi) == 1
                val uri = if (ui >= 0 && !c.isNull(ui)) c.getString(ui) else null
                if (!text.isNullOrBlank()) {
                    ClipStore.addImported(text.trim(), ts, pinned)
                } else if (!uri.isNullOrBlank() && uri.startsWith("/")) {
                    val imgDir = File(context.filesDir, "images").apply { mkdirs() }
                    val dest = File(imgDir, "kb_${uri.hashCode()}.img")
                    if (suCat(uri, dest)) ClipStore.addImportedImage(dest, ts, pinned, uri)
                }
            }
        }
    }

    /** Accepts epoch seconds or millis; falls back to now for missing/garbage values. */
    private fun normalizeTimestamp(value: Long): Long = when {
        value <= 0L -> System.currentTimeMillis()
        value < 1_000_000_000_000L -> value * 1000L // looks like seconds
        else -> value
    }

    private fun suExec(cmd: String): String {
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))
            val out = process.inputStream.bufferedReader().readText()
            process.waitFor()
            out
        } catch (e: Exception) {
            ""
        }
    }

    private fun suCat(src: String, dest: File): Boolean {
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("su", "-c", "cat \"$src\""))
            dest.outputStream().use { out -> process.inputStream.copyTo(out) }
            process.waitFor()
            dest.length() > 0
        } catch (e: Exception) {
            false
        }
    }
}
