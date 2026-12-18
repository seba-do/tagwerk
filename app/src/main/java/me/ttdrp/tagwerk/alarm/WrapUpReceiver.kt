package me.ttdrp.tagwerk.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import me.ttdrp.tagwerk.data.Store
import me.ttdrp.tagwerk.model.WrapUp
import java.time.LocalDateTime

/**
 * Der Alarm selbst kommt ohne Action und zeigt die Meldung. Mit Action kommen Neustart, App-Update
 * oder eine geänderte Uhrzeit: Dann wird nur neu geplant, damit nicht mitten am Tag eine Meldung erscheint.
 */
class WrapUpReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val scheduler = WrapUpScheduler(app)
        if (intent.action == null) scheduler.show(Store.shared(app).state.value, WrapUp.reviewDay(LocalDateTime.now()))
        scheduler.scheduleNext(System.currentTimeMillis())
    }
}
