package me.ttdrp.tagwerk.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import me.ttdrp.tagwerk.MainActivity
import me.ttdrp.tagwerk.alarm.FocusAlarmScheduler
import me.ttdrp.tagwerk.alarm.TaskReminderScheduler
import me.ttdrp.tagwerk.model.Kind
import me.ttdrp.tagwerk.model.Task
import java.time.LocalDate

/** Was ein Tipp auf ein Widget auslöst. Die Uri macht die Intents je Aufgabe und Zweck verschieden. */
object WidgetIntents {
    private const val EXTRA_NEW_KIND = "me.ttdrp.tagwerk.widget.NEW_KIND"
    private const val EXTRA_NEW_LIST = "me.ttdrp.tagwerk.widget.NEW_LIST"
    private const val NEW_PLAN = "plan"
    private const val NEW_TODO = "todo"
    private const val IMMUTABLE = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    /** Vorlagen für Listen-Einträge werden je Zeile ergänzt und müssen deshalb veränderlich sein. */
    private const val MUTABLE = PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(context, 0, openAppIntent(context), IMMUTABLE)

    /** Holt die App nach vorn, wie das Symbol im Launcher. */
    fun openAppIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
        .setAction(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun openFocus(context: Context) = activity(context, "focus") { it.putExtra(FocusAlarmScheduler.EXTRA_OPEN_FOCUS, true) }

    fun startFocus(context: Context, taskId: String) =
        activity(context, "start/${Uri.encode(taskId)}") { it.putExtra(TaskReminderScheduler.EXTRA_START_FOCUS, taskId) }

    fun openTask(context: Context, taskId: String) =
        activity(context, "task/${Uri.encode(taskId)}") { it.putExtra(TaskReminderScheduler.EXTRA_OPEN_TASK, taskId) }

    /** Öffnet das Formular für eine neue Aufgabe von heute. */
    fun newPlanTask(context: Context) = activity(context, "new/plan") { it.putExtra(EXTRA_NEW_KIND, NEW_PLAN) }

    /** Öffnet das Formular für ein neues To-do in der Liste, null für ohne Liste. */
    fun newTodo(context: Context, listId: String?) = activity(context, "new/todo/${Uri.encode(listId ?: "")}") {
        it.putExtra(EXTRA_NEW_KIND, NEW_TODO).putExtra(EXTRA_NEW_LIST, listId)
    }

    fun newTaskTemplate(intent: Intent): Task? = when (intent.getStringExtra(EXTRA_NEW_KIND)) {
        NEW_PLAN -> Task(title = "", kind = Kind.PLAN, epochDay = LocalDate.now().toEpochDay())
        NEW_TODO -> Task(title = "", kind = Kind.TODO, listId = intent.getStringExtra(EXTRA_NEW_LIST))
        else -> null
    }

    fun clearNewTask(intent: Intent) {
        intent.removeExtra(EXTRA_NEW_KIND)
        intent.removeExtra(EXTRA_NEW_LIST)
    }

    fun action(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, WidgetActionReceiver::class.java).setAction(action),
        IMMUTABLE,
    )

    fun toggleStep(context: Context, taskId: String, stepId: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, WidgetActionReceiver::class.java)
            .setAction(WidgetActions.ACTION_TOGGLE_STEP)
            .setData(Uri.parse("tagwerk://widget/toggle/${Uri.encode(taskId)}/${Uri.encode(stepId)}"))
            .putExtra(WidgetActions.EXTRA_TASK_ID, taskId)
            .putExtra(WidgetActions.EXTRA_STEP_ID, stepId),
        IMMUTABLE,
    )

    /**
     * Vorlage für Listen mit Haken. Eine Collection kennt nur eine Vorlage, deshalb läuft Abhaken und Öffnen
     * über [WidgetTapActivity]. Ohne eigene Action übernimmt die Vorlage die Action des Fill-ins.
     */
    fun tapTemplate(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, WidgetTapActivity::class.java)
            .setData(Uri.parse("tagwerk://widget/template/tap"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
        MUTABLE,
    )

    /** Vorlage für einen Tipp auf eine Zeile, der die Aufgabe in der App öffnet. */
    fun openTaskTemplate(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java)
            .setData(Uri.parse("tagwerk://widget/template/open"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        MUTABLE,
    )

    fun fillInToggle(taskId: String): Intent = Intent()
        .setAction(WidgetActions.ACTION_TOGGLE_DONE)
        .putExtra(WidgetActions.EXTRA_TASK_ID, taskId)

    /** Termin im Tages-Widget: öffnet die App über [WidgetTapActivity]. */
    fun fillInOpenApp(): Intent = Intent().setAction(WidgetTapActivity.ACTION_OPEN_APP)

    fun fillInOpen(taskId: String): Intent = Intent()
        .setAction(WidgetTapActivity.ACTION_OPEN_TASK)
        .putExtra(TaskReminderScheduler.EXTRA_OPEN_TASK, taskId)

    /** Öffnet die Aufgabe in der App, aus [WidgetTapActivity] heraus. */
    fun openTaskIntent(context: Context, taskId: String): Intent = Intent(context, MainActivity::class.java)
        .setData(Uri.parse("tagwerk://widget/task/${Uri.encode(taskId)}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra(TaskReminderScheduler.EXTRA_OPEN_TASK, taskId)

    private fun activity(context: Context, path: String, extras: (Intent) -> Unit): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java)
            .setData(Uri.parse("tagwerk://widget/$path"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .also(extras),
        IMMUTABLE,
    )
}
