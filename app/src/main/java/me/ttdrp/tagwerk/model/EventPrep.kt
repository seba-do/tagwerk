package me.ttdrp.tagwerk.model

import kotlinx.serialization.Serializable

/**
 * Checkliste zu einem Kalendertermin, zum Beispiel was zum Training mit muss.
 * Der Termin selbst bleibt im Kalender, hier liegen nur die Punkte und ein Abbild von Titel und Zeit,
 * damit Archiv und "Termin entfällt" auch ohne den Termin noch etwas anzeigen können.
 *
 * [key] kommt aus [EventPrepLogic.key] und überlebt das Verschieben eines Termins.
 */
@Serializable
data class EventPrep(
    val key: String,
    val title: String,
    val beginMs: Long,
    val endMs: Long,
    val items: List<Subtask> = emptyList(),
    /** Der Termin ist vorbei: nur noch lesen, nach [EventPrepLogic.ARCHIVE_DAYS] Tagen weg. */
    val archived: Boolean = false,
    /** Seit wann der Termin im Kalender fehlt. Dann entscheidet der Nutzer im Liegengeblieben-Stapel. */
    val orphanedAtMs: Long? = null,
) {
    val doneCount: Int get() = items.count { it.done }
    val openItems: List<Subtask> get() = items.filterNot { it.done }
}
