package me.ttdrp.tagwerk.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.StrikethroughSpan
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import me.ttdrp.tagwerk.R
import me.ttdrp.tagwerk.model.EmojiGuess
import me.ttdrp.tagwerk.model.FocusClock
import me.ttdrp.tagwerk.model.FocusSession
import me.ttdrp.tagwerk.model.Subtask
import me.ttdrp.tagwerk.model.Task
import me.ttdrp.tagwerk.model.TodayWidget
import me.ttdrp.tagwerk.model.shownEmoji
import me.ttdrp.tagwerk.ui.formatClock
import me.ttdrp.tagwerk.ui.formatMinutes
import me.ttdrp.tagwerk.ui.tintColor
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/** Baut das Fokus-Widget aus dem aktuellen Zustand, klein und breit. */
object TodayWidgetRenderer {
    private const val NOTHING_LEFT_EMOJI = "🌿"
    private const val NOTHING_LEFT_TINT = 2
    private const val TITLE_SIZE_SP = 18f
    private const val TITLE_MAX_WIDTH_DP = 160f
    private const val RING_SIZE_DP = 84f
    private const val RING_STROKE_DP = 10f

    private val VISIBLE_BY_DEFAULT = listOf(R.id.widget_circle, R.id.widget_start)
    private val HIDDEN_BY_DEFAULT = listOf(
        R.id.widget_circle_running,
        R.id.widget_ring,
        R.id.widget_title,
        R.id.widget_title_image,
        R.id.widget_running_title,
        R.id.widget_timer,
        R.id.widget_timer_paused,
        R.id.widget_controls,
    )

    private class StepRow(val root: Int, val circle: Int, val emoji: Int, val title: Int, val check: Int)

    private val STEP_ROWS = listOf(
        StepRow(R.id.widget_step1, R.id.widget_step1_circle, R.id.widget_step1_emoji, R.id.widget_step1_title, R.id.widget_step1_check),
        StepRow(R.id.widget_step2, R.id.widget_step2_circle, R.id.widget_step2_emoji, R.id.widget_step2_title, R.id.widget_step2_check),
        StepRow(R.id.widget_step3, R.id.widget_step3_circle, R.id.widget_step3_emoji, R.id.widget_step3_title, R.id.widget_step3_check),
    )

    fun update(context: Context, manager: AppWidgetManager, small: IntArray, wide: IntArray, current: TodayWidget.Current?) {
        fun render(id: Int, defaultWide: Boolean) = manager.updateAppWidget(
            id,
            Widgets.responsive(
                manager,
                id,
                defaultWide,
                small = { build(context, R.layout.widget_today_small, current, wide = false) },
                wide = { build(context, R.layout.widget_today_wide, current, wide = true) },
            ),
        )
        small.forEach { render(it, defaultWide = false) }
        wide.forEach { render(it, defaultWide = true) }
    }

    private fun build(context: Context, layout: Int, current: TodayWidget.Current?, wide: Boolean): RemoteViews {
        val views = RemoteViews(context.packageName, layout)
        views.setOnClickPendingIntent(R.id.widget_root, if (current?.running == true) WidgetIntents.openFocus(context) else WidgetIntents.openApp(context))
        resetVisibility(views)
        if (current == null) {
            showNothingLeft(context, views, wide)
        } else {
            showTask(context, views, current)
            if (wide) showSteps(context, views, current.task)
        }
        return views
    }

    /**
     * Der Launcher verwendet die Views des letzten Aufbaus weiter, solange das Layout gleich bleibt. Ohne diesen
     * Grundzustand bliebe Altes stehen, etwa der laufende Countdown nach dem Pausieren.
     */
    private fun resetVisibility(views: RemoteViews) {
        VISIBLE_BY_DEFAULT.forEach { views.setViewVisibility(it, View.VISIBLE) }
        HIDDEN_BY_DEFAULT.forEach { views.setViewVisibility(it, View.GONE) }
    }

