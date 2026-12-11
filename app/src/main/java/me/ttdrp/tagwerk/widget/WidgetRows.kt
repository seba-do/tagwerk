package me.ttdrp.tagwerk.widget

import android.app.PendingIntent
import android.content.Context
import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import androidx.core.widget.RemoteViewsCompat
import me.ttdrp.tagwerk.R
import me.ttdrp.tagwerk.model.CalendarEvent
import me.ttdrp.tagwerk.model.WidgetContent
import me.ttdrp.tagwerk.model.WidgetContent.Row

/** Scrollbare Listen der Widgets "Heute" und "Liste". Die Zeilen stecken direkt im Widget, ohne eigenen Dienst. */
object WidgetRows {
    /** Kopfzeile, Aufgabe und Termin: drei verschiedene Layouts. */
    private const val VIEW_TYPES = 3

    enum class Tap { TOGGLE, OPEN }

    /**
     * [meta] liefert die zweite Zeile einer Aufgabe oder null. Ein Tipp auf die Zeile öffnet die Aufgabe in der App,
     * mit [Tap.TOGGLE] trägt jede Aufgabe zusätzlich einen Haken. [eventMeta] liefert die Uhrzeit eines Termins.
     * Termine haben keinen Haken, ein Tipp öffnet die App.
     */
    fun fill(
        context: Context,
        views: RemoteViews,
        appWidgetId: Int,
        rows: List<Row>,
        tap: Tap,
        eventMeta: (CalendarEvent) -> String = { "" },
        meta: (me.ttdrp.tagwerk.model.Task) -> String?,
    ) {
        val nowMs = System.currentTimeMillis()
        val items = RemoteViewsCompat.RemoteCollectionItems.Builder()
            .setViewTypeCount(VIEW_TYPES)
        rows.forEachIndexed { index, row ->
            val item = when (row) {
                is Row.Header -> header(context, row.title)
                is Row.Item -> task(context, row, tap, meta(row.task))
                is Row.Event -> event(context, row.event, eventMeta(row.event), WidgetContent.isPast(row.event, nowMs))
            }
            items.addItem(index.toLong(), item)
        }
        RemoteViewsCompat.setRemoteAdapter(context, views, appWidgetId, R.id.widget_list, items.build())
        views.setEmptyView(R.id.widget_list, R.id.widget_list_empty)
        val template: PendingIntent = when (tap) {
            Tap.TOGGLE -> WidgetIntents.tapTemplate(context)
            Tap.OPEN -> WidgetIntents.openTaskTemplate(context)
        }
        views.setPendingIntentTemplate(R.id.widget_list, template)
    }

    private fun header(context: Context, title: String) = RemoteViews(context.packageName, R.layout.widget_row_header).apply {
        setTextViewText(R.id.widget_row_header, title)
    }

    private fun task(context: Context, row: Row.Item, tap: Tap, meta: String?): RemoteViews {
        val task = row.task
        val views = RemoteViews(context.packageName, R.layout.widget_row_task)
        views.setInt(R.id.widget_row_circle, "setColorFilter", Widgets.taskColor(task))
        views.setTextViewText(R.id.widget_row_emoji, task.emoji)
        views.setTextViewText(R.id.widget_row_title, if (task.isDone) struckThrough(task.title) else task.title)
        Widgets.textColor(context, views, R.id.widget_row_title, if (task.isDone) R.color.widget_on_surface_variant else R.color.widget_on_surface)
        views.setViewVisibility(R.id.widget_row_meta, if (meta == null) View.GONE else View.VISIBLE)
        meta?.let { views.setTextViewText(R.id.widget_row_meta, it) }
        when (tap) {
            Tap.TOGGLE -> {
                views.setViewVisibility(R.id.widget_row_check, View.VISIBLE)
                views.setImageViewResource(R.id.widget_row_check, if (task.isDone) R.drawable.widget_check_done else R.drawable.widget_check_open)
                views.setOnClickFillInIntent(R.id.widget_row_check, WidgetIntents.fillInToggle(task.id))
                views.setOnClickFillInIntent(R.id.widget_row, WidgetIntents.fillInOpen(task.id))
            }
            Tap.OPEN -> {
                views.setViewVisibility(R.id.widget_row_check, View.GONE)
                views.setOnClickFillInIntent(R.id.widget_row, WidgetIntents.fillInOpen(task.id))
            }
        }
        return views
    }

    /** Wie die Karte in der App: Kreis in der Farbe des Kalenders mit Kalender-Symbol. Vorbei heißt grau. */
    private fun event(context: Context, event: CalendarEvent, meta: String, past: Boolean): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_row_event)
        // Vorbei: Kreis in der Randfarbe wie das "+N"-Bläschen, statt die ganze Zeile durchsichtig zu machen.
        val color = if (past) context.getColor(R.color.widget_outline) else event.color or 0xFF000000.toInt()
        views.setInt(R.id.widget_row_circle, "setColorFilter", color)
        views.setInt(R.id.widget_row_icon, "setColorFilter", if (ColorUtils.calculateLuminance(color) > 0.5) Color.BLACK else Color.WHITE)
        views.setTextViewText(R.id.widget_row_title, event.title)
        Widgets.textColor(context, views, R.id.widget_row_title, if (past) R.color.widget_on_surface_variant else R.color.widget_on_surface)
        views.setViewVisibility(R.id.widget_row_meta, if (meta.isBlank()) View.GONE else View.VISIBLE)
        views.setTextViewText(R.id.widget_row_meta, meta)
        views.setOnClickFillInIntent(R.id.widget_row, WidgetIntents.fillInOpenApp())
        return views
    }

    fun struckThrough(text: String) = SpannableString(text).apply {
        setSpan(StrikethroughSpan(), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}
