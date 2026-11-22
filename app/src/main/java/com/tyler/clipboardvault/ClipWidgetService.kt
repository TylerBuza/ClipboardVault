package com.tyler.clipboardvault

import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService

/** Supplies the row views for the home-screen widget list. */
class ClipWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        ClipWidgetFactory(applicationContext)
}

private class ClipWidgetFactory(
    private val context: Context
) : RemoteViewsService.RemoteViewsFactory {

    private var items: List<ClipItem> = emptyList()

    override fun onCreate() {
        ClipStore.init(context)
    }

    override fun onDataSetChanged() {
        ClipStore.init(context)
        items = ClipStore.all().take(50)
    }

    override fun onDestroy() {
        items = emptyList()
    }

    override fun getCount(): Int = items.size

    override fun getViewAt(position: Int): RemoteViews? {
        val item = items.getOrNull(position) ?: return null
        val views = RemoteViews(context.packageName, R.layout.widget_item)
        views.setTextViewText(R.id.widgetItemText, item.text.take(200))
        views.setViewVisibility(
            R.id.widgetItemPin,
            if (item.pinned) View.VISIBLE else View.GONE
        )
        val fillIn = Intent().putExtra(ClipWidgetProvider.EXTRA_ID, item.id)
        views.setOnClickFillInIntent(R.id.widgetItemRoot, fillIn)
        return views
    }

    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount(): Int = 1
    override fun getItemId(position: Int): Long = items.getOrNull(position)?.id ?: -1
    override fun hasStableIds(): Boolean = true
}
