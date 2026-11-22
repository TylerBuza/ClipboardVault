package com.tyler.clipboardvault

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * A translucent, focused window opened by the floating bubble. Because it holds
 * window focus, it can read the clipboard — so it captures whatever was just
 * copied (even on stock Android, where background reads are blocked) and shows
 * the recent-clips list. Tap a clip to copy it back, then it closes so you can
 * paste into the app you were using.
 */
class QuickPasteActivity : AppCompatActivity() {

    private lateinit var adapter: ClipAdapter
    private val storeListener: () -> Unit = { refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_quick_paste)
        ClipStore.init(this)

        val recycler = findViewById<RecyclerView>(R.id.quickList)
        recycler.layoutManager = LinearLayoutManager(this)
        adapter = ClipAdapter(
            onCopy = { if (ClipboardCopier.copy(this, it)) finish() },
            onEdit = { EditClipDialog.show(this, it.id) },
            onTogglePin = { ClipStore.togglePin(it.id) },
            onDelete = { ClipStore.delete(it.id) }
        )
        recycler.adapter = adapter

        findViewById<View>(R.id.quickClose).setOnClickListener { finish() }
        findViewById<View>(R.id.quickScrim).setOnClickListener { finish() }
    }

    override fun onResume() {
        super.onResume()
        AppState.onActivityResumed()
        ClipStore.addListener(storeListener)
        refresh()
    }

    override fun onPause() {
        AppState.onActivityPaused()
        ClipStore.removeListener(storeListener)
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            // We now hold focus, so the clipboard is readable: capture the clip
            // the user just copied before showing the list.
            ClipboardWatcher.capture(this)
            refresh()
        }
    }

    private fun refresh() {
        val all = ClipStore.all().take(50)
        adapter.submitList(all)
        findViewById<TextView>(R.id.quickEmpty).visibility =
            if (all.isEmpty()) View.VISIBLE else View.GONE
    }
}
