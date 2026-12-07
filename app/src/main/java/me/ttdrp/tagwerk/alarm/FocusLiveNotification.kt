package me.ttdrp.tagwerk.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.annotation.RequiresApi
import me.ttdrp.tagwerk.MainActivity
import me.ttdrp.tagwerk.R
import me.ttdrp.tagwerk.model.AppState
import me.ttdrp.tagwerk.model.FocusClock
import me.ttdrp.tagwerk.model.FocusLive

/**
 * Ab Android 16: Der laufende Focus als Live Update mit Chip in der Statusleiste, Countdown und einem
 * Fortschrittsbalken mit einem Segment pro Step. Darunter bleibt es bei den Alarmen an den Step-Grenzen.
 * Der Countdown läuft im System; der Balken springt bei jeder Änderung und an jeder Step-Grenze weiter.
 */
class FocusLiveNotification(private val context: Context) {
    private val notifications = context.getSystemService(NotificationManager::class.java)

    fun update(state: AppState, nowMs: Long) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return
        val session = state.focus
        val task = state.tasks.firstOrNull { it.id == session?.taskId }
        if (session == null || task == null) {
            notifications.cancel(NOTIFICATION_ID)
            return
        }
        notifications.createNotificationChannel(channel())
        notifications.notify(NOTIFICATION_ID, build(state, nowMs) ?: return)
    }

    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    private fun build(state: AppState, nowMs: Long): Notification? {
        val session = state.focus ?: return null
        val task = state.tasks.firstOrNull { it.id == session.taskId } ?: return null
        val remaining = FocusClock.remainingMs(session, task.subtasks, nowMs)
        val paused = session.pausedAtMs != null
        val elapsed = FocusClock.elapsedMs(session, nowMs)
        val timed = task.subtasks.filter { it.minutes != null }
        val stage = FocusClock.currentStage(task.subtasks, elapsed, session.stepsFromMs)
        val text = when {
            paused -> context.getString(R.string.focus_paused)
            remaining < 0 -> context.getString(R.string.live_overtime)
            stage != null -> {
                val sub = task.subtasks[stage.index]
                context.getString(R.string.live_step, timed.indexOf(sub) + 1, timed.size, sub.title)
            }
            else -> context.getString(R.string.live_running)
        }
        val track = FocusLive.track(session, task.subtasks, nowMs)
        val style = Notification.ProgressStyle()
            .setStyledByProgress(true)
            .setProgress(track.progress)
        track.segments.forEach { style.addProgressSegment(Notification.ProgressStyle.Segment(it)) }
        track.points.forEach { style.addProgressPoint(Notification.ProgressStyle.Point(it)) }

        val open = Intent(context, MainActivity::class.java)
            .putExtra(FocusAlarmScheduler.EXTRA_OPEN_FOCUS, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val endMs = nowMs + remaining
        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(TaskReminderScheduler.NOTIFICATION_COLOR)
            .setContentTitle("${task.emoji} ${task.title}")
            .setContentText(text)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setStyle(style)
            .setContentIntent(PendingIntent.getActivity(context, 1, open, PENDING_FLAGS))
            // setRequestPromotedOngoing() gibt es erst ab SDK 36.1, das Extra wirkt schon unter 36.0.
            .addExtras(android.os.Bundle().apply { putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true) })
        if (paused || FocusClock.isWaiting(session, task.subtasks, nowMs)) {
            builder.setShowWhen(false).setShortCriticalText(FocusClock.format(remaining))
        } else {
            builder.setWhen(endMs).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(remaining > 0)
        }
        return builder.build()
    }

    /** Leise: Der Ton gehört zu den Alarmen an den Step-Grenzen. Nicht IMPORTANCE_MIN, sonst keine Hervorhebung. */
    private fun channel() = NotificationChannel(CHANNEL_ID, context.getString(R.string.channel_focus_live), NotificationManager.IMPORTANCE_DEFAULT).apply {
        description = context.getString(R.string.channel_focus_live_description)
        setSound(null, null)
        enableVibration(false)
        setShowBadge(false)
    }

    companion object {
        private const val CHANNEL_ID = "focus_live"
        private const val NOTIFICATION_ID = 2
        private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
        private const val PENDING_FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    }
}
