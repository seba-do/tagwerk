package me.ttdrp.tagwerk.sound

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import me.ttdrp.tagwerk.MainActivity
import me.ttdrp.tagwerk.R
import me.ttdrp.tagwerk.alarm.FocusAlarmScheduler
import me.ttdrp.tagwerk.alarm.TaskReminderScheduler
import me.ttdrp.tagwerk.data.Store
import me.ttdrp.tagwerk.model.AppState
import me.ttdrp.tagwerk.model.FocusSound

/**
 * Spielt den Focus-Sound auch bei gesperrtem Bildschirm. Hört selbst auf den Speicher und hört auf,
 * sobald der Focus endet oder pausiert, egal ob aus der App, dem Widget oder der Meldung.
 */
class FocusSoundService : Service() {
    private var player: NoisePlayer? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            Store.shared(this@FocusSoundService).state.collect { if (!shouldPlay(it)) stopSelf() }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            FocusSoundPrefs.set(this, null)
            stopSelf()
            return START_NOT_STICKY
        }
        val sound = intent?.getStringExtra(EXTRA_SOUND)?.let { name -> FocusSound.entries.firstOrNull { it.name == name } }
        if (sound == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, notification(sound), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        if (player?.sound != sound) {
            player?.release()
            player = NoisePlayer(sound)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        player?.release()
        player = null
        super.onDestroy()
    }

    private fun notification(sound: FocusSound): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.channel_focus_sound), NotificationManager.IMPORTANCE_LOW).apply {
                description = getString(R.string.channel_focus_sound_description)
                setShowBadge(false)
            },
        )
        val open = Intent(this, MainActivity::class.java)
            .putExtra(FocusAlarmScheduler.EXTRA_OPEN_FOCUS, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val stop = PendingIntent.getService(this, 0, Intent(this, FocusSoundService::class.java).setAction(ACTION_STOP), FLAGS)
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(TaskReminderScheduler.NOTIFICATION_COLOR)
            .setContentTitle(getString(R.string.sound_playing, label(this, sound)))
            .setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 2, open, FLAGS))
            .addAction(Notification.Action.Builder(null, getString(R.string.action_stop_sound), stop).build())
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "focus_sound"
        private const val NOTIFICATION_ID = 3
        private const val EXTRA_SOUND = "sound"
        private const val ACTION_STOP = "me.ttdrp.tagwerk.STOP_SOUND"
        private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

        fun shouldPlay(state: AppState): Boolean = state.focus != null && state.focus.pausedAtMs == null

        /** Startet, wechselt oder beendet die Wiedergabe passend zum Timer und zur Auswahl. */
        fun sync(context: Context, state: AppState, sound: FocusSound?) {
            val intent = Intent(context, FocusSoundService::class.java)
            if (sound == null || !shouldPlay(state)) {
                context.stopService(intent)
                return
            }
            // Aus dem Hintergrund darf kein Vordergrunddienst starten; dann bleibt es eben still.
            runCatching { context.startForegroundService(intent.putExtra(EXTRA_SOUND, sound.name)) }
                .onFailure { Log.w("FocusSound", "could not start", it) }
        }

        fun label(context: Context, sound: FocusSound?): String = context.getString(
            when (sound) {
                null -> R.string.sound_none
                FocusSound.BROWN -> R.string.sound_brown
                FocusSound.PINK -> R.string.sound_pink
                FocusSound.RAIN -> R.string.sound_rain
            },
        )
    }
}

/** Die Auswahl gilt über Sitzungen hinweg, bis man sie ändert. */
object FocusSoundPrefs {
    private const val KEY = "focus_sound"

    fun get(context: Context): FocusSound? = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        .getString(KEY, null)?.let { name -> FocusSound.entries.firstOrNull { it.name == name } }

    fun set(context: Context, sound: FocusSound?) {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putString(KEY, sound?.name).apply()
        listeners.forEach { it(sound) }
    }

    /** Damit die offene App merkt, wenn "Stopp" in der Meldung gedrückt wurde. */
    val listeners = mutableListOf<(FocusSound?) -> Unit>()
}
