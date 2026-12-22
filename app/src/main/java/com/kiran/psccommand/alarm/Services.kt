package com.kiran.psccommand.alarm

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.media.*
import android.net.Uri
import android.os.*
import androidx.core.app.ServiceCompat
import com.kiran.psccommand.MainActivity
import com.kiran.psccommand.R
import com.kiran.psccommand.data.*
import kotlinx.coroutines.*

private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

private fun channel(c: Context, id: String, name: String, importance: Int) =
    c.getSystemService(NotificationManager::class.java).createNotificationChannel(
        NotificationChannel(id, name, importance).apply { setSound(null, null); enableVibration(false) },
    )

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Scheduler.delivered(c, i.getLongExtra(EXTRA_AT, 0))
        runCatching { c.startForegroundService(Intent(c, AlarmService::class.java).putExtras(i)) }
        val result = goAsync()
        background.launch {
            try { Sessions.sweep(c); Scheduler.arm(c) } finally { result.finish() }
        }
    }
}

/** Reboot, app update, clock or time zone change, or exact alarm permission granted. */
class SystemReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val result = goAsync()
        background.launch {
            try { Repo.get(c).seed(); Sessions.sweep(c); Scheduler.arm(c) } finally { result.finish() }
        }
    }
}

/** Rings until the person answers, or for ten minutes, after which the alarm is logged as missed. */
class AlarmService : Service() {
    private var player: MediaPlayer? = null
    private var ringing: Intent? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable { end("Missed") }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        when (i?.action) {
            null -> if (i != null) ring(i) else stopSelf()
            SNOOZE -> snooze()
            START -> {
                background.launch { Sessions.start(applicationContext) }
                end("Started")
            }
            else -> end("Stopped")
        }
        return START_NOT_STICKY
    }

    private fun log(outcome: String) {
        val i = ringing ?: return
        val title = alarmTitle(i.getStringExtra(EXTRA_TYPE).orEmpty(), i.getStringExtra(EXTRA_SUBJECT))
        val dao = Repo.get(this).dao
        val at = i.getLongExtra(EXTRA_AT, System.currentTimeMillis())
        background.launch { dao.save(AlarmLogRow(at = at, title = title, outcome = outcome)) }
    }

    private fun ring(i: Intent) {
        if (ringing != null) log("Missed")
        ringing = i
        val type = i.getStringExtra(EXTRA_TYPE).orEmpty()
        val title = alarmTitle(type, i.getStringExtra(EXTRA_SUBJECT))
        channel(this, "alarm", "Study alarms", NotificationManager.IMPORTANCE_HIGH)
        val screen = PendingIntent.getActivity(
            this, 1, Intent(this, AlarmActivity::class.java).putExtras(i)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), FLAGS,
        )
        val stop = PendingIntent.getService(this, 2, Intent(this, AlarmService::class.java).setAction(STOP), FLAGS)
        val notification = Notification.Builder(this, "alarm")
            .setSmallIcon(R.drawable.ic_notify).setContentTitle(title).setContentText("Tap to respond")
            .setCategory(Notification.CATEGORY_ALARM).setOngoing(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(screen).setFullScreenIntent(screen, true)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build()).build()
        ServiceCompat.startForeground(
            this, 1, notification,
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0,
        )
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "psc:alarm").apply { acquire(11 * 60_000L) }
        handler.removeCallbacks(timeout)
        handler.postDelayed(timeout, 10 * 60_000L)

        val prefs = runBlocking { Repo.get(this@AlarmService).prefs.get() }
        val (chosen, builtIn) = when (type) {
            "WAKE" -> prefs.soundWake to R.raw.wake_up
            "BREAK", "FINISH", TIMER_BREAK -> prefs.soundBreak to R.raw.break_start
            "RESUME", TIMER_WORK -> prefs.soundResume to R.raw.break_end
            else -> prefs.soundStudy to R.raw.study_start
        }
        val own = Uri.parse("android.resource://$packageName/$builtIn")
        player?.release()
        player = (if (chosen.isNotEmpty()) play(Uri.parse(chosen), prefs.volume) else null) ?: play(own, prefs.volume)
        val vibrator = getSystemService(Vibrator::class.java)
        vibrator.cancel()
        if (prefs.vibrate) {
            @Suppress("DEPRECATION")
            vibrator.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0, 700, 500), 0),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
            )
        }
    }

    private fun play(uri: Uri, volume: Int): MediaPlayer? {
        val p = MediaPlayer()
        return runCatching {
            p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            p.setDataSource(this, uri)
            p.isLooping = true
            p.setVolume(volume / 100f, volume / 100f)
            p.prepare()
            p.start()
            p
        }.onFailure { p.release() }.getOrNull()
    }

    private fun snooze() {
        val i = ringing ?: return end("Stopped")
        val used = i.getIntExtra(EXTRA_SNOOZES, 0)
        val prefs = runBlocking { Repo.get(this@AlarmService).prefs.get() }
        // Past the limit the alarm keeps ringing.
        if (used >= prefs.snoozeLimit) return
        Scheduler.snooze(this, prefs.snoozeMinutes, i.getStringExtra(EXTRA_TYPE).orEmpty(), i.getStringExtra(EXTRA_SUBJECT), used + 1)
        end("Snoozed")
    }

    private fun end(outcome: String) {
        log(outcome)
        ringing = null
        sendBroadcast(Intent(DONE).setPackage(packageName))
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(timeout)
        player?.release()
        getSystemService(Vibrator::class.java).cancel()
        wakeLock?.takeIf { it.isHeld }?.release()
    }

    companion object {
        const val STOP = "stop"
        const val SNOOZE = "snooze"
        const val START = "start"
        const val DONE = "com.kiran.psccommand.ALARM_DONE"
    }
}