    private fun showNothingLeft(context: Context, views: RemoteViews, wide: Boolean) {
        views.setInt(R.id.widget_circle, "setColorFilter", tintColor(NOTHING_LEFT_TINT).toArgb())
        views.setTextViewText(R.id.widget_emoji, NOTHING_LEFT_EMOJI)
        views.setViewVisibility(R.id.widget_meta, View.GONE)
        showTitle(context, views, context.getString(R.string.widget_all_done))
        views.setViewVisibility(R.id.widget_start, View.GONE)
        if (wide) views.setViewVisibility(R.id.widget_steps, View.GONE)
    }

    private fun showTask(context: Context, views: RemoteViews, current: TodayWidget.Current) {
        val task = current.task
        val color = Widgets.taskColor(task)
        views.setTextViewText(R.id.widget_emoji, task.emoji)
        val session = current.focus
        if (session == null) {
            views.setInt(R.id.widget_circle, "setColorFilter", color)
            views.setViewVisibility(R.id.widget_meta, View.VISIBLE)
            views.setTextViewText(R.id.widget_meta, meta(task))
            showTitle(context, views, task.title)
            views.setTextViewText(R.id.widget_start, context.getString(R.string.widget_start))
            views.setOnClickPendingIntent(R.id.widget_start, WidgetIntents.startFocus(context, task.id))
        } else {
            views.setInt(R.id.widget_circle_running, "setColorFilter", color)
            showTimer(context, views, task, session)
        }
    }

    private fun showTimer(context: Context, views: RemoteViews, task: Task, session: FocusSession) {
        val now = System.currentTimeMillis()
        val paused = session.pausedAtMs != null
        views.setViewVisibility(R.id.widget_circle, View.GONE)
        views.setViewVisibility(R.id.widget_circle_running, View.VISIBLE)
        views.setViewVisibility(R.id.widget_ring, View.VISIBLE)
        views.setImageViewBitmap(R.id.widget_ring, ringBitmap(context, FocusClock.progress(session, task.subtasks, now)))
        views.setViewVisibility(R.id.widget_title_image, View.GONE)
        views.setViewVisibility(R.id.widget_start, View.GONE)
        views.setViewVisibility(R.id.widget_meta, View.GONE)
        views.setViewVisibility(R.id.widget_running_title, View.VISIBLE)
        views.setTextViewText(R.id.widget_running_title, task.title)
        val remaining = FocusClock.remainingMs(session, task.subtasks, now)
        if (paused || FocusClock.isWaiting(session, task.subtasks, now)) {
            // Ein angehaltener Chronometer liefe beim nächsten Neuaufbau im Launcher von selbst weg.
            views.setViewVisibility(R.id.widget_timer_paused, View.VISIBLE)
            views.setTextViewText(R.id.widget_timer_paused, FocusClock.format(remaining))
        } else {
            // Der Launcher zählt selbst, das Widget braucht für die Sekunden keine Updates.
            views.setViewVisibility(R.id.widget_timer, View.VISIBLE)
            views.setChronometer(R.id.widget_timer, SystemClock.elapsedRealtime() + remaining, if (remaining < 0) "+%s" else null, true)
            views.setChronometerCountDown(R.id.widget_timer, remaining >= 0)
        }
        views.setViewVisibility(R.id.widget_controls, View.VISIBLE)
        views.setImageViewResource(R.id.widget_pause, if (paused) R.drawable.widget_play else R.drawable.widget_pause)
        views.setContentDescription(R.id.widget_pause, context.getString(if (paused) R.string.action_resume else R.string.action_pause))
        views.setOnClickPendingIntent(R.id.widget_extend, WidgetIntents.action(context, WidgetActions.ACTION_EXTEND))
        views.setOnClickPendingIntent(R.id.widget_pause, WidgetIntents.action(context, WidgetActions.ACTION_TOGGLE_PAUSE))
        views.setOnClickPendingIntent(R.id.widget_finish, WidgetIntents.action(context, WidgetActions.ACTION_FINISH))
    }

