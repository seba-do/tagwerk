package me.ttdrp.tagwerk.calendar

import android.content.Context

/** Ob der Gerätekalender verbunden ist und welche Kalender ausgeblendet sind. App und Widgets lesen dasselbe. */
class CalendarSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var connected: Boolean
        get() = prefs.getBoolean(KEY_CONNECTED, false)
        set(value) = prefs.edit().putBoolean(KEY_CONNECTED, value).apply()

    var hidden: Set<Long>
        get() = prefs.getStringSet(KEY_HIDDEN, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
        set(value) = prefs.edit().putStringSet(KEY_HIDDEN, value.map(Long::toString).toSet()).apply()

    /** Kalender, deren Termine als Aufgaben in den Plan kommen statt als Termin-Karten. */
    var taskCalendars: Set<Long>
        get() = prefs.getStringSet(KEY_TASKS, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
        set(value) = prefs.edit().putStringSet(KEY_TASKS, value.map(Long::toString).toSet()).apply()

    /** Was als Termin-Karte erscheint: Ausgeblendetes nicht und Aufgaben-Kalender auch nicht, die sind schon Aufgaben. */
    val notShownAsEvents: Set<Long> get() = hidden + taskCalendars

    private companion object {
        const val KEY_TASKS = "calendar_tasks"
        const val KEY_CONNECTED = "calendar_connected"
        const val KEY_HIDDEN = "calendar_hidden"
    }
}
