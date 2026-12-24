package app.jections.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.jections.MainActivity
import app.jections.R
import app.jections.JectionsApp
import app.jections.container
import app.jections.data.ReminderSettings
import app.jections.data.SettingsRepository
import app.jections.data.ShotRepository
import app.jections.domain.NextShot
import app.jections.domain.ShotSchedule
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * The only notification this app posts: a reminder [ReminderSettings.leadTimeMinutes] before the
 * next shot. Uses AlarmManager because WorkManager cannot fire at a precise time under Doze.
 * Exact alarms are used when the user has allowed them; otherwise an inexact
 * allow-while-idle alarm (usually within minutes) is used and the settings screen says so.
 */
class ReminderScheduler(
    private val context: Context,
    private val shots: ShotRepository,
    private val settings: SettingsRepository,
) {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    fun canScheduleExact(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    suspend fun nextShot(nowMs: Long = System.currentTimeMillis()): NextShot? {
        val planned = shots.earliestPlanned()
        return ShotSchedule.next(
            lastTakenAtMs = shots.latestTaken()?.occurredAtEpochMs,
            earliestPlanned = planned?.let { it.id to it.occurredAtEpochMs },
            daysBetweenShots = settings.current().daysBetweenShots,
            nowMs = nowMs,
            zone = ZoneId.systemDefault(),
        )
    }

    /** Epoch ms of the next reminder, or null when disabled or nothing is due in the future. */
    suspend fun nextReminderAt(nowMs: Long = System.currentTimeMillis()): Long? {
        val r = settings.currentReminder()
        if (!r.enabled) return null
        val next = nextShot(nowMs) ?: return null
        val at = next.dueAtEpochMs - r.leadTimeMinutes * 60_000L
        return at.takeIf { it > nowMs }
    }

    suspend fun reschedule() {
        val pi = pendingIntent()
        alarms.cancel(pi)
        val at = nextReminderAt() ?: return
        if (canScheduleExact()) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } catch (_: SecurityException) {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun pendingIntent(): PendingIntent = PendingIntent.getBroadcast(
        context, 1, Intent(context, ReminderReceiver::class.java).setAction(ACTION_FIRE),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        const val CHANNEL_ID = "shot_reminders"
        const val ACTION_FIRE = "app.jections.action.REMINDER"
        const val NOTIFICATION_ID = 7

        fun ensureChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(
                CHANNEL_ID, context.getString(R.string.reminder_channel_name), NotificationManager.IMPORTANCE_HIGH,
            ).apply { description = context.getString(R.string.reminder_channel_description) })
        }

        fun title(context: Context, r: ReminderSettings) = r.title.ifBlank { context.getString(R.string.reminder_default_title) }
        fun message(context: Context, r: ReminderSettings) = r.message.ifBlank { context.getString(R.string.reminder_default_message) }

        fun post(context: Context, r: ReminderSettings, plannedShotId: Long? = null) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            ensureChannel(context)
            val intent = Intent(context, MainActivity::class.java)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MainActivity.EXTRA_DESTINATION, MainActivity.DEST_LOG_SHOT)
                .apply { if (plannedShotId != null) putExtra(MainActivity.EXTRA_SHOT_ID, plannedShotId) }
            val open = PendingIntent.getActivity(
                context, 2, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val n = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title(context, r))
                .setContentText(message(context, r))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n)
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ReminderScheduler.ACTION_FIRE) return
        val pending = goAsync()
        val app = context.applicationContext as JectionsApp
        app.appScope.launch {
            try {
                val r = context.container.settings.currentReminder()
                if (r.enabled) ReminderScheduler.post(context, r, context.container.shots.earliestPlanned()?.id)
            } finally {
                pending.finish()
            }
        }
    }
}

/** Alarms do not survive reboot, app updates or clock changes; re-arm on each. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val expected = when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            -> true
            else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                intent.action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        }
        if (!expected) return
        val pending = goAsync()
        val app = context.applicationContext as JectionsApp
        app.appScope.launch {
            try { context.container.reminders.reschedule() } finally { pending.finish() }
        }
    }
}
