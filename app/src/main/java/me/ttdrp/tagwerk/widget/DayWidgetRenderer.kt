package me.ttdrp.tagwerk.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.view.View
import android.widget.RemoteViews
import me.ttdrp.tagwerk.R
import me.ttdrp.tagwerk.model.AppState
import me.ttdrp.tagwerk.model.CalendarEvent
import me.ttdrp.tagwerk.model.CalendarEvents
import me.ttdrp.tagwerk.model.Task
import me.ttdrp.tagwerk.model.WidgetContent
import me.ttdrp.tagwerk.ui.formatMinutes
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Das Widget "Heute": klein Wochentag und Bläschen, breit Aufgaben und Termine nach Tageszeit, Aufgaben zum Abhaken. */
object DayWidgetRenderer {
    private class Bubble(val root: Int, val circle: Int, val emoji: Int)

    private val BUBBLES = listOf(
        Bubble(R.id.widget_bubble1, R.id.widget_bubble1_circle, R.id.widget_bubble1_emoji),
        Bubble(R.id.widget_bubble2, R.id.widget_bubble2_circle, R.id.widget_bubble2_emoji),
        Bubble(R.id.widget_bubble3, R.id.widget_bubble3_circle, R.id.widget_bubble3_emoji),
        Bubble(R.id.widget_bubble4, R.id.widget_bubble4_circle, R.id.widget_bubble4_emoji),
        Bubble(R.id.widget_bubble5, R.id.widget_bubble5_circle, R.id.widget_bubble5_emoji),
        Bubble(R.id.widget_bubble6, R.id.widget_bubble6_circle, R.id.widget_bubble6_emoji),
        Bubble(R.id.widget_bubble7, R.id.widget_bubble7_circle, R.id.widget_bubble7_emoji),
        Bubble(R.id.widget_bubble8, R.id.widget_bubble8_circle, R.id.widget_bubble8_emoji),
    )
    private const val EMOJI_SP = 16f
    private const val MORE_SP = 12f

    fun update(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
        state: AppState,
        today: LocalDate,
        zone: ZoneId,
        events: List<CalendarEvent>,
    ) {
        if (ids.isEmpty()) return
        val open = WidgetContent.openToday(state, today, zone)
        // Termine nur in der breiten Liste, die Bläschen im kleinen Widget bleiben den Aufgaben vorbehalten.
        val rows = WidgetContent.dayRows(WidgetContent.todayTasks(state, today), events, today, zone) { it.label }
        ids.forEach { id ->
            manager.updateAppWidget(
                id,
                Widgets.responsive(
                    manager,
                    id,
                    defaultWide = false,
                    small = { small(context, today, open) },
                    wide = { wide(context, id, today, zone, rows) },
                ),
            )
        }
    }

    private fun small(context: Context, today: LocalDate, open: List<Task>): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_day_small)
        views.setOnClickPendingIntent(R.id.widget_root, WidgetIntents.openApp(context))
        views.setTextViewText(R.id.widget_day_weekday, today.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault())))
        views.setTextViewText(R.id.widget_day_number, today.dayOfMonth.toString())
        val bubbles = WidgetContent.bubbles(open)
        BUBBLES.forEachIndexed { index, slot ->
            val task = bubbles.shown.getOrNull(index)
            when {
                task != null -> {
                    views.setViewVisibility(slot.root, View.VISIBLE)
                    views.setInt(slot.circle, "setColorFilter", Widgets.taskColor(task))
                    views.setTextViewText(slot.emoji, task.emoji)
                    views.setTextViewTextSize(slot.emoji, android.util.TypedValue.COMPLEX_UNIT_SP, EMOJI_SP)
                    views.setContentDescription(slot.root, task.title)
                }
                index == bubbles.shown.size && bubbles.overflow > 0 -> {
                    views.setViewVisibility(slot.root, View.VISIBLE)
                    views.setInt(slot.circle, "setColorFilter", context.getColor(R.color.widget_outline))
                    views.setTextViewText(slot.emoji, "+${bubbles.overflow}")
                    views.setTextViewTextSize(slot.emoji, android.util.TypedValue.COMPLEX_UNIT_SP, MORE_SP)
                    Widgets.textColor(context, views, slot.emoji, R.color.widget_on_surface)
                }
                // Leere Plätze halten das Raster, nur ohne Aufgaben fällt es ganz weg.
                else -> views.setViewVisibility(slot.root, if (open.isEmpty()) View.GONE else View.INVISIBLE)
            }
        }
        views.setViewVisibility(R.id.widget_day_all_done, if (open.isEmpty()) View.VISIBLE else View.GONE)
        return views
    }

    private fun wide(context: Context, id: Int, today: LocalDate, zone: ZoneId, rows: List<WidgetContent.Row>): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_day_list)
        views.setOnClickPendingIntent(R.id.widget_root, WidgetIntents.openApp(context))
        val title = today.format(DateTimeFormatter.ofPattern(context.getString(R.string.widget_day_header_pattern), Locale.getDefault()))
        views.setTextViewText(R.id.widget_day_title, title)
        views.setOnClickPendingIntent(R.id.widget_add, WidgetIntents.newPlanTask(context))
        WidgetRows.fill(
            context,
            views,
            id,
            rows,
            WidgetRows.Tap.TOGGLE,
            eventMeta = { CalendarEvents.timeLabel(it, today, zone) },
        ) { WidgetContent.timeLabel(it, ::formatMinutes) }
        return views
    }
}
