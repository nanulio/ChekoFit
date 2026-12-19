package com.chekofit.app

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.provider.Settings

data class RestState(
    val remaining: Int,
    val running: Boolean,
    val paused: Boolean,
    val finished: Boolean,
    val duration: Int
)

class RestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        RestTimer.tick(context)
    }
}

object RestTimer {
    private const val CHANNEL = "workout_rest"
    private const val ID = 640
    private const val RUNNING = 1
    private const val PAUSED = 2
    private const val FINISHED = 3

    private fun prefs(c: Context) = c.getSharedPreferences(CHANNEL, Context.MODE_PRIVATE)
    private fun boot(c: Context) = Settings.Global.getInt(c.contentResolver, Settings.Global.BOOT_COUNT, -1)
    private fun alarm(c: Context) = PendingIntent.getBroadcast(c, ID, Intent(c, RestReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    // Elapsed time includes deep sleep. Wall time is only used if the phone rebooted.
    private fun left(c: Context, p: SharedPreferences): Long {
        val ms = when (p.getInt("mode", 0)) {
            RUNNING -> if (p.getInt("boot", -1) == boot(c)) {
                p.getLong("end", 0) - SystemClock.elapsedRealtime()
            } else p.getLong("wall", 0) - System.currentTimeMillis()
            PAUSED -> p.getLong("left", 0)
            FINISHED -> 0L
            else -> p.getInt("duration", 90) * 1000L
        }
        return ms.coerceIn(0L, p.getInt("duration", 90) * 1000L)
    }

    @Synchronized fun state(context: Context): RestState {
        val p = prefs(context)
        val mode = p.getInt("mode", 0)
        val seconds = ((left(context, p) + 999) / 1000).toInt()
        return RestState(seconds, mode == RUNNING && seconds > 0, mode == PAUSED,
            mode == FINISHED || (mode == RUNNING && seconds == 0), p.getInt("duration", 90))
    }

    @Synchronized fun start(context: Context, seconds: Int) {
        require(seconds in 1..86400)
        runTimer(context, seconds, seconds * 1000L)
    }

    private fun runTimer(c: Context, duration: Int, ms: Long) {
        val end = SystemClock.elapsedRealtime() + ms
        val manager = c.getSystemService(AlarmManager::class.java)!!
        val intent = alarm(c)
        c.getSystemService(NotificationManager::class.java)!!.cancel(ID)
        prefs(c).edit().putInt("duration", duration).putInt("mode", RUNNING)
            .putLong("end", end).putLong("wall", System.currentTimeMillis() + ms)
            .putInt("boot", boot(c)).apply()
        if (Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()) {
            try {
                manager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, end, intent)
                return
            } catch (_: SecurityException) {
                // Access may have changed between the check and the scheduling call.
            }
        }
        manager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, end, intent)
    }

    @Synchronized fun pause(context: Context) {
        val p = prefs(context)
        if (p.getInt("mode", 0) != RUNNING) return
        val ms = left(context, p)
        if (ms == 0L) return tick(context)
        p.edit().putInt("mode", PAUSED).putLong("left", ms).apply()
        context.getSystemService(AlarmManager::class.java)!!.cancel(alarm(context))
    }

    @Synchronized fun resume(context: Context) {
        val p = prefs(context)
        if (p.getInt("mode", 0) == PAUSED) runTimer(context, p.getInt("duration", 90), left(context, p))
    }

    @Synchronized fun reset(context: Context) {
        prefs(context).edit().putInt("mode", 0).apply()
        context.getSystemService(AlarmManager::class.java)!!.cancel(alarm(context))
        context.getSystemService(NotificationManager::class.java)!!.cancel(ID)
    }

    @Synchronized fun tick(context: Context) {
        val p = prefs(context)
        if (p.getInt("mode", 0) != RUNNING || left(context, p) > 0) return
        p.edit().putInt("mode", FINISHED).apply()
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(NotificationManager::class.java)!!
        val channel = NotificationChannel(CHANNEL, "Отдых между подходами", NotificationManager.IMPORTANCE_HIGH).apply {
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 300, 180, 300)
            setSound(Settings.System.DEFAULT_NOTIFICATION_URI, AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
        }
        manager.createNotificationChannel(channel)
        val open = PendingIntent.getActivity(context, ID, Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.notify(ID, Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.weight).setContentTitle("Отдых окончен")
            .setContentText("Время следующего подхода").setContentIntent(open)
            .setCategory(Notification.CATEGORY_ALARM).setAutoCancel(true).build())
    }
}
