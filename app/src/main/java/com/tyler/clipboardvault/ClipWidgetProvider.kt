package com.tyler.clipboardvault

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews

/**
 * Home-screen widget showing recent clips. Tapping a clip copies it back to the
 * clipboard; tapping the header opens the app.
 */
class ClipWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_clip)

            // Header -> open the app.
            val openIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widgetHeader, openIntent)

            // Populate the list from a RemoteViewsService.
            val serviceIntent = Intent(context, ClipWidgetService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
            }
            views.setRemoteAdapter(R.id.widgetList, serviceIntent)
            views.setEmptyView(R.id.widgetList, R.id.widgetEmpty)

            // One template PendingIntent for all rows; each row supplies its ID
            // through a fill-in intent (see ClipWidgetFactory).
            val copyIntent = Intent(context, ClipWidgetProvider::class.java).apply {
                action = ACTION_COPY
            }
            val copyPending = PendingIntent.getBroadcast(
                context,
                0,
                copyIntent,
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            views.setPendingIntentTemplate(R.id.widgetList, copyPending)

            appWidgetManager.updateAppWidget(id, views)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_COPY) {
            ClipStore.init(context)
            ClipStore.find(intent.getLongExtra(EXTRA_ID, -1))?.let { ClipboardCopier.copy(context, it) }
        }
    }

    companion object {
        const val ACTION_COPY = "com.tyler.clipboardvault.action.WIDGET_COPY"
        const val EXTRA_ID = "com.tyler.clipboardvault.extra.CLIP_ID"

        /** Tells any placed widgets to reload their list. */
        fun notifyDataChanged(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(
                ComponentName(context, ClipWidgetProvider::class.java)
            )
            if (ids.isNotEmpty()) {
                manager.notifyAppWidgetViewDataChanged(ids, R.id.widgetList)
            }
        }
    }
}
