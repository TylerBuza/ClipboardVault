package com.tyler.clipboardvault

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import java.util.concurrent.Executors

/**
 * Foreground service that keeps a clipboard listener alive and shows the
 * persistent "recording" notification. On Android 9 and below this listener
 * fires in the background; on Android 10+ the background read is blocked by the
 * OS on stock devices. The notification opens a focused window to capture the
 * current clipboard even when background reads are unavailable.
 */
class ClipboardService : Service() {

    private var clipboard: ClipboardManager? = null
    private var overlay: OverlayController? = null
    private val io = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listener = ClipboardManager.OnPrimaryClipChangedListener {
        // Try a direct read (works when we have focus / on permissive ROMs / with
        // a system-granted background clipboard permission)...
        val read = ClipboardWatcher.capture(this)
        // ...and on rooted devices, pull the copy from the keyboard's history,
        // which captures it even when we're in the background.
        scheduleRootSync()

        if (read != ClipboardWatcher.Result.UNAVAILABLE) {
            cancelSavePrompt()
            overlay?.hideSaveChip()
            // If we could read while no activity was foreground, this OS/ROM allows
            // background clipboard access — remember it so we stop nagging.
            if (read == ClipboardWatcher.Result.SAVED &&
                AppState.isInBackground() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Prefs.setBgConfirmed(this)
            }
        } else if (!RootCapture.isRooted() &&
            Prefs.isSavePromptEnabled(this) &&
            System.currentTimeMillis() - ClipboardCopier.lastCopyMs > 1500
        ) {
            // We couldn't read it (background) and root isn't handling it — offer a
            // one-tap save so the user doesn't have to open the app: a transient
            // popup (if the copy popup is enabled) plus a notification.
            overlay?.showSaveChip()
            postSavePrompt()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ClipStore.init(this)
        createChannel()
        // On Android 12+ starting a foreground service can be refused if we were
        // launched from a disallowed background context. Don't let that crash us;
        // the accessibility service is the primary capture path regardless.
        try {
            startForeground(NOTIF_ID, buildNotification())
        } catch (e: Exception) {
            stopSelf()
            return
        }
        clipboard = (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).also {
            it.addPrimaryClipChangedListener(listener)
        }
        overlay = OverlayController(this)
        overlay?.enable()
        // Probe root + catch up on any clipboard history saved while we weren't
        // running (sync() self-gates on the root check).
        io.execute { RootCapture.sync(this) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Reconcile the floating button with the current permission / preference.
        overlay?.enable()
        return START_STICKY
    }

    override fun onDestroy() {
        try {
            clipboard?.removePrimaryClipChangedListener(listener)
        } catch (_: Exception) {
        }
        overlay?.disable()
        mainHandler.removeCallbacksAndMessages(null)
        io.shutdownNow()
        super.onDestroy()
    }

    /**
     * Gboard writes a copy to its history a moment after the clipboard changes,
     * so we sync a couple of times shortly after a detected copy.
     */
    private fun scheduleRootSync() {
        if (!RootCapture.isRooted()) return
        mainHandler.postDelayed({ io.execute { RootCapture.sync(this) } }, 500)
        mainHandler.postDelayed({ io.execute { RootCapture.sync(this) } }, 2000)
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Clipboard recording",
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = "Keeps Clipboard Vault recording your clipboard history"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)

        val saveChannel = NotificationChannel(
            SAVE_CHANNEL_ID,
            "Save clipboard prompt",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Pops up when you copy, so you can save it with one tap"
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        nm.createNotificationChannel(saveChannel)
    }

    private fun postSavePrompt() {
        // Tapping the notification opens the invisible SaveClipActivity, which
        // grabs focus just long enough to read + save the clip, then closes — so
        // it just flashes rather than opening the full app.
        val savePi = PendingIntent.getActivity(
            this,
            1,
            Intent(this, SaveClipActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
            PendingIntent.FLAG_IMMUTABLE
        )
        // The action button opens the full list instead, in case they want to browse.
        val listPi = PendingIntent.getActivity(
            this,
            2,
            Intent(this, QuickPasteActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, SAVE_CHANNEL_ID)
            .setContentTitle("Item copied")
            .setContentText("Tap to save it to Clipboard Vault")
            .setSmallIcon(R.drawable.ic_clipboard)
            .setContentIntent(savePi)
            .addAction(0, "Open list", listPi)
            .setAutoCancel(true)
            .setSilent(true)
            .setTimeoutAfter(15_000)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        getSystemService(NotificationManager::class.java).notify(SAVE_NOTIF_ID, notification)
    }

    private fun cancelSavePrompt() {
        getSystemService(NotificationManager::class.java).cancel(SAVE_NOTIF_ID)
    }

    private fun buildNotification(): Notification {
        val pi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.toolbar_title))
            .setContentText(getString(R.string.open_to_save))
            .setSmallIcon(R.drawable.ic_clipboard)
            .setContentIntent(pi)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "clipboard_recording"
        private const val SAVE_CHANNEL_ID = "save_prompt"
        private const val NOTIF_ID = 1001
        const val SAVE_NOTIF_ID = 1002

        fun start(context: Context) {
            val intent = Intent(context, ClipboardService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                // e.g. ForegroundServiceStartNotAllowedException when the OS won't
                // permit a background start. Safe to ignore — capture continues via
                // the accessibility service, and the activity restarts it on resume.
            }
        }
    }
}
