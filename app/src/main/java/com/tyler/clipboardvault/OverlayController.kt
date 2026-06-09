package com.tyler.clipboardvault

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager

/**
 * Shows a transient "Save copied item" popup when a copy is detected that we
 * can't read in the background. There is NO persistent floating button — the
 * popup only appears right after you copy, auto-hides after a few seconds, and
 * also disappears the moment you tap it. Tapping it opens [SaveClipActivity],
 * which grabs focus, saves the clip, and vanishes.
 */
class OverlayController(private val context: Context) {

    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val themed = ContextThemeWrapper(context, R.style.Theme_ClipboardVault)

    private var saveChip: View? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val hideChipRunnable = Runnable { hideSaveChip() }

    /** Reconcile with the current permission / preference (hides the popup if no longer allowed). */
    fun enable() {
        if (!canShow()) hideSaveChip()
    }

    fun disable() {
        hideSaveChip()
    }

    /**
     * Show the popup near where the floating button used to rest. Resets the
     * auto-hide timer each time so rapid copies keep it visible briefly.
     */
    fun showSaveChip() {
        if (!canShow()) return
        mainHandler.post {
            if (saveChip == null) addSaveChip()
            mainHandler.removeCallbacks(hideChipRunnable)
            mainHandler.postDelayed(hideChipRunnable, CHIP_TIMEOUT_MS)
        }
    }

    fun hideSaveChip() {
        mainHandler.removeCallbacks(hideChipRunnable)
        saveChip?.let { runCatching { windowManager.removeView(it) } }
        saveChip = null
    }

    private fun canShow(): Boolean =
        Settings.canDrawOverlays(context) && Prefs.isOverlayEnabled(context)

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    @SuppressLint("InflateParams")
    private fun addSaveChip() {
        val view = LayoutInflater.from(themed).inflate(R.layout.overlay_save_chip, null)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(12)
            y = dp(120)
        }
        view.setOnClickListener {
            hideSaveChip()
            openSaveClip()
        }
        saveChip = view
        runCatching { windowManager.addView(view, params) }
    }

    private fun openSaveClip() {
        // We hold SYSTEM_ALERT_WINDOW, which grants a background-activity-start
        // exemption, so launching from the popup tap is allowed.
        val intent = Intent(context, SaveClipActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        runCatching { context.startActivity(intent) }
    }

    companion object {
        private const val CHIP_TIMEOUT_MS = 10_000L
    }
}
