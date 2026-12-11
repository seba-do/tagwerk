package me.ttdrp.tagwerk.widget

import android.app.Activity
import android.os.Bundle
import me.ttdrp.tagwerk.alarm.TaskReminderScheduler

/**
 * Trampolin für Listenzeilen: Eine Collection hat nur eine Vorlage, Abhaken und Öffnen brauchen aber beides.
 * Ein Broadcast dürfte die App nicht öffnen (Background-Activity-Start), deshalb diese Activity ohne Fenster.
 */
class WidgetTapActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        when (intent.action) {
            WidgetActions.ACTION_TOGGLE_DONE -> WidgetActions.handle(this, intent)
            ACTION_OPEN_TASK -> intent.getStringExtra(TaskReminderScheduler.EXTRA_OPEN_TASK)?.let {
                startActivity(WidgetIntents.openTaskIntent(this, it))
            }
            ACTION_OPEN_APP -> startActivity(WidgetIntents.openAppIntent(this))
        }
        // Theme.NoDisplay verlangt finish() vor onResume.
        finish()
    }

    companion object {
        const val ACTION_OPEN_TASK = "me.ttdrp.tagwerk.widget.OPEN_TASK"
        const val ACTION_OPEN_APP = "me.ttdrp.tagwerk.widget.OPEN_APP"
    }
}
