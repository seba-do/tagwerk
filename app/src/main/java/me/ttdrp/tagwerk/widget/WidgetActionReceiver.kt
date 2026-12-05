package me.ttdrp.tagwerk.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import me.ttdrp.tagwerk.alarm.FocusAlarmScheduler
import me.ttdrp.tagwerk.alarm.TaskReminderScheduler
import me.ttdrp.tagwerk.data.Store
import me.ttdrp.tagwerk.model.AppState
import me.ttdrp.tagwerk.model.FocusClock
import me.ttdrp.tagwerk.model.TodayWidget

/** Nimmt die Tipps aller Widgets an. Die App läuft dabei womöglich nicht. */
class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WidgetActions.handle(context, intent)
    }
}

object WidgetActions {
    // Die Werte stammen aus der ersten Widget-Version, platzierte Widgets senden sie noch bis zum nächsten Neuaufbau.
    const val ACTION_TOGGLE_STEP = "me.ttdrp.tagwerk.widget.TOGGLE_STEP"
    const val ACTION_REFRESH = "me.ttdrp.tagwerk.widget.REFRESH"
    const val ACTION_EXTEND = "me.ttdrp.tagwerk.widget.EXTEND"
    const val ACTION_TOGGLE_PAUSE = "me.ttdrp.tagwerk.widget.TOGGLE_PAUSE"
    const val ACTION_FINISH = "me.ttdrp.tagwerk.widget.FINISH"
    const val ACTION_TOGGLE_DONE = "me.ttdrp.tagwerk.widget.TOGGLE_DONE"
    const val EXTRA_TASK_ID = "me.ttdrp.tagwerk.widget.TASK_ID"
    const val EXTRA_STEP_ID = "me.ttdrp.tagwerk.widget.STEP_ID"
    private const val EXTEND_MINUTES = 5

    /** true, wenn die Aktion zu den Widgets gehört. */
    fun handle(context: Context, intent: Intent): Boolean {
        when (intent.action) {
            ACTION_TOGGLE_STEP -> {
                val taskId = intent.getStringExtra(EXTRA_TASK_ID) ?: return true
                val stepId = intent.getStringExtra(EXTRA_STEP_ID) ?: return true
                change(context) { s, _ -> s.copy(tasks = TodayWidget.toggleStep(s.tasks, taskId, stepId)) }
            }
            ACTION_TOGGLE_DONE -> {
                val taskId = intent.getStringExtra(EXTRA_TASK_ID) ?: return true
                change(context) { s, now -> s.copy(tasks = TodayWidget.toggleDone(s.tasks, taskId, now)) }
            }
            ACTION_EXTEND -> change(context) { s, _ -> s.copy(focus = s.focus?.let { FocusClock.extend(it, EXTEND_MINUTES) }) }
            ACTION_TOGGLE_PAUSE -> change(context) { s, now -> s.copy(focus = s.focus?.let { TodayWidget.togglePause(it, now) }) }
            ACTION_FINISH -> change(context) { s, now -> FocusClock.finish(s, now) }
            ACTION_REFRESH, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_DATE_CHANGED ->
                Widgets.updateAll(context, Store.shared(context).state.value)
            else -> return false
        }
        return true
    }

    /** Der Speicher baut danach alle Widgets neu. Alarme und Erinnerungen stellt das Widget selbst nach. */
    private fun change(context: Context, change: (AppState, Long) -> AppState) {
        val app = context.applicationContext
        val store = Store.shared(app)
        val now = System.currentTimeMillis()
        store.update { change(it, now) }
        FocusAlarmScheduler(app).sync(store.state.value, now)
        TaskReminderScheduler(app).sync(store.state.value, now)
    }
}