    private fun ringBitmap(context: Context, progress: Float): Bitmap {
        val density = context.resources.displayMetrics.density
        val size = (RING_SIZE_DP * density).toInt()
        val stroke = RING_STROKE_DP * density
        val inset = stroke / 2
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
        }
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val center = size / 2f
        val radius = center - inset
        paint.color = context.getColor(R.color.widget_outline)
        canvas.drawCircle(center, center, radius, paint)
        paint.color = context.getColor(R.color.widget_accent)
        canvas.drawArc(RectF(inset, inset, size - inset, size - inset), -90f, 360f * progress, false, paint)
        paint.style = Paint.Style.FILL
        val angle = progress * 2f * PI.toFloat() - PI.toFloat() / 2f
        canvas.drawCircle(center + radius * cos(angle), center + radius * sin(angle), stroke / 2, paint)
        return bitmap
    }

    /** Widgets dürfen keine eigenen Schriften laden, deshalb kommt der Titel in Lora als Bild. */
    private fun showTitle(context: Context, views: RemoteViews, title: String) {
        views.setViewVisibility(R.id.widget_title, View.GONE)
        views.setViewVisibility(R.id.widget_title_image, View.VISIBLE)
        views.setImageViewBitmap(R.id.widget_title_image, titleBitmap(context, title))
        views.setContentDescription(R.id.widget_title_image, title)
    }

    private fun titleBitmap(context: Context, title: String): Bitmap {
        val metrics = context.resources.displayMetrics
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = context.resources.getFont(R.font.lora_regular)
            color = context.getColor(R.color.widget_on_surface)
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TITLE_SIZE_SP, metrics)
        }
        val shown = TextUtils.ellipsize(title, paint, TITLE_MAX_WIDTH_DP * metrics.density, TextUtils.TruncateAt.END).toString()
        val font = paint.fontMetrics
        val bitmap = Bitmap.createBitmap(
            ceil(paint.measureText(shown)).toInt().coerceAtLeast(1),
            ceil(font.descent - font.ascent).toInt(),
            Bitmap.Config.ARGB_8888,
        )
        Canvas(bitmap).drawText(shown, 0f, -font.ascent, paint)
        return bitmap
    }

    private fun meta(task: Task): String =
        listOfNotNull(task.startMinute?.let(::formatClock) ?: task.daypart.label, task.durationMinutes?.let(::formatMinutes))
            .joinToString(" · ")

    private fun showSteps(context: Context, views: RemoteViews, task: Task) {
        views.setViewVisibility(R.id.widget_steps, View.VISIBLE)
        val steps = TodayWidget.visibleSteps(task.subtasks)
        STEP_ROWS.forEachIndexed { index, row ->
            val step = steps.getOrNull(index)
            views.setViewVisibility(row.root, if (step == null) View.GONE else View.VISIBLE)
            if (step != null) showStep(context, views, row, task.id, step)
        }
        views.setOnClickPendingIntent(R.id.widget_add_step, WidgetIntents.openTask(context, task.id))
    }

    private fun showStep(context: Context, views: RemoteViews, row: StepRow, taskId: String, step: Subtask) {
        views.setInt(row.circle, "setColorFilter", step.color?.let { it or 0xFF000000.toInt() } ?: tintColor(EmojiGuess.tintFor(step.title)).toArgb())
        views.setTextViewText(row.emoji, step.shownEmoji)
        views.setTextViewText(row.title, if (step.done) struckThrough(step.title) else step.title)
        Widgets.textColor(context, views, row.title, if (step.done) R.color.widget_on_surface_variant else R.color.widget_on_surface)
        views.setImageViewResource(row.check, if (step.done) R.drawable.widget_check_done else R.drawable.widget_check_open)
        views.setOnClickPendingIntent(row.check, WidgetIntents.toggleStep(context, taskId, step.id))
    }

    private fun struckThrough(text: String) = SpannableString(text).apply {
        setSpan(StrikethroughSpan(), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}
