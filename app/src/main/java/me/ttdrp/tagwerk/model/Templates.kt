package me.ttdrp.tagwerk.model

import java.time.LocalDate

/** Vorlagen für einzelne Aufgaben: speichern, einfügen, umbenennen, löschen. */
object Templates {
    sealed interface Target {
        data class Day(val day: LocalDate) : Target
        data class OnList(val listId: String?) : Target
    }

    /** Steps kommen offen in die Vorlage, eine feste Uhrzeit wird zur Tageszeit. */
    fun fromTask(task: Task): TaskTemplate = TaskTemplate(
        name = task.title,
        title = task.title,
        emoji = task.emoji,
        tint = task.tint,
        color = task.color,
        minutes = task.minutes,
        daypart = task.startMinute?.let(::daypartOf) ?: task.daypart,
        steps = task.subtasks.map { it.copy(done = false) },
    )

    /** Eine neue Aufgabe aus der Vorlage. Steps bekommen neue IDs, damit zwei Einfügungen sich nichts teilen. */
    fun instantiate(template: TaskTemplate, target: Target): Task {
        val base = Task(
            title = template.title,
            emoji = template.emoji,
            tint = template.tint,
            color = template.color,
            minutes = template.minutes,
            daypart = template.daypart,
            subtasks = template.steps.map { it.copy(id = newId(), done = false) },
        )
        return when (target) {
            is Target.Day -> base.copy(kind = Kind.PLAN, epochDay = target.day.toEpochDay())
            is Target.OnList -> base.copy(kind = Kind.TODO, listId = target.listId)
        }
    }

    /** Für das Formular: übernimmt den Inhalt, lässt Art, Tag und Liste der angefangenen Aufgabe stehen. */
    fun applyTo(task: Task, template: TaskTemplate): Task = task.copy(
        title = template.title,
        emoji = template.emoji,
        tint = template.tint,
        color = template.color,
        minutes = template.minutes,
        daypart = template.daypart,
        startMinute = null,
        subtasks = template.steps.map { it.copy(id = newId(), done = false) },
    )

    fun rename(templates: List<TaskTemplate>, id: String, name: String): List<TaskTemplate> =
        templates.map { if (it.id == id && name.isNotBlank()) it.copy(name = name.trim()) else it }

    fun delete(templates: List<TaskTemplate>, id: String): List<TaskTemplate> = templates.filterNot { it.id == id }
}
