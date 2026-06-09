package com.tyler.clipboardvault

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Restarts the recording service after the device reboots. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            ClipboardService.start(context)
        }
    }
}
