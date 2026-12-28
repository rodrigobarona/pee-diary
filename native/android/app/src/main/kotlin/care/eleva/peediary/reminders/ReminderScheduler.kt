package care.eleva.peediary.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import care.eleva.peediary.MainActivity
import care.eleva.peediary.R
import care.eleva.peediary.core.model.ReminderSettings
import care.eleva.peediary.core.rules.Texts
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * Reminders are notifications the phone makes itself, at the same hours every
 * day. Their text is neutral: it never says what was logged.
 *
 * Only the next one is set. When it shows, it sets the one after. Android may
 * be late to save power: some minutes, or up to an hour when the phone sleeps.
 * That is fine for a reminder and needs no permission for exact alarms.
 *
 * What to show is kept apart from the diary, so nothing has to open the diary
 * while the app is closed.
 */
class ReminderScheduler(private val context: Context) {
    private val saved = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
    private val notifications = NotificationManagerCompat.from(context)

    fun isAllowed(): Boolean = notifications.areNotificationsEnabled()

    /** Makes the scheduled reminders those of the settings. Can be called often. */
    fun sync(settings: ReminderSettings, texts: Texts) {
        saved.edit {
            putString(HOURS, settings.hours.joinToString(","))
            putString(TITLE, texts["settings.reminderNotificationTitle"])
            putString(BODY, texts["settings.reminderNotificationBody"])
        }
        // Its name shows in the phone's settings, so it follows the language
        if (settings.enabled) {
            val channel = NotificationChannel(CHANNEL, texts["settings.reminders"], NotificationManager.IMPORTANCE_DEFAULT)
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        scheduleNext()
    }

    fun cancelAll() {
        saved.edit { clear() }
        scheduleNext()
        notifications.cancelAll()
    }

    fun scheduleNext(now: ZonedDateTime = ZonedDateTime.now()) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        fun alarm(number: Int) = PendingIntent.getBroadcast(
            context, number, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // One is on time while the phone is in use; the other also comes when
        // it sleeps on a table. The first of them sets both again, and `deliver`
        // ignores the second when it was already on its way.
        val awake = alarm(0)
        val asleep = alarm(1)
        val hours = saved.getString(HOURS, null).orEmpty().split(",").mapNotNull(String::toIntOrNull)
        val at = nextReminder(hours, now)?.toInstant()?.toEpochMilli()
        saved.edit { if (at == null) remove(NEXT) else putLong(NEXT, at) }
        if (at == null) {
            alarms.cancel(awake)
            alarms.cancel(asleep)
        } else {
            alarms.setWindow(AlarmManager.RTC_WAKEUP, at, 10 * 60_000L, awake)
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, asleep)
        }
    }

    /** An alarm rang: shows the reminder and sets the next one, unless the other alarm did so already. */
    fun deliver() {
        if (System.currentTimeMillis() < saved.getLong(NEXT, Long.MAX_VALUE)) return
        show()
        scheduleNext()
    }

    private fun show() {
        val title = saved.getString(TITLE, null) ?: return
        if (!isAllowed()) return
        val open = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(context.getColor(R.color.teal))
            .setContentTitle(title)
            .setContentText(saved.getString(BODY, null))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE))
            .setAutoCancel(true)
            .build()
        // Always the same id: a reminder that was not seen is replaced, not repeated
        try { notifications.notify(1, notification) } catch (_: SecurityException) { /* turned off just now */ }
    }

    private companion object {
        const val CHANNEL = "reminders"
        const val HOURS = "hours"
        const val NEXT = "next"
        const val TITLE = "title"
        const val BODY = "body"
    }
}

/** The first of these hours after `now`, today or tomorrow. */
fun nextReminder(hours: List<Int>, now: ZonedDateTime): ZonedDateTime? = hours
    .flatMap { hour -> listOf(0L, 1L, 2L).map { day -> now.toLocalDate().plusDays(day).atTime(LocalTime.of(hour, 0)).atZone(now.zone) } }
    .filter { it > now }
    .minOrNull()

/** It is time for a reminder. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = ReminderScheduler(context).deliver()
}

/** The phone started, or its clock changed. */
class ClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED -> ReminderScheduler(context).scheduleNext()
        }
    }
}
