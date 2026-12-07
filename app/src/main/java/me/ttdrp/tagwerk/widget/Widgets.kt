package me.ttdrp.tagwerk.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.SizeF
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import androidx.compose.ui.graphics.toArgb
import me.ttdrp.tagwerk.model.AppState
import me.ttdrp.tagwerk.model.Task
import me.ttdrp.tagwerk.model.TodayWidget
import me.ttdrp.tagwerk.ui.tintColor
import java.time.LocalDate
import java.time.ZoneId

/** Gemeinsames aller Tagwerk-Widgets: Neuaufbau nach jeder Änderung, Takt und Größenwahl. */
object Widgets {
    /** Ab dieser Breite (dp) zeigen die Widgets ihr breites Layout. Vier Zellen sind auf Telefonen etwa 280 bis 360 dp. */
    const val WIDE_FROM_DP = 250f
    private const val SMALLEST_DP = 40f

    /** Läuft nach jeder Änderung am Speicher und bei Datum, Uhrzeit oder Größe. */
    fun updateAll(context: Context, state: AppState) {
        val app = context.applicationContext
        val manager = AppWidgetManager.getInstance(app) ?: return
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val focusSmall = ids(app, manager, TodayWidgetProvider::class.java)
        val focusWide = ids(app, manager, TodayWidgetWideProvider::class.java)
        val day = ids(app, manager, DayWidgetProvider::class.java)
        val list = ids(app, manager, ListWidgetProvider::class.java)
        val current = TodayWidget.current(state, today, zone)
        val active = focusSmall.isNotEmpty() || focusWide.isNotEmpty() || day.isNotEmpty() || list.isNotEmpty()
        scheduleRefresh(app, active, zone, current)
        TodayWidgetRenderer.update(app, manager, focusSmall, focusWide, current)
        DayWidgetRenderer.update(app, manager, day, state, today, zone)
        ListWidgetRenderer.update(app, manager, list, state)
    }

    private fun ids(context: Context, manager: AppWidgetManager, provider: Class<*>): IntArray =
        manager.getAppWidgetIds(ComponentName(context, provider))

    /**
     * Ein Widget, zwei Layouts: Ab Android 12 wählt der Launcher selbst nach Größe, auch beim Ziehen.
     * Davor entscheidet die gemeldete Breite, und ein Größenwechsel baut das Widget neu auf.
     */
    fun responsive(
        manager: AppWidgetManager,
        id: Int,
        defaultWide: Boolean,
        small: () -> RemoteViews,
        wide: () -> RemoteViews,
    ): RemoteViews {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return RemoteViews(mapOf(SizeF(SMALLEST_DP, SMALLEST_DP) to small(), SizeF(WIDE_FROM_DP, SMALLEST_DP) to wide()))
        }
        // Im Hochformat gilt die kleinste gemeldete Breite.
        val width = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        val isWide = if (width <= 0) defaultWide else width >= WIDE_FROM_DP
        return if (isWide) wide() else small()
    }

    /** Ab Android 12 löst der Launcher die Farbe selbst auf, so folgt sie auch einem Wechsel auf hell oder dunkel. */
    fun textColor(context: Context, views: RemoteViews, viewId: Int, @ColorRes color: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            views.setColorStateList(viewId, "setTextColor", color)
        } else {
            views.setTextColor(viewId, context.getColor(color))
        }
    }

    fun taskColor(task: Task): Int = task.color?.let { it or 0xFF000000.toInt() } ?: tintColor(task.tint).toArgb()

    /** Zum neuen Tag und, bei laufendem Timer, für den Fortschrittsring. */
    private fun scheduleRefresh(context: Context, active: Boolean, zone: ZoneId, current: TodayWidget.Current?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pending = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, WidgetActionReceiver::class.java).setAction(WidgetActions.ACTION_REFRESH),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (active) {
            val atMs = TodayWidget.nextRefreshAtMs(System.currentTimeMillis(), zone, current?.focus, current?.task?.subtasks.orEmpty())
            alarms.setAndAllowWhileIdle(AlarmManager.RTC, atMs, pending)
        } else {
            alarms.cancel(pending)
        }
    }
}
