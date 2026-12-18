package me.ttdrp.tagwerk.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.ttdrp.tagwerk.BuildConfig
import me.ttdrp.tagwerk.R
import me.ttdrp.tagwerk.alarm.FocusAlarmScheduler
import me.ttdrp.tagwerk.alarm.TaskReminderScheduler
import me.ttdrp.tagwerk.alarm.WrapUpScheduler
import me.ttdrp.tagwerk.ai.Assistant
import me.ttdrp.tagwerk.ai.AssistantException
import me.ttdrp.tagwerk.ai.Conversation
import me.ttdrp.tagwerk.ai.DEFAULT_MODEL
import me.ttdrp.tagwerk.ai.PromptText
import me.ttdrp.tagwerk.ai.ProposedTask
import me.ttdrp.tagwerk.ai.Proposals
import me.ttdrp.tagwerk.ai.SecretStore
import me.ttdrp.tagwerk.ai.SuggestedItem
import me.ttdrp.tagwerk.calendar.CalendarSettings
import me.ttdrp.tagwerk.calendar.DeviceCalendar
import me.ttdrp.tagwerk.data.Store
import me.ttdrp.tagwerk.model.AppState
import me.ttdrp.tagwerk.model.CalendarEvent
import me.ttdrp.tagwerk.model.CalendarTasks
import me.ttdrp.tagwerk.model.CarryOver
import me.ttdrp.tagwerk.model.DayLog
import me.ttdrp.tagwerk.model.DayLogs
import me.ttdrp.tagwerk.model.DeviceCalendarInfo
import me.ttdrp.tagwerk.model.EventPrep
import me.ttdrp.tagwerk.model.EventPrepLogic
import me.ttdrp.tagwerk.model.Grouping
import me.ttdrp.tagwerk.model.applyGroup
import me.ttdrp.tagwerk.model.EmojiGuess
import me.ttdrp.tagwerk.model.FocusClock
import me.ttdrp.tagwerk.model.Daypart
import me.ttdrp.tagwerk.model.Insights
import me.ttdrp.tagwerk.model.FocusSound
import me.ttdrp.tagwerk.model.Kind
import me.ttdrp.tagwerk.sound.FocusSoundPrefs
import me.ttdrp.tagwerk.sound.FocusSoundService
import me.ttdrp.tagwerk.model.Recurrence
import me.ttdrp.tagwerk.model.ReminderSettings
import me.ttdrp.tagwerk.model.Repeat
import me.ttdrp.tagwerk.model.Reorder
import me.ttdrp.tagwerk.model.Subtask
import me.ttdrp.tagwerk.model.Task
import me.ttdrp.tagwerk.model.withDoneToggled
import me.ttdrp.tagwerk.model.withStepToggled
import me.ttdrp.tagwerk.model.TaskTemplate
import me.ttdrp.tagwerk.model.Templates
import me.ttdrp.tagwerk.model.TodoList
import me.ttdrp.tagwerk.model.WrapUpSettings
import me.ttdrp.tagwerk.model.newId
import me.ttdrp.tagwerk.model.str
import me.ttdrp.tagwerk.widget.Widgets
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class CalendarUi(
    val connected: Boolean = false,
    val permitted: Boolean = false,
    val calendars: List<DeviceCalendarInfo> = emptyList(),
    val hidden: Set<Long> = emptySet(),
    /** Kalender, deren Termine als Aufgaben in den Plan kommen. */
    val taskCalendars: Set<Long> = emptySet(),
)

