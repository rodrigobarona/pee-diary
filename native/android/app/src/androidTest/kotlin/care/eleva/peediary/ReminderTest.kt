package care.eleva.peediary

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.core.content.edit
import androidx.test.platform.app.InstrumentationRegistry
import care.eleva.peediary.core.model.AppLanguage
import care.eleva.peediary.core.model.ReminderSettings
import care.eleva.peediary.core.rules.Texts
import care.eleva.peediary.reminders.ReminderReceiver
import care.eleva.peediary.reminders.ReminderScheduler
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.After
import org.junit.Before
import org.junit.Test

class ReminderTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val reminders = ReminderScheduler(context)
    private val settings = ReminderSettings(enabled = true, intervalHours = 3)

    @Before fun allow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    @After fun stop() = reminders.cancelAll()

    private fun alarm() = PendingIntent.getBroadcast(
        context, 0, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
    )

    private fun itIsTime() = context.getSharedPreferences("reminders", 0).edit(commit = true) { putLong("next", 0) }

    private fun shown(): List<Notification> {
        // Android shows it a moment later
        SystemClock.sleep(500)
        return context.getSystemService(NotificationManager::class.java).activeNotifications.map { it.notification }
    }

    @Test fun showsTheTextInTheLanguageOfTheAppAndSetsTheNextOne() {
        val texts = Texts.of(AppLanguage.Portuguese)
        reminders.sync(settings, texts)
        assertNotNull(alarm())
        repeat(2) {
            itIsTime()
            ReminderReceiver().onReceive(context, Intent())
        }
        // The second replaces the first
        val notification = shown().single()
        assertEquals(texts["settings.reminderNotificationTitle"], notification.extras.getString(Notification.EXTRA_TITLE))
        assertEquals(texts["settings.reminderNotificationBody"], notification.extras.getString(Notification.EXTRA_TEXT))
    }

    /** Two alarms are set for each reminder. When both ring, it shows and sounds once. */
    @Test fun theSecondAlarmOfAReminderIsSilent() {
        reminders.sync(settings, Texts.of(AppLanguage.English))
        itIsTime()
        ReminderReceiver().onReceive(context, Intent())
        assertEquals(1, shown().size)
        context.getSystemService(NotificationManager::class.java).cancelAll()
        ReminderReceiver().onReceive(context, Intent())
        assertEquals(emptyList(), shown())
    }

    /** What is off, or was cleared, never shows. */
    @Test fun turnedOffShowsNothing() {
        reminders.sync(settings, Texts.of(AppLanguage.English))
        reminders.cancelAll()
        ReminderReceiver().onReceive(context, Intent())
        assertEquals(emptyList(), shown())
        assertNull(context.getSharedPreferences("reminders", 0).all.entries.firstOrNull())
    }
}
