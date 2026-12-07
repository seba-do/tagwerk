package me.ttdrp.tagwerk.alarm

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import me.ttdrp.tagwerk.MainActivity
import me.ttdrp.tagwerk.R
import me.ttdrp.tagwerk.model.AppState
import me.ttdrp.tagwerk.model.CarryOver
import me.ttdrp.tagwerk.model.WrapUp
import me.ttdrp.tagwerk.model.WrapUpSettings
import java.time.LocalDate
import java.time.ZoneId

/**
 * Die abendliche Meldung zum Tagesabschluss. Exakter Alarm: Ein ungenauer Alarm darf ab Android 12
 * bis zu einer Stunde später kommen, in Doze noch später, und kippt damit leicht in den nächsten Tag.
 */
class WrapUpScheduler(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun settings() = WrapUpSettings(
        reminder = prefs.getBoolean(KEY_REMINDER, true),
        minuteOfDay = prefs.getInt(KEY_MINUTE, WrapUpSettings().minuteOfDay),
        autoCarry = prefs.getBoolean(KEY_AUTO_CARRY, false),
    )

    fun saveSettings(value: WrapUpSettings) {
        prefs.edit()
            .putBoolean(KEY_REMINDER, value.reminder)
            .putInt(KEY_MINUTE, value.minuteOfDay)
            .putBoolean(KEY_AUTO_CARRY, value.autoCarry)
            .apply()
    }

    fun scheduleNext(nowMs: Long) {
        val pending = alarmIntent()
        val next = WrapUp.nextAtMs(settings(), ZoneId.systemDefault(), nowMs)
        when {
            next == null -> alarms.cancel(pending)
            canScheduleExact() -> alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pending)
            // Exakte Alarme können in den Systemeinstellungen entzogen sein: lieber ungenau als gar nicht.
            else -> alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pending)
        }
    }

    private fun canScheduleExact() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    /** Zeigt die Meldung jeden Abend, solange sie in den Einstellungen an ist. */
    fun show(state: AppState, today: LocalDate) {
        if (!settings().reminder) return
        val summary = CarryOver.summary(state.tasks, today)
        val open = summary.openCount
        val done = summary.doneCount
        val text = when (WrapUp.nudge(state, today)) {
            WrapUp.Nudge.SORT_OPEN -> context.getString(R.string.wrapup_notification_text, done, open)
            // Serien brauchen keinen neuen Platz, also nicht "Wohin damit?" fragen.
            WrapUp.Nudge.ROUTINES_OPEN -> context.getString(R.string.wrapup_notification_text_routines, done, open)
            WrapUp.Nudge.ALL_DONE -> context.getString(R.string.wrapup_notification_text_done, done)
        }
        notifications.createNotificationChannel(channel())
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(TaskReminderScheduler.NOTIFICATION_COLOR)
            .setContentTitle(context.getString(R.string.wrapup_notification_title))
            .setContentText(text)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openIntent())
            .build()
        notifications.notify(NOTIFICATION_ID, notification)
    }

    fun dismiss() = notifications.cancel(NOTIFICATION_ID)

    private fun openIntent() = PendingIntent.getActivity(
        context,
        REQUEST_OPEN,
        Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_OPEN_WRAP_UP, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PENDING_FLAGS,
    )

    private fun alarmIntent() = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, WrapUpReceiver::class.java),
        PENDING_FLAGS,
    )

    private fun channel() = NotificationChannel(CHANNEL_ID, context.getString(R.string.channel_wrapup), NotificationManager.IMPORTANCE_DEFAULT).apply {
        description = context.getString(R.string.channel_wrapup_description)
    }

    companion object {
        const val EXTRA_OPEN_WRAP_UP = "me.ttdrp.tagwerk.OPEN_WRAP_UP"
        private const val CHANNEL_ID = "wrap_up"
        private const val NOTIFICATION_ID = 3
        private const val REQUEST_OPEN = 3
        private const val KEY_REMINDER = "wrapup_reminder"
        private const val KEY_MINUTE = "wrapup_minute"
        private const val KEY_AUTO_CARRY = "wrapup_auto_carry"
        private const val PENDING_FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    }
}
