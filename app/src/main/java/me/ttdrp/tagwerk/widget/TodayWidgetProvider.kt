package me.ttdrp.tagwerk.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import me.ttdrp.tagwerk.data.Store

/** Grundlage aller Tagwerk-Widgets: Jeder Anlass baut alle neu auf, damit sie denselben Stand zeigen. */
abstract class TagwerkWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    override fun onDisabled(context: Context) = refresh(context)

    /** Vor Android 12 wählt das Widget sein Layout selbst, also nach jeder Größenänderung neu. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = refresh(context)

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        // Ältere Widget-Versionen schickten ihre Tipps noch hierher statt an den WidgetActionReceiver.
        WidgetActions.handle(context, intent)
    }

    protected fun refresh(context: Context) = Widgets.updateAll(context, Store.shared(context).state.value)
}

/**
 * Das Fokus-Widget. Klein: Aufgabe oder Timer, breit zusätzlich die Schritte.
 * Der Klassenname bleibt, damit platzierte Widgets erhalten bleiben.
 */
open class TodayWidgetProvider : TagwerkWidgetProvider()

/** Dasselbe Fokus-Widget mit breiter Startgröße. Bleibt als eigener Eintrag, weil schon Widgets darauf stehen. */
class TodayWidgetWideProvider : TodayWidgetProvider()

/** Heute: Wochentag und Bläschen, breit die Aufgaben nach Tageszeit. */
class DayWidgetProvider : TagwerkWidgetProvider()

/** Liste: offene To-dos einer gewählten Liste. */
class ListWidgetProvider : TagwerkWidgetProvider() {
    override fun onDeleted(context: Context, ids: IntArray) {
        ids.forEach { ListWidgetPrefs.remove(context, it) }
    }
}
