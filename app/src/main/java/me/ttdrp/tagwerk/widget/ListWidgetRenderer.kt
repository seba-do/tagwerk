package me.ttdrp.tagwerk.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.widget.RemoteViews
import me.ttdrp.tagwerk.R
import me.ttdrp.tagwerk.model.AppState
import me.ttdrp.tagwerk.model.Task
import me.ttdrp.tagwerk.model.WidgetContent
import me.ttdrp.tagwerk.ui.formatMinutes

/** Welche Liste ein Widget zeigt, je Widget gemerkt. */
object ListWidgetPrefs {
    private const val FILE = "widgets"
    private const val NO_LIST = ""

    /** Gewählt ist eine Liste oder "ohne Liste" ([listId] null). */
    data class Choice(val listId: String?)

    private fun key(appWidgetId: Int) = "list_$appWidgetId"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun get(context: Context, appWidgetId: Int): Choice? =
        prefs(context).getString(key(appWidgetId), null)?.let { Choice(it.takeUnless { id -> id == NO_LIST }) }

    fun set(context: Context, appWidgetId: Int, choice: Choice) =
        prefs(context).edit().putString(key(appWidgetId), choice.listId ?: NO_LIST).apply()

    fun remove(context: Context, appWidgetId: Int) = prefs(context).edit().remove(key(appWidgetId)).apply()
}

/** Das Widget "Liste": klein die offenen To-dos, breit nach Priorität gruppiert und zum Abhaken. */
object ListWidgetRenderer {
    fun update(context: Context, manager: AppWidgetManager, ids: IntArray, state: AppState) {
        ids.forEach { id ->
            // Ohne Wahl, etwa wenn der Launcher die Einstellung übersprungen hat, gilt die erste Liste.
            val choice = ListWidgetPrefs.get(context, id)
            val listId = if (choice == null) state.lists.firstOrNull()?.id else choice.listId
            val list = listId?.let { wanted -> state.lists.firstOrNull { it.id == wanted } }
            val name = when {
                listId == null -> context.getString(R.string.widget_list_none)
                list == null -> context.getString(R.string.widget_list_missing)
                else -> list.name
            }
            val todos = if (listId != null && list == null) emptyList() else WidgetContent.openTodos(state, listId)
            val title = context.getString(R.string.widget_list_header, name, todos.size)
            // Eine gelöschte Liste nimmt nichts mehr an, neue To-dos landen dann ohne Liste.
            val addTo = list?.id
            manager.updateAppWidget(
                id,
                Widgets.responsive(
                    manager,
                    id,
                    defaultWide = false,
                    small = { build(context, id, title, addTo, todos, wide = false) },
                    wide = { build(context, id, title, addTo, todos, wide = true) },
                ),
            )
        }
    }

    private fun build(context: Context, id: Int, title: String, addTo: String?, todos: List<Task>, wide: Boolean): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_list)
        views.setOnClickPendingIntent(R.id.widget_root, WidgetIntents.openApp(context))
        views.setTextViewText(R.id.widget_list_title, title)
        views.setOnClickPendingIntent(R.id.widget_add, WidgetIntents.newTodo(context, addTo))
        if (wide) {
            val rows = WidgetContent.rows(WidgetContent.byPriority(todos)) { it.label }
            WidgetRows.fill(context, views, id, rows, WidgetRows.Tap.TOGGLE) { it.durationMinutes?.let(::formatMinutes) }
        } else {
            WidgetRows.fill(context, views, id, todos.map { WidgetContent.Row.Item(it) }, WidgetRows.Tap.OPEN) { null }
        }
        return views
    }
}