/** Keeps a notification up while a session runs, with optional soft background noise. */
class TimerService : Service() {
    private var noise: Job? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        channel(this, "timer", "Study timer", NotificationManager.IMPORTANCE_LOW)
        val prefs = runBlocking { Repo.get(this@TimerService).prefs.get() }
        val a = prefs.active
        val open = PendingIntent.getActivity(this, 3, Intent(this, MainActivity::class.java), FLAGS)
        val builder = Notification.Builder(this, "timer").setSmallIcon(R.drawable.ic_notify)
            .setContentIntent(open).setOngoing(true)
            .setContentTitle(a?.subject ?: "Study timer")
            .setContentText(if (a?.pausedAt != null) "Paused" else "Session running")
        if (a != null && a.pausedAt == null) {
            builder.setWhen(if (a.free) a.start else a.end).setUsesChronometer(true).setShowWhen(true)
            if (!a.free) builder.setChronometerCountDown(true)
        }
        ServiceCompat.startForeground(
            this, 2, builder.build(),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0,
        )
        if (a == null) stopSelf()
        noise?.cancel()
        noise = if (a != null && a.pausedAt == null && prefs.ambient) background.launch { brownNoise() } else null
        return START_STICKY
    }

    private suspend fun brownNoise() = coroutineScope {
        val rate = 22050
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(rate).build()
        val buffer = ShortArray(2048)
        var last = 0.0
        try {
            track.play()
            while (isActive) {
                for (k in buffer.indices) {
                    last = (last + (Math.random() * 2 - 1) * 0.02) / 1.02
                    buffer[k] = (last * 9000).toInt().coerceIn(-32768, 32767).toShort()
                }
                track.write(buffer, 0, buffer.size)
                yield()
            }
        } finally {
            track.release()
        }
    }

    override fun onDestroy() { noise?.cancel() }

    companion object {
        /** Android may refuse a service start from the background; the session is saved regardless. */
        fun start(c: Context) { runCatching { c.startForegroundService(Intent(c, TimerService::class.java)) } }
        fun stop(c: Context) { c.stopService(Intent(c, TimerService::class.java)) }
    }
}
