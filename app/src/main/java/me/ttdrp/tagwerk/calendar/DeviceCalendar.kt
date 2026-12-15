package me.ttdrp.tagwerk.calendar

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.database.Cursor
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import me.ttdrp.tagwerk.R
import me.ttdrp.tagwerk.model.CalendarEvent
import me.ttdrp.tagwerk.model.CalendarEvents
import me.ttdrp.tagwerk.model.DeviceCalendarInfo
import me.ttdrp.tagwerk.model.EventPrepLogic
import java.time.LocalDate
import java.time.ZoneId

/**
 * Liest die Kalender, die auf dem Gerät eingerichtet sind: Google-Konten, Exchange oder Sync-Apps wie DAVx5.
 * So braucht Tagwerk weder Server noch eigene Anmeldung. Es wird nur gelesen, nie geschrieben.
 */
class DeviceCalendar(context: Context) {
    private val app = context.applicationContext
    private val resolver = app.contentResolver

    fun hasPermission(): Boolean =
        app.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun calendars(): List<DeviceCalendarInfo> {
        if (!hasPermission()) return emptyList()
        val found = mutableListOf<DeviceCalendarInfo>()
        resolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(
                CalendarContract.Calendars._ID,
                CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                CalendarContract.Calendars.ACCOUNT_NAME,
                CalendarContract.Calendars.CALENDAR_COLOR,
            ),
            "${CalendarContract.Calendars.VISIBLE} = 1",
            null,
            "${CalendarContract.Calendars.ACCOUNT_NAME}, ${CalendarContract.Calendars.CALENDAR_DISPLAY_NAME}",
        )?.use { c ->
            while (c.moveToNext()) {
                found += DeviceCalendarInfo(
                    id = c.getLong(0),
                    name = c.getString(1).orEmpty().ifBlank { app.getString(R.string.calendar_fallback_name) },
                    account = c.getString(2).orEmpty(),
                    color = c.getInt(3),
                )
            }
        }
        return found
    }

    /** Liest bewusst einen Tag zu viel auf beiden Seiten: Die Zuordnung zum Tag trifft [CalendarEvents]. */
    fun events(day: LocalDate, zone: ZoneId, hidden: Set<Long>): List<CalendarEvent> {
        if (!hasPermission()) return emptyList()
        val from = day.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        return instances(from, to)
            .filter { it.calendarId !in hidden && !it.declined }
            .map { it.event }
            .filter { CalendarEvents.occursOn(it, day, zone) }
            .sortedBy { it.beginMs }
    }

    /**
     * Alle Termine im Zeitraum nach ihrem Checklisten-Schlüssel, auch aus ausgeblendeten Kalendern:
     * Ein Termin, den man nur gerade nicht sieht, ist nicht entfallen. Abgesagte zählen als entfallen.
     * Null, wenn der Kalender nicht gelesen werden kann. Dann darf nichts als entfallen gelten.
     */
    fun prepSnapshot(range: LongRange): Map<String, EventPrepLogic.Seen>? {
        if (!hasPermission()) return null
        return runCatching {
            instances(range.first, range.last).associate { it.event.prepKey to it.event.prepSeen }
        }.getOrNull()
    }

    /**
     * Termine der Aufgaben-Kalender im Zeitraum, ohne abgesagte. Ausblenden gilt hier nicht: Die Markierung zählt.
     * Null, wenn der Kalender nicht gelesen werden kann. Dann darf der Abgleich nichts löschen.
     */
    fun taskEvents(range: LongRange, calendars: Set<Long>): List<CalendarEvent>? {
        if (!hasPermission()) return null
        if (calendars.isEmpty()) return emptyList()
        return runCatching {
            instances(range.first, range.last).filter { it.calendarId in calendars && !it.declined }.map { it.event }
        }.getOrNull()
    }

    private class Row(val event: CalendarEvent, val calendarId: Long, val declined: Boolean)

    /** Abgesagte Termine fallen hier schon raus. Fehlt einer Exception die UID, kommt die der Serie dazu. */
    private fun instances(from: Long, to: Long): List<Row> {
        val rows = mutableListOf<Row>()
        CalendarContract.Instances.query(resolver, PROJECTION, from, to)?.use { c ->
            while (c.moveToNext()) {
                if (c.getInt(COL_STATUS) == CalendarContract.Instances.STATUS_CANCELED) continue
                val calendarId = c.getLong(1)
                val event = CalendarEvent(
                    eventId = c.getLong(0),
                    calendarId = calendarId,
                    title = c.getString(2).orEmpty().ifBlank { app.getString(R.string.event_untitled) },
                    beginMs = c.getLong(3),
                    endMs = c.getLong(4),
                    allDay = c.getInt(5) != 0,
                    color = c.getInt(6),
                    calendarName = c.getString(7).orEmpty(),
                    uid = c.getString(COL_UID)?.takeIf { it.isNotBlank() },
                    isRecurring = !c.getString(COL_RRULE).isNullOrBlank(),
                    originalId = c.longOrNull(COL_ORIGINAL_ID),
                    originalInstanceTime = c.longOrNull(COL_ORIGINAL_TIME),
                )
                rows += Row(event, calendarId, c.getInt(COL_ATTENDEE) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED)
            }
        }
        val missing = rows.mapNotNull { r -> r.event.originalId.takeIf { r.event.uid == null } }.toSet()
        if (missing.isEmpty()) return rows
        val masterUids = masterUids(missing)
        return rows.map { r ->
            val uid = r.event.originalId?.takeIf { r.event.uid == null }?.let(masterUids::get)
            if (uid == null) r else Row(r.event.copy(uid = uid), r.calendarId, r.declined)
        }
    }

    private fun masterUids(ids: Set<Long>): Map<Long, String> {
        val found = mutableMapOf<Long, String>()
        resolver.query(
            CalendarContract.Events.CONTENT_URI,
            arrayOf(CalendarContract.Events._ID, CalendarContract.Events.UID_2445),
            "${CalendarContract.Events._ID} IN (${ids.joinToString(",")})",
            null,
            null,
        )?.use { c ->
            while (c.moveToNext()) c.getString(1)?.takeIf { it.isNotBlank() }?.let { found[c.getLong(0)] = it }
        }
        return found
    }

    private fun Cursor.longOrNull(column: Int): Long? = if (isNull(column)) null else getLong(column)

    /** Meldet Änderungen, zum Beispiel wenn eine Synchronisation neue Termine bringt. */
    fun changes(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        resolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }

    private companion object {
        val PROJECTION = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.DISPLAY_COLOR,
            CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
            CalendarContract.Instances.SELF_ATTENDEE_STATUS,
            CalendarContract.Instances.STATUS,
            CalendarContract.Instances.UID_2445,
            CalendarContract.Instances.RRULE,
            CalendarContract.Instances.ORIGINAL_ID,
            CalendarContract.Instances.ORIGINAL_INSTANCE_TIME,
        )
        const val COL_ATTENDEE = 8
        const val COL_STATUS = 9
        const val COL_UID = 10
        const val COL_RRULE = 11
        const val COL_ORIGINAL_ID = 12
        const val COL_ORIGINAL_TIME = 13
    }
}
