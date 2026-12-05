package me.ttdrp.tagwerk

import me.ttdrp.tagwerk.model.CalendarEvent
import me.ttdrp.tagwerk.model.EventPrep
import me.ttdrp.tagwerk.model.EventPrepLogic
import me.ttdrp.tagwerk.model.EventPrepLogic.Seen
import me.ttdrp.tagwerk.model.Kind
import me.ttdrp.tagwerk.model.Subtask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EventPrepTest {
    init {
        TestStrings.install()
    }

    private val day = 24L * 60 * 60 * 1000
    private val now = 1_800_000_000_000L

    private fun event(
        eventId: Long = 7,
        begin: Long = now + day,
        uid: String? = "abc@google.com",
        recurring: Boolean = false,
        originalId: Long? = null,
        originalTime: Long? = null,
    ) = CalendarEvent(
        eventId = eventId, calendarId = 1, title = "Training", beginMs = begin, endMs = begin + 3_600_000,
        allDay = false, color = 0, calendarName = "Privat",
        uid = uid, isRecurring = recurring, originalId = originalId, originalInstanceTime = originalTime,
    )

    private fun items(vararg titles: String, done: Boolean = false) = titles.map { Subtask(id = it, title = it, done = done) }

    private fun prep(key: String, begin: Long, items: List<Subtask> = items("Schuhe"), archived: Boolean = false, orphaned: Long? = null) =
        EventPrep(key = key, title = "Training", beginMs = begin, endMs = begin + 3_600_000, items = items, archived = archived, orphanedAtMs = orphaned)

    // ---- Schlüssel ----

    @Test
    fun `Einzeltermin hat die UID als Schluessel`() {
        assertEquals("abc@google.com", event().prepKey)
    }

    @Test
    fun `Serieninstanz haengt den Beginn an`() {
        val begin = now + 3 * day
        assertEquals("abc@google.com@$begin", event(begin = begin, recurring = true).prepKey)
    }

    @Test
    fun `verschobene Exception behaelt den Schluessel der urspruenglichen Instanz`() {
        val original = now + 3 * day
        val regular = event(eventId = 7, begin = original, recurring = true)
        val moved = event(eventId = 99, begin = original + 2 * 3_600_000, originalId = 7, originalTime = original)
        assertEquals(regular.prepKey, moved.prepKey)
    }

    @Test
    fun `ohne UID dient die Event-ID, bei einer Exception die der Serie`() {
        assertEquals("id:7", event(uid = null).prepKey)
        val original = now + 3 * day
        val regular = event(eventId = 7, begin = original, uid = null, recurring = true)
        val moved = event(eventId = 99, begin = original + day, uid = null, originalId = 7, originalTime = original)
        assertEquals("id:7@$original", regular.prepKey)
        assertEquals(regular.prepKey, moved.prepKey)
    }

    @Test
    fun `UID mit at-Zeichen gilt nicht als Serie`() {
        assertNull(EventPrepLogic.seriesBase("abc@google.com"))
        assertEquals("abc@google.com", EventPrepLogic.seriesBase("abc@google.com@123"))
    }

    // ---- Speichern ----

    @Test
    fun `leere Checklisten werden nicht gespeichert und beim Leeren entfernt`() {
        val e = event()
        assertTrue(EventPrepLogic.withItems(emptyList(), e.prepKey, e.prepSeen, emptyList()).isEmpty())
        val saved = EventPrepLogic.withItems(emptyList(), e.prepKey, e.prepSeen, items("Schuhe"))
        assertEquals(1, saved.size)
        assertTrue(EventPrepLogic.withItems(saved, e.prepKey, e.prepSeen, emptyList()).isEmpty())
    }

    // ---- Abgleich ----

    @Test
    fun `verschobener Termin uebernimmt neue Zeit und Titel`() {
        val p = prep("k", now + day)
        val result = EventPrepLogic.reconcile(listOf(p), mapOf("k" to Seen("Training (Halle)", now + 2 * day, now + 2 * day + 1)), now)
        assertEquals(now + 2 * day, result.single().beginMs)
        assertEquals("Training (Halle)", result.single().title)
        assertNull(result.single().orphanedAtMs)
    }

    @Test
    fun `vergangener Termin wird archiviert, auch wenn er im Kalender fehlt`() {
        val p = prep("k", now - 2 * day)
        val result = EventPrepLogic.reconcile(listOf(p), emptyMap(), now).single()
        assertTrue(result.archived)
        assertNull(result.orphanedAtMs)
    }

    @Test
    fun `kuenftiger Termin, der fehlt, entfaellt`() {
        val result = EventPrepLogic.reconcile(listOf(prep("k", now + day)), emptyMap(), now).single()
        assertEquals(now, result.orphanedAtMs)
        assertEquals(listOf(result), EventPrepLogic.orphans(listOf(result)))
    }

    @Test
    fun `ohne lesbaren Kalender entfaellt nichts`() {
        val result = EventPrepLogic.reconcile(listOf(prep("k", now + day)), null, now).single()
        assertNull(result.orphanedAtMs)
        assertFalse(result.archived)
    }

    @Test
    fun `wieder aufgetauchter Termin ist nicht mehr entfallen`() {
        val p = prep("k", now + day, orphaned = now - 1000)
        val result = EventPrepLogic.reconcile(listOf(p), mapOf("k" to Seen("Training", now + day, now + day + 1)), now).single()
        assertNull(result.orphanedAtMs)
    }

    @Test
    fun `Archiv haelt 30 Tage`() {
        val young = prep("jung", now - 29 * day)
        val old = prep("alt", now - 31 * day, archived = true)
        val result = EventPrepLogic.reconcile(listOf(young, old), emptyMap(), now)
        assertEquals(listOf("jung"), result.map { it.key })
    }

    // ---- Vom letzten Termin ----

    @Test
    fun `uebernimmt die Punkte des juengsten frueheren Termins der Serie, frisch und offen`() {
        val base = "abc@google.com"
        val t1 = now - 14 * day
        val t2 = now - 7 * day
        val t3 = now
        val preps = listOf(
            prep("$base@$t1", t1, items("Alt")),
            prep("$base@$t2", t2, items("Schuhe", "Flasche", done = true), archived = true),
            prep("other@$t2", t2, items("Fremd")),
            prep("$base@${t3 + 7 * day}", t3 + 7 * day, items("Später")),
        )
        val copied = EventPrepLogic.previousItems(preps, "$base@$t3")
        assertEquals(listOf("Schuhe", "Flasche"), copied.map { it.title })
        assertTrue(copied.none { it.done })
        assertTrue(copied.none { it.id == "Schuhe" || it.id == "Flasche" })
    }

    @Test
    fun `Einzeltermin hat keinen Vorgaenger`() {
        val preps = listOf(prep("abc@google.com@1", 1))
        assertTrue(EventPrepLogic.previousItems(preps, "abc@google.com").isEmpty())
    }

    // ---- Termin entfällt ----

    @Test
    fun `In Todo uebernehmen nimmt nur offene Punkte mit`() {
        val p = prep("k", now + day, items("Schuhe") + items("Flasche", done = true), orphaned = now)
        val task = EventPrepLogic.toTodo(p, "inbox")
        assertEquals(Kind.TODO, task.kind)
        assertEquals("inbox", task.listId)
        assertEquals("Training", task.title)
        assertEquals(listOf("Schuhe"), task.subtasks.map { it.title })
        assertNotEquals(null, task.id)
    }
}
