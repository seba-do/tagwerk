package me.ttdrp.tagwerk.model

/** Regeln für [EventPrep], ohne Android: Schlüssel, Abgleich mit dem Kalender, Archiv und Übernahme. */
object EventPrepLogic {
    /** So lange bleiben vergangene Checklisten, damit "Vom letzten Termin übernehmen" etwas findet. */
    const val ARCHIVE_DAYS = 30
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** Was der Kalender gerade zu einem Schlüssel sagt. */
    data class Seen(val title: String, val beginMs: Long, val endMs: Long)

    /**
     * Stabiler Schlüssel eines Termins.
     * - Einzeltermin: die iCal-UID, sonst `id:<eventId>`.
     * - Termin einer Serie: dazu `@<ursprüngliche Startzeit>`. Bei einem einzeln verschobenen Termin
     *   (Exception mit [originalId]) ist das [originalInstanceTime], sonst der Beginn der Instanz.
     *   So behält ein verschobener Termin seinen Schlüssel und die Punkte wandern mit.
     *
     * Fehlt die UID, zählt bei einer Exception die ID des Serien-Termins, damit der Schlüssel zu den übrigen
     * Instanzen passt.
     */
    fun key(
        uid: String?,
        eventId: Long,
        originalId: Long?,
        isRecurring: Boolean,
        originalInstanceTime: Long?,
        beginMs: Long,
    ): String {
        val base = uid?.takeIf { it.isNotBlank() } ?: "id:${originalId ?: eventId}"
        val isException = originalId != null || originalInstanceTime != null
        if (!isRecurring && !isException) return base
        return "$base@${originalInstanceTime ?: beginMs}"
    }

    /** Serienteil des Schlüssels, null bei einem Einzeltermin. UIDs enthalten oft selbst ein @. */
    fun seriesBase(key: String): String? = split(key)?.first

    private fun split(key: String): Pair<String, Long>? {
        val at = key.lastIndexOf('@')
        if (at <= 0) return null
        val time = key.substring(at + 1).toLongOrNull() ?: return null
        return key.substring(0, at) to time
    }

    /**
     * Punkte vom jüngsten früheren Termin derselben Serie, der welche hatte: neue IDs, nichts abgehakt.
     * Leer, wenn es keinen gibt oder [key] kein Serientermin ist.
     */
    fun previousItems(preps: List<EventPrep>, key: String): List<Subtask> {
        val (base, time) = split(key) ?: return emptyList()
        val previous = preps
            .filter { it.key != key && it.items.isNotEmpty() }
            .mapNotNull { prep -> split(prep.key)?.takeIf { it.first == base && it.second < time }?.let { prep to it.second } }
            .maxByOrNull { it.second }
            ?.first ?: return emptyList()
        return previous.items.map { it.copy(id = newId(), done = false) }
    }

    /**
     * Legt die Punkte zu einem Termin ab. Ohne Punkte verschwindet der Eintrag ganz:
     * Leere Checklisten werden gar nicht erst gespeichert.
     */
    fun withItems(preps: List<EventPrep>, key: String, seen: Seen, items: List<Subtask>): List<EventPrep> {
        val rest = preps.filterNot { it.key == key }
        if (items.isEmpty()) return rest
        val old = preps.firstOrNull { it.key == key }
        val next = (old ?: EventPrep(key = key, title = seen.title, beginMs = seen.beginMs, endMs = seen.endMs))
            .copy(title = seen.title, beginMs = seen.beginMs, endMs = seen.endMs, items = items)
        return if (old == null) preps + next else preps.map { if (it.key == key) next else it }
    }

    /** Zeitraum, in dem der Kalender nach den gespeicherten Terminen gefragt wird. Großzügig, falls einer verschoben wurde. */
    fun window(preps: List<EventPrep>, nowMs: Long): LongRange? {
        if (preps.isEmpty()) return null
        val from = minOf(preps.minOf { it.beginMs }, nowMs) - ARCHIVE_DAYS * DAY_MS
        val to = maxOf(preps.maxOf { it.endMs }, nowMs) + 120 * DAY_MS
        return from..to
    }

    /**
     * Abgleich mit dem Kalender.
     * - Gefunden: Titel und Zeit übernehmen, auch nach einem Verschieben.
     * - Vorbei: archiviert und nur noch lesbar, nach [ARCHIVE_DAYS] Tagen gelöscht.
     * - Künftig, aber nicht mehr im Kalender: als entfallen markiert.
     *
     * [seen] ist null, wenn der Kalender gerade nicht gefragt werden kann (nicht verbunden, keine Berechtigung,
     * Fehler). Dann wird nichts als entfallen gewertet, denn ein fehlender Termin hieße dann nichts.
     * Taucht ein entfallener Termin wieder auf, etwa nach einer halben Synchronisation, gilt er wieder.
     */
    fun reconcile(preps: List<EventPrep>, seen: Map<String, Seen>?, nowMs: Long): List<EventPrep> {
        val cutoff = nowMs - ARCHIVE_DAYS * DAY_MS
        return preps.mapNotNull { prep ->
            val hit = seen?.get(prep.key)
            val current = if (hit == null) prep else prep.copy(title = hit.title, beginMs = hit.beginMs, endMs = hit.endMs, orphanedAtMs = null)
            val next = when {
                current.orphanedAtMs != null -> current
                current.endMs < nowMs -> current.copy(archived = true)
                hit == null && seen != null -> current.copy(orphanedAtMs = nowMs)
                else -> current.copy(archived = false)
            }
            next.takeUnless { it.items.isEmpty() || (it.archived && it.endMs < cutoff) }
        }
    }

    fun orphans(preps: List<EventPrep>): List<EventPrep> =
        preps.filter { it.orphanedAtMs != null }.sortedBy { it.beginMs }

    /** "In Todo übernehmen": die offenen Punkte als Schritte eines To-dos. */
    fun toTodo(prep: EventPrep, listId: String?): Task = Task(
        title = prep.title,
        emoji = EmojiGuess.forTitle(prep.title),
        tint = EmojiGuess.tintFor(prep.title),
        kind = Kind.TODO,
        listId = listId,
        subtasks = prep.openItems.map { it.copy(done = false) },
    )
}
