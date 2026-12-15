package me.ttdrp.tagwerk.widget

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.provider.CalendarContract
import me.ttdrp.tagwerk.calendar.CalendarSettings
import me.ttdrp.tagwerk.calendar.DeviceCalendar
import me.ttdrp.tagwerk.data.Store
import me.ttdrp.tagwerk.model.CalendarEvent
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Executors

/**
 * Termine für das Tages-Widget. Das Widget zeichnet sofort mit dem letzten Stand und liest den Kalender
 * im Hintergrund nach, denn [Widgets.updateAll] läuft oft auf dem Main Thread. Hat sich etwas geändert,
 * zeichnet [onChanged] das Widget ein zweites Mal.
 */
object WidgetCalendar {
    private data class Snapshot(val day: LocalDate, val events: List<CalendarEvent>)

    private val reader = Executors.newSingleThreadExecutor()

    @Volatile
    private var snapshot: Snapshot? = null

    fun cached(day: LocalDate): List<CalendarEvent> = snapshot?.takeIf { it.day == day }?.events.orEmpty()

    fun reload(context: Context, day: LocalDate, zone: ZoneId, onChanged: () -> Unit) {
        val app = context.applicationContext
        reader.execute {
            val next = Snapshot(day, read(app, day, zone))
            if (next == snapshot) return@execute
            snapshot = next
            onChanged()
        }
    }

    /** Wie in der App: nur mit Verbindung und Berechtigung, ohne ausgeblendete Kalender und ohne Aufgaben-Kalender. Fehler zählen als keine Termine. */
    private fun read(context: Context, day: LocalDate, zone: ZoneId): List<CalendarEvent> {
        val settings = CalendarSettings(context)
        if (!settings.connected) return emptyList()
        return runCatching { DeviceCalendar(context).events(day, zone, settings.notShownAsEvents) }.getOrDefault(emptyList())
    }

    /**
     * Beobachtet den Kalender, solange ein Tages-Widget liegt, auch wenn die App nicht läuft: etwa wenn DAVx5
     * neue Termine bringt. Ein Content-Trigger-Job feuert nur einmal, deshalb plant [CalendarChangeJob] ihn
     * mit [renew] selbst neu ein. Sonst bleibt ein schon geplanter Job stehen.
     */
    fun watch(context: Context, active: Boolean, renew: Boolean = false) {
        val jobs = context.getSystemService(JobScheduler::class.java) ?: return
        val readable = active && CalendarSettings(context).connected && DeviceCalendar(context).hasPermission()
        if (!readable) {
            jobs.cancel(JOB_ID)
            return
        }
        if (!renew && jobs.getPendingJob(JOB_ID) != null) return
        jobs.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(context, CalendarChangeJob::class.java))
                .addTriggerContentUri(
                    JobInfo.TriggerContentUri(CalendarContract.CONTENT_URI, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS),
                )
                // Ein Sync schreibt viele Termine hintereinander: kurz sammeln statt für jeden neu zu zeichnen.
                .setTriggerContentUpdateDelay(UPDATE_DELAY_MS)
                .setTriggerContentMaxDelay(MAX_DELAY_MS)
                .build(),
        )
    }

    private const val JOB_ID = 4711
    private const val UPDATE_DELAY_MS = 2_000L
    private const val MAX_DELAY_MS = 30_000L
}

/** Läuft, wenn sich der Kalender ändert: liest die Termine nach und beobachtet weiter. */
class CalendarChangeJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        // Wie im Beispiel der Android-Doku: erst neu einplanen, sonst gehen Änderungen während der Arbeit verloren.
        WidgetCalendar.watch(app, Widgets.hasDayWidgets(app), renew = true)
        Widgets.updateAll(app, Store.shared(app).state.value)
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}
