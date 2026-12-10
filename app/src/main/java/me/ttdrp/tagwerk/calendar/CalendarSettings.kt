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

    private companion object {
        const val KEY_CONNECTED = "calendar_connected"
        const val KEY_HIDDEN = "calendar_hidden"
    }
}