data class ChatEntry(
    val id: String = newId(),
    val fromUser: Boolean,
    val text: String,
    val proposals: List<ProposedTask> = emptyList(),
    val toolUseIds: List<String> = emptyList(),
    val decision: Boolean? = null,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store.shared(app)
    private val focusAlarms = FocusAlarmScheduler(app)
    private val taskReminders = TaskReminderScheduler(app)
    private val wrapUp = WrapUpScheduler(app)
    private val secrets = SecretStore(app)
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    val state: StateFlow<AppState> = store.state

    private val _hasKey = MutableStateFlow(secrets.apiKey() != null)
    val hasKey: StateFlow<Boolean> = _hasKey
    private val _model = MutableStateFlow(prefs.getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL)
    val model: StateFlow<String> = _model
    private val _baseUrl = MutableStateFlow(prefs.getString("base_url", "").orEmpty())
    val baseUrl: StateFlow<String> = _baseUrl

    private val _chat = MutableStateFlow<List<ChatEntry>>(emptyList())
    val chat: StateFlow<List<ChatEntry>> = _chat
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice

    private var assistant: Assistant? = null
    private val conversation = Conversation()

    private val _feedback = MutableStateFlow(
        FeedbackSettings(
            sound = prefs.getBoolean("feedback_sound", true),
            motion = prefs.getBoolean("feedback_motion", true),
            haptics = prefs.getBoolean("feedback_haptics", true),
        ),
    )
    val feedback: StateFlow<FeedbackSettings> = _feedback

    /** Gelöschte Aufgabe samt Platz, damit "Rückgängig" sie genau dorthin zurücklegt. */
    data class Undo(val task: Task, val index: Int)
    private val _undo = MutableStateFlow<Undo?>(null)
    val undo: StateFlow<Undo?> = _undo

    private val _openFocus = MutableStateFlow(false)
    val openFocus: StateFlow<Boolean> = _openFocus

    private val _openTask = MutableStateFlow<String?>(null)
    val openTask: StateFlow<String?> = _openTask

    /** Vorlage für das Formular einer neuen Aufgabe, etwa aus dem "+" eines Widgets. */
    private val _openNew = MutableStateFlow<Task?>(null)
    val openNew: StateFlow<Task?> = _openNew

    private val deviceCalendar = DeviceCalendar(app)
    private val calendarSettings = CalendarSettings(app)
    private val _calendarUi = MutableStateFlow(CalendarUi())
    val calendarUi: StateFlow<CalendarUi> = _calendarUi
    private val _calendarVersion = MutableStateFlow(0)
    val calendarVersion: StateFlow<Int> = _calendarVersion
    private var calendarChanges: Job? = null

    private val _reminderSettings = MutableStateFlow(taskReminders.settings())
    val reminderSettings: StateFlow<ReminderSettings> = _reminderSettings

    private val _wrapUpSettings = MutableStateFlow(wrapUp.settings())
    val wrapUpSettings: StateFlow<WrapUpSettings> = _wrapUpSettings

    private val _openWrapUp = MutableStateFlow(false)
    val openWrapUp: StateFlow<Boolean> = _openWrapUp
    private val _focusSound = MutableStateFlow(FocusSoundPrefs.get(app))
    val focusSound: StateFlow<FocusSound?> = _focusSound
    private val soundListener: (FocusSound?) -> Unit = { _focusSound.value = it }

    init {
        FocusSoundPrefs.listeners += soundListener
        // Der Klang folgt dem Timer: läuft er, läuft der Klang; Pause, Ende oder Abbrechen halten ihn an.
        viewModelScope.launch {
            combine(state.map { FocusSoundService.shouldPlay(it) }.distinctUntilChanged(), _focusSound) { play, sound -> play to sound }
                .distinctUntilChanged()
                .collect { (_, sound) -> FocusSoundService.sync(getApplication(), state.value, sound) }
        }
        refreshCalendars()
        wrapUp.scheduleNext(System.currentTimeMillis())
        viewModelScope.launch {
            state.collect { taskReminders.sync(it, System.currentTimeMillis()) }
        }
        // Alle Wege zum Timer laufen über den Speicher, also hängt auch der Alarm nur an ihm.
        viewModelScope.launch {
            state.map { s -> s.focus to s.tasks.firstOrNull { it.id == s.focus?.taskId }?.subtasks }
                .distinctUntilChanged()
                .collect { focusAlarms.sync(state.value, System.currentTimeMillis()) }
        }
    }

    override fun onCleared() {
        FocusSoundPrefs.listeners -= soundListener
    }

    fun setFocusSound(sound: FocusSound?) = FocusSoundPrefs.set(getApplication(), sound)

    fun requestOpenFocus() { _openFocus.value = true }
    fun focusOpened() { _openFocus.value = false }

    fun requestOpenTask(id: String) { _openTask.value = id }
    fun taskOpened() { _openTask.value = null }

    fun requestNew(template: Task) { _openNew.value = template }
    fun newOpened() { _openNew.value = null }

    /** "Fokus starten" aus einer Erinnerung. Die Aufgabe kann inzwischen erledigt oder gelöscht sein. */
    fun startFocusFromReminder(id: String) {
        val task = Recurrence.find(state.value.tasks, id)?.takeUnless { it.isDone } ?: return
        startFocus(task)
        requestOpenFocus()
    }

    fun setReminderSettings(value: ReminderSettings) {
        taskReminders.saveSettings(value)
        _reminderSettings.value = value
        taskReminders.sync(state.value, System.currentTimeMillis())
    }

    fun requestOpenWrapUp() { _openWrapUp.value = true }
    fun wrapUpOpened() {
        _openWrapUp.value = false
        wrapUp.dismiss()
    }

    fun setWrapUpSettings(value: WrapUpSettings) {
        wrapUp.saveSettings(value)
        _wrapUpSettings.value = value
        wrapUp.scheduleNext(System.currentTimeMillis())
        if (value.autoCarry) carryAutomatically()
    }

    /** Jedes Öffnen der App: Ein neuer Tag kann begonnen haben. */
    fun onAppResumed() {
        if (_wrapUpSettings.value.autoCarry) carryAutomatically()
        val pruned = Insights.prune(state.value, LocalDate.now(), ZoneId.systemDefault())
        if (pruned !== state.value) store.update { Insights.prune(it, LocalDate.now(), ZoneId.systemDefault()) }
        reconcileEventPreps()
        syncCalendarTasks()
    }

    private fun carryAutomatically() {
        val today = LocalDate.now()
        if (CarryOver.leftovers(state.value.tasks, today).isEmpty()) return
        store.update { s -> s.copy(tasks = CarryOver.carryToToday(s.tasks, today)) }
    }

    fun clearNotice() { _notice.value = null }
    fun notify(text: String) { _notice.value = text }

    // ---- Aufgaben ----

    fun saveTask(task: Task) = store.update { s -> s.copy(tasks = Recurrence.upsert(s.tasks, task)) }

    /** Änderung an einem Termin einer Serie, für [scope] Termine. */
    fun editOccurrence(edited: Task, repeat: Repeat?, scope: Recurrence.EditScope) = store.update { s ->
        s.copy(tasks = Recurrence.applyEdit(s.tasks, edited, repeat, scope))
    }

    fun deleteOccurrence(id: String, scope: Recurrence.EditScope) = store.update { s ->
        val tasks = Recurrence.delete(s.tasks, id, scope)
        s.copy(tasks = tasks, focus = s.focus?.takeIf { f -> tasks.any { it.id == f.taskId } })
    }

    fun deleteTask(id: String) = store.update { s ->
        val deleted = s.tasks.firstOrNull { it.id == id }
        val dismissed = deleted?.let { CalendarTasks.dismiss(s, it) } ?: s
        dismissed.copy(tasks = s.tasks.filterNot { it.id == id }, focus = s.focus?.takeUnless { it.taskId == id })
    }

    fun deleteWithUndo(task: Task) {
        val index = state.value.tasks.indexOfFirst { it.id == task.id }
        if (index < 0) return
        deleteTask(task.id)
        _undo.value = Undo(task, index)
    }

    fun undoDelete(undo: Undo) {
        store.update { s ->
            val tasks = s.tasks.toMutableList()
            tasks.add(undo.index.coerceAtMost(tasks.size), undo.task)
            val key = undo.task.calendar?.key
            s.copy(tasks = tasks, dismissedCalendarTasks = s.dismissedCalendarTasks.filterNot { it.key == key })
        }
        _undo.value = null
    }

    fun clearUndo() { _undo.value = null }

    fun moveTask(id: String, beforeId: String?, daypart: Daypart?) = store.update { s ->
        val ready = Recurrence.materialize(Recurrence.materialize(s.tasks, id), beforeId)
        s.copy(tasks = Reorder.move(ready, id, beforeId, daypart))
    }

    /** Mit Gruppen übernimmt die Aufgabe den Wert der Gruppe, in die sie gezogen wurde. */
    fun moveTaskToGroup(id: String, beforeId: String?, grouping: Grouping, group: String?) = store.update { s ->
        val moved = Reorder.move(s.tasks, id, beforeId, null)
        s.copy(tasks = if (group == null) moved else moved.map { if (it.id == id) applyGroup(it, grouping, group) else it })
    }

    fun setFeedback(value: FeedbackSettings) {
        prefs.edit()
            .putBoolean("feedback_sound", value.sound)
            .putBoolean("feedback_motion", value.motion)
            .putBoolean("feedback_haptics", value.haptics)
            .apply()
        _feedback.value = value
    }

    fun toggleDone(task: Task) = saveTask(task.withDoneToggled(System.currentTimeMillis()))

    fun toggleSubtask(task: Task, sub: Subtask) = saveTask(task.withStepToggled(sub.id))

    fun duplicateTask(task: Task) {
        store.update { s -> s.copy(tasks = Recurrence.duplicate(s.tasks, task)) }
        notify(str(R.string.notice_copied, task.title))
    }

    /** Bei einem Termin einer Serie wandert nur dieser eine Tag, ein To-do landet damit im Plan. */
    fun rescheduleTask(task: Task, day: LocalDate) {
        if (task.kind == Kind.PLAN && task.epochDay == day.toEpochDay()) return
        saveTask(task.copy(kind = Kind.PLAN, epochDay = day.toEpochDay()))
        notify(str(R.string.notice_rescheduled, task.title, day.format(DateTimeFormatter.ofPattern(str(R.string.notice_rescheduled_pattern), Locale.getDefault()))))
    }

    // ---- Liegengebliebenes und Tagesabschluss ----

    /** Ohne Meldung: Im Stapel und im Abschluss sieht man direkt, wohin die Aufgabe gewandert ist. */
    fun carryTo(task: Task, day: LocalDate) = saveTask(CarryOver.moveTo(task, day))

    fun carryAllTo(tasks: List<Task>, day: LocalDate) {
        val ids = tasks.map { it.id }.toSet()
        store.update { s -> s.copy(tasks = CarryOver.moveAll(s.tasks, ids, day)) }
        notify(str(R.string.notice_carried_all, tasks.size, day.format(DateTimeFormatter.ofPattern(str(R.string.notice_rescheduled_pattern), Locale.getDefault()))))
    }

    /** Auf die eigene Liste, sonst die erste. */
    fun carryToList(task: Task) {
        val list = state.value.lists.firstOrNull { it.id == task.listId } ?: state.value.lists.firstOrNull()
        saveTask(CarryOver.toList(task, list?.id))
        list?.let { notify(str(R.string.notice_moved_to_list, task.title, it.name)) }
    }

    fun saveDayLog(log: DayLog) = store.update { s ->
        Insights.prune(s.copy(dayLogs = DayLogs.record(s.dayLogs, log)), LocalDate.now(), ZoneId.systemDefault())
    }

    fun scheduleToday(task: Task) {
        saveTask(task.copy(kind = Kind.PLAN, epochDay = LocalDate.now().toEpochDay()))
        notify(str(R.string.notice_scheduled_today, task.title))
    }

    fun moveToList(task: Task, list: TodoList) {
        saveTask(task.copy(kind = Kind.TODO, epochDay = null, startMinute = null, listId = list.id))
        notify(str(R.string.notice_moved_to_list, task.title, list.name))
    }

    // ---- Vorlagen ----

    fun saveAsTemplate(task: Task) {
        store.update { s -> s.copy(templates = s.templates + Templates.fromTask(task)) }
        notify(str(R.string.notice_template_saved, task.title))
    }

    fun insertTemplate(template: TaskTemplate, target: Templates.Target) {
        saveTask(Templates.instantiate(template, target))
        notify(str(R.string.notice_template_inserted, template.title))
    }

    fun renameTemplate(id: String, name: String) = store.update { s -> s.copy(templates = Templates.rename(s.templates, id, name)) }

    fun deleteTemplate(template: TaskTemplate) {
        store.update { s -> s.copy(templates = Templates.delete(s.templates, template.id)) }
        notify(str(R.string.notice_template_deleted, template.name))
    }

    fun addList(name: String) = store.update { s ->
        s.copy(lists = s.lists + TodoList(name = name.trim()))
    }

    fun renameList(id: String, name: String) = store.update { s ->
        s.copy(lists = s.lists.map { if (it.id == id) it.copy(name = name.trim()) else it })
    }

    fun deleteList(id: String) = store.update { s ->
        s.copy(lists = s.lists.filterNot { it.id == id }, tasks = s.tasks.filterNot { it.listId == id && it.kind == Kind.TODO })
    }

    // ---- Fokus ----

    private val _focusAsk = MutableStateFlow<Task?>(null)
    /** Aufgabe ohne Dauer, für die die UI erst nach der Fokus-Länge fragt. */
    val focusAsk: StateFlow<Task?> = _focusAsk

    /** Ohne Dauer startet nichts: [focusAsk] fragt die Länge ab, die Aufgabe selbst bleibt ohne Dauer. */
    fun startFocus(task: Task, minutes: Int? = task.openMinutes) {
        if (minutes == null) {
            _focusAsk.value = task
            return
        }
        _focusAsk.value = null
        store.update { s ->
            // Eine Instanz muss gespeichert sein, damit der Timer sie auch nach einem Neustart wiederfindet.
            s.copy(
                tasks = Recurrence.upsert(s.tasks, task),
                focus = FocusClock.start(task.id, minutes, System.currentTimeMillis()),
            )
        }
    }

    fun cancelFocusAsk() { _focusAsk.value = null }

    fun startQuickFocus(minutes: Int) {
        val task = Task(
            title = str(R.string.quick_focus_title),
            emoji = "🎯",
            tint = 2,
            epochDay = LocalDate.now().toEpochDay(),
            minutes = minutes,
        )
        store.update { s ->
            s.copy(tasks = s.tasks + task, focus = FocusClock.start(task.id, minutes, System.currentTimeMillis()))
        }
    }

    fun pauseFocus() = store.update { s ->
        s.copy(focus = s.focus?.let { FocusClock.pause(it, System.currentTimeMillis()) })
    }

    fun resumeFocus() = store.update { s ->
        s.copy(focus = s.focus?.let { FocusClock.resume(it, System.currentTimeMillis()) })
    }

    fun extendFocus(minutes: Int = 5) = store.update { s ->
        s.copy(focus = s.focus?.let { FocusClock.extend(it, minutes) })
    }

    fun stopFocus() = store.update { FocusClock.stop(it, System.currentTimeMillis()) }

    fun finishFocus() = store.update { FocusClock.finish(it, System.currentTimeMillis()) }

    // ---- Kalender ----

    /** Liest Kalender neu ein, auch nach der Rückkehr aus den Android-Einstellungen. */
    fun refreshCalendars(): Job = viewModelScope.launch {
        val permitted = deviceCalendar.hasPermission()
        val connected = calendarSettings.connected
        val calendars = if (permitted && connected) withContext(Dispatchers.IO) { deviceCalendar.calendars() } else emptyList()
        _calendarUi.value = CalendarUi(connected, permitted, calendars, calendarSettings.hidden, calendarSettings.taskCalendars)
        _calendarVersion.value += 1
        // Das Tages-Widget zeigt dieselben Termine: Verbinden, Ausblenden und Sync ziehen dort nach.
        Widgets.updateAll(getApplication(), store.state.value)
        reconcileEventPreps()
        syncCalendarTasks()
        if (permitted && calendarChanges == null) {
            calendarChanges = viewModelScope.launch { deviceCalendar.changes().conflate().collect { refreshCalendars() } }
        }
    }

    fun connectCalendar() {
        calendarSettings.connected = true
        refreshCalendars()
    }

    fun disconnectCalendar() {
        calendarSettings.connected = false
        refreshCalendars()
    }

    fun setCalendarVisible(id: Long, visible: Boolean) {
        calendarSettings.hidden = calendarSettings.hidden.let { if (visible) it - id else it + id }
        refreshCalendars()
    }

    fun setTaskCalendar(id: Long, asTasks: Boolean) {
        calendarSettings.taskCalendars = calendarSettings.taskCalendars.let { if (asTasks) it + id else it - id }
        refreshCalendars()
    }

    /**
     * Holt Termine der Aufgaben-Kalender als Aufgaben in den Plan, siehe [CalendarTasks.sync].
     * Ohne Verbindung oder Berechtigung bleibt alles, wie es ist: Nicht lesen können heißt nicht entfallen.
     */
    private fun syncCalendarTasks(): Job = viewModelScope.launch {
        if (!calendarSettings.connected) return@launch
        val marked = calendarSettings.taskCalendars
        if (marked.isEmpty() && state.value.tasks.none { it.calendar != null }) return@launch
        val zone = ZoneId.systemDefault()
        val window = CalendarTasks.window(LocalDate.now(), zone)
        val events = withContext(Dispatchers.IO) { deviceCalendar.taskEvents(window, marked) } ?: return@launch
        if (CalendarTasks.sync(state.value, events, marked, window, zone) === state.value) return@launch
        store.update { s ->
            val next = CalendarTasks.sync(s, events, marked, window, zone)
            next.copy(focus = next.focus?.takeIf { f -> next.tasks.any { it.id == f.taskId } })
        }
    }

    /** Termine bleiben auf dem Gerät: Sie werden hier nur gelesen und nicht an die KI weitergegeben. */
    suspend fun eventsFor(day: LocalDate): List<CalendarEvent> {
        val ui = _calendarUi.value
        if (!ui.connected || !ui.permitted) return emptyList()
        return withContext(Dispatchers.IO) { deviceCalendar.events(day, ZoneId.systemDefault(), ui.hidden + ui.taskCalendars) }
    }

    // ---- Checklisten zu Terminen ----

    /**
     * Gleicht die Checklisten mit dem Kalender ab: Verschobenes zieht nach, Vergangenes wird archiviert,
     * Entfallenes landet im Liegengeblieben-Stapel. Ohne Verbindung oder Berechtigung entfällt nichts.
     */
    private fun reconcileEventPreps(): Job = viewModelScope.launch {
        val preps = state.value.eventPreps
        if (preps.isEmpty()) return@launch
        val now = System.currentTimeMillis()
        val readable = calendarSettings.connected && deviceCalendar.hasPermission()
        val seen = EventPrepLogic.window(preps, now)?.takeIf { readable }?.let { range ->
            withContext(Dispatchers.IO) { deviceCalendar.prepSnapshot(range) }
        }
        if (EventPrepLogic.reconcile(state.value.eventPreps, seen, now) == state.value.eventPreps) return@launch
        store.update { s -> s.copy(eventPreps = EventPrepLogic.reconcile(s.eventPreps, seen, now)) }
    }

    fun setPrepItems(event: CalendarEvent, items: List<Subtask>) = store.update { s ->
        s.copy(eventPreps = EventPrepLogic.withItems(s.eventPreps, event.prepKey, event.prepSeen, items))
    }

    fun copyPreviousPrep(event: CalendarEvent) = store.update { s ->
        val items = EventPrepLogic.previousItems(s.eventPreps, event.prepKey)
        if (items.isEmpty()) s else s.copy(eventPreps = EventPrepLogic.withItems(s.eventPreps, event.prepKey, event.prepSeen, items))
    }

    /** Termin entfällt, die offenen Punkte kommen als To-do auf die erste Liste. */
    fun prepToTodo(prep: EventPrep) {
        val list = state.value.lists.firstOrNull()
        store.update { s ->
            s.copy(
                tasks = s.tasks + EventPrepLogic.toTodo(prep, list?.id),
                eventPreps = s.eventPreps.filterNot { it.key == prep.key },
            )
        }
        list?.let { notify(str(R.string.notice_moved_to_list, prep.title, it.name)) }
    }

    fun dropPrep(prep: EventPrep) = store.update { s -> s.copy(eventPreps = s.eventPreps.filterNot { it.key == prep.key }) }

    // ---- Einstellungen ----

    fun saveApiKey(value: String) {
        secrets.saveApiKey(value.trim())
        _hasKey.value = true
        assistant = null
    }

    fun deleteApiKey() {
        secrets.clearApiKey()
        _hasKey.value = false
        assistant = null
        clearChat()
    }

    fun setModel(id: String) {
        prefs.edit().putString("model", id).apply()
        _model.value = id
        assistant = null
    }

    fun setBaseUrl(url: String) {
        prefs.edit().putString("base_url", url.trim()).apply()
        _baseUrl.value = url.trim()
        assistant = null
    }

    private fun assistantOrNull(): Assistant? {
        assistant?.let { return it }
        val key = secrets.apiKey() ?: return null
        val url = _baseUrl.value.takeIf { BuildConfig.DEBUG }
        return Assistant(key, _model.value, url, conversation).also { assistant = it }
    }

    fun testKey() = aiCall(str(R.string.notice_key_works)) { it.testConnection() }

    // ---- KI ----

    private fun aiCall(successNotice: String? = null, block: suspend (Assistant) -> Unit) {
        val ai = assistantOrNull()
        if (ai == null) {
            notify(str(R.string.notice_key_missing))
            return
        }
        viewModelScope.launch {
            _busy.value = true
            try {
                block(ai)
                successNotice?.let(::notify)
            } catch (e: AssistantException) {
                notify(e.message ?: str(R.string.notice_request_failed))
            } finally {
                _busy.value = false
            }
        }
    }

    fun sendChat(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || _busy.value) return
        _chat.value += ChatEntry(fromUser = true, text = trimmed)
        aiCall { ai ->
            val reply = ai.chat(trimmed, PromptText.chatContext(state.value.tasks, LocalDate.now()))
            _chat.value += ChatEntry(
                fromUser = false,
                text = reply.text,
                proposals = reply.proposals,
                toolUseIds = reply.toolUseIds,
            )
        }
    }

    fun decide(entry: ChatEntry, accept: Boolean) {
        if (accept) {
            val today = LocalDate.now()
            val firstList = state.value.lists.firstOrNull()?.id
            entry.proposals.forEach { p ->
                saveTask(
                    Task(
                        title = p.title,
                        emoji = EmojiGuess.forTitle(p.title),
                        tint = EmojiGuess.tintFor(p.title),
                        kind = p.kind,
                        listId = if (p.kind == Kind.TODO) firstList else null,
                        epochDay = Proposals.planDay(p, today),
                        daypart = p.daypart,
                        minutes = p.minutes,
                        subtasks = p.subtasks.map { Subtask(title = it) },
                    ),
                )
            }
            notify(if (entry.proposals.size == 1) str(R.string.notice_accepted_one) else str(R.string.notice_accepted, entry.proposals.size))
        }
        val titles = entry.proposals.joinToString(", ") { it.title }
        val answer = "The user ${if (accept) "accepted" else "rejected"} these proposals: $titles"
        entry.toolUseIds.forEach { conversation.recordDecision(it, answer) }
        _chat.value = _chat.value.map { if (it.id == entry.id) it.copy(decision = accept) else it }
    }

    fun clearChat() {
        conversation.reset()
        _chat.value = emptyList()
    }

    /** Zerlegt eine Aufgabe in Schritte. Das Ergebnis übernimmt erst der Nutzer im Formular. */
    fun breakDown(title: String, targetMinutes: Int?, onResult: (List<SuggestedItem>) -> Unit) = aiCall { ai ->
        val items = ai.suggestItems(PromptText.breakDownInstruction(title, targetMinutes))
        onResult(if (targetMinutes == null) items else Proposals.fitToDuration(items, targetMinutes))
    }

    /** Schlägt passende Einträge für eine Liste vor. */
    fun suggestForList(listName: String, existing: List<String>, onResult: (List<SuggestedItem>) -> Unit) = aiCall { ai ->
        val known = existing.joinToString(", ").ifEmpty { "none yet" }
        onResult(ai.suggestItems("Suggest more tasks for the list \"$listName\". Already on it: $known."))
    }
}
