package com.ernestnguyen.cmcu.notifications

import android.Manifest
import android.app.NotificationManager
import android.app.job.JobScheduler
import android.content.Intent
import android.webkit.CookieManager
import android.webkit.WebSettings
import androidx.core.app.NotificationCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.container
import com.ernestnguyen.cmcu.iu.ui.sampleEntry
import com.ernestnguyen.cmcu.ui.common.UiText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReminderPostingTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val reminder = Reminder("test:1", ReminderKind.Grades, UiText(R.string.reminder_grades, "Toán"))

    @Before
    fun clean() {
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        context.container.sentReminders.clear()
        manager.cancelAll()
    }

    @After
    fun tidy() = clean()

    @Test
    fun aReminderIsPostedOnce() {
        context.post(listOf(reminder))
        val posted = manager.activeNotifications.single()
        assertEquals(context.getString(R.string.reminder_grades, "Toán"), posted.notification.extras.getString(NotificationCompat.EXTRA_TEXT))
        assertEquals(ReminderKind.Grades.name, posted.notification.channelId)
        assertTrue(reminder.key in context.container.sentReminders)

        manager.cancelAll()
        context.post(listOf(reminder))
        assertEquals(0, manager.activeNotifications.size)
    }

    @Test
    fun anExamReminderOffersToAddTheExamToTheCalendar() {
        context.post(listOf(Reminder("test:exam", ReminderKind.Exam, UiText(R.string.reminder_exam, "Toán", "Thursday"), sampleEntry(isExam = true))))
        val action = manager.activeNotifications.single().notification.actions.single()
        assertEquals(context.getString(R.string.schedule_add_to_calendar), action.title)
    }

    @Test
    fun theAppSetsUpAChannelPerKindAndTheHourlyCheck() {
        for (kind in ReminderKind.entries) assertNotNull(kind.name, manager.getNotificationChannel(kind.name))
        val job = context.getSystemService(JobScheduler::class.java).allPendingJobs.single()
        assertTrue(job.isPersisted)
    }

    @Test
    fun aTappedReminderSaysWhichKindItWas() {
        val intent = Intent("com.ernestnguyen.cmcu.action.OPEN_REMINDER").putExtra("kind", "Grades")
        assertEquals(ReminderKind.Grades, ReminderJob.openedFrom(intent))
    }

    @Test
    fun aStrangeIntentOpensNoReminder() {
        assertNull(ReminderJob.openedFrom(null))
        assertNull(ReminderJob.openedFrom(Intent(Intent.ACTION_MAIN).putExtra("kind", "Grades")))
        assertNull(ReminderJob.openedFrom(Intent("com.ernestnguyen.cmcu.action.OPEN_REMINDER").putExtra("kind", "Nonsense")))
    }

    /** The job calls the portal off the main thread, in a process where no WebView may ever have run. Tests run off it too. */
    @Test
    fun portalCallsCanBeMadeOffTheMainThread() {
        assertFalse(WebSettings.getDefaultUserAgent(context).isBlank())
        CookieManager.getInstance().getCookie("https://iu.cmcu.edu.vn")
    }
}
