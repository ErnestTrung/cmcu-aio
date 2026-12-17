package com.ernestnguyen.cmcu.notifications

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.ernestnguyen.cmcu.AppContainer
import com.ernestnguyen.cmcu.MainActivity
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.container
import com.ernestnguyen.cmcu.courses.displayName
import com.ernestnguyen.cmcu.edux.data.Session as EduxSession
import com.ernestnguyen.cmcu.edux.data.progress
import com.ernestnguyen.cmcu.elearning.data.ElearningSession
import com.ernestnguyen.cmcu.iu.portal.startOfWeek
import com.ernestnguyen.cmcu.iu.ui.calendarIntent
import com.ernestnguyen.cmcu.lms.data.LmsSession
import com.ernestnguyen.cmcu.lms.data.courseTitle
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.resolve
import com.ernestnguyen.cmcu.widget.CmcuWidget
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch

private const val TAG = "ReminderJob"
private const val JOB_ID = 1
private const val ACTION_OPEN_REMINDER = "com.ernestnguyen.cmcu.action.OPEN_REMINDER"
private const val EXTRA_KIND = "kind"

/** Nothing goes out overnight, and the sites aren't asked either. */
private val AWAKE_HOURS = 6..22

/**
 * Asks each signed-in site what's coming up, hourly for the portal and less often for the rest,
 * and posts whatever hasn't gone out yet. An expired session just skips that site until the
 * student next opens it: signing back in needs a WebView, so it's left to the screens.
 *
 * shortcut: a periodic job, so reminders can run an hour or more late, longer in Doze; move class reminders to alarms if they must land on time.
 */
class ReminderJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            try {
                check(container)
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    /** The next hour's run picks up whatever this one didn't get to. */
    override fun onStopJob(params: JobParameters): Boolean {
        scope.coroutineContext.cancelChildren()
        return false
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun check(app: AppContainer) {
        val now = LocalDateTime.now()
        if (now.hour !in AWAKE_HOURS) return
        // The home-screen widgets still want this week when reminders are off.
        val notify = NotificationManagerCompat.from(this).areNotificationsEnabled()
        val sent = app.sentReminders
        sent.prune()
        val today = now.toLocalDate()
        val week = today.startOfWeek()
        val zone = ZoneId.systemDefault()
        val hidden = app.hiddenSubjects.ids.value
        val icons = app.subjectIcons.icons.value

        if (app.iuSessions.session.value != null) {
            val portal = app.portal
            attempt("schedule") {
                // From Monday for the widgets, and six days ahead, so a reminder's weekday name can only mean one date.
                val entries = portal.weekSchedule(week, today.plusDays(6))
                app.scheduleCache.save(week, entries.filter { it.date < week.plusWeeks(1) })
                CmcuWidget.refreshAll(this)
                // Not earlier this week: scheduleReminders would announce an exam that's already over.
                if (notify) post(scheduleReminders(entries.filter { it.date >= today }, now, resources.configuration.locales[0], icons::displayName))
            }
            if (notify) attempt("grades") {
                val grades = portal.programs().flatMap { portal.transcript(it.id).gradeKeys() }.toSet()
                val known = sent.grades
                // Only ever added to, so a transcript that comes back empty once can't make every grade news again.
                sent.grades = known.orEmpty() + grades
                if (known != null) post(gradeReminders(grades, known, icons::displayName))
            }
        }
        // Early in the day, so slides passed on the website before the app is opened still count toward today's missions.
        once("missions:$today") { app.missions.check() }
        if (!notify) return

        // Checked again first, so missions finished on the website since the last check don't get a reminder.
        val streakEnding = missionsReminder(app.missions.current(), now)
        if (streakEnding != null && streakEnding.key !in sent) attempt("missions") {
            app.missions.check()
            post(listOfNotNull(missionsReminder(app.missions.current(), now)))
        }

        if (app.lms.session.state.value is LmsSession.State.SignedIn) {
            once("lms:$today") {
                val lms = app.lms.repository
                for (course in lms.courses().filterNot { "lms:${it.id}" in hidden }) {
                    val name = courseTitle(course.originalName ?: course.shortName ?: course.courseCode ?: "Course ${course.id}")
                    post(assignmentReminders(icons.displayName(name), lms.assignments(course.id), today, zone))
                }
            }
        }

        if (app.elearning.session.state.value is ElearningSession.State.SignedIn) {
            once("elearning:$today") {
                val elearning = app.elearning.repository
                val email = app.elearning.session.user?.email
                val instant = now.atZone(zone).toInstant()
                val behind = elearning.courses().filterNot { "elearning:${it.id}" in hidden }
                    .any { elearning.course(it.code).hasUnfinishedWeek(email, instant, zone) }
                if (behind) post(listOf(Reminder("elearning-week:$week", ReminderKind.Lessons, UiText(R.string.reminder_elearning))))
            }
        }

        // EduX lessons have no deadlines, so every later lesson is "not completed" all term too: weekly, and only each subject's next one.
        if (app.edux.session.state.value is EduxSession.State.SignedIn) {
            once("edux:$week") {
                val edux = app.edux.repository
                for (subject in edux.joinedSubjects().filterNot { it.id in hidden }) {
                    val lesson = edux.tutors(subject.id).firstOrNull { tutor ->
                        // A lesson with no questions never records a pass, so it could never stop nagging.
                        val progress = edux.lessons(tutor.id).progress()
                        progress.total > 0 && !progress.isFinished
                    } ?: continue
                    post(listOf(Reminder("edux-lesson:${lesson.id}:$week", ReminderKind.Lessons, UiText(R.string.reminder_edux, lesson.displayName, icons.displayName(subject.name)))))
                }
            }
        }
    }

    /** Runs [block], logging rather than throwing: one site being offline, signed out or changed leaves the others to go out. */
    private suspend fun attempt(check: String, block: suspend () -> Unit): Boolean = try {
        block()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "The $check check failed", e)
        false
    }

    /** [attempt]s [block] until it has got through once under [key]. */
    private suspend fun once(key: String, block: suspend () -> Unit) {
        val sent = container.sentReminders
        if (key !in sent && attempt(key, block)) sent.mark(key)
    }

    companion object {
        /** Sets up the channels and the hourly check, leaving a pending check alone since scheduling it again restarts its hour. */
        fun start(context: Context) {
            NotificationManagerCompat.from(context).createNotificationChannelsCompat(
                ReminderKind.entries.map {
                    NotificationChannelCompat.Builder(it.name, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                        .setName(context.getString(it.channelName))
                        .build()
                },
            )
            val scheduler = context.getSystemService(JobScheduler::class.java)
            if (scheduler.getPendingJob(JOB_ID) != null) return
            scheduler.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(context, ReminderJob::class.java))
                    .setPeriodic(TimeUnit.HOURS.toMillis(1))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build(),
            )
        }

        /** The kind of reminder [intent] opened the app from. MainActivity is exported, so the extra could hold anything. */
        fun openedFrom(intent: Intent?): ReminderKind? {
            if (intent?.action != ACTION_OPEN_REMINDER) return null
            val name = intent.getStringExtra(EXTRA_KIND)
            return ReminderKind.entries.firstOrNull { it.name == name }
        }
    }
}

/**
 * Posts the [reminders] that haven't gone out yet.
 *
 * shortcut: below Android 13 this uses the phone's language, not one chosen in the app, as the widget does; AppCompat only knows that choice once an activity has run.
 */
@SuppressLint("MissingPermission") // Without the permission Android drops these, and the job doesn't get this far anyway.
internal fun Context.post(reminders: List<Reminder>) {
    val sent = container.sentReminders
    for (reminder in reminders.filterNot { it.key in sent }) {
        val text = reminder.text.resolve(this)
        val open = PendingIntent.getActivity(
            this,
            reminder.kind.ordinal,
            Intent(this, MainActivity::class.java).setAction(ACTION_OPEN_REMINDER).putExtra(EXTRA_KIND, reminder.kind.name),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(this, reminder.kind.name)
            .setSmallIcon(R.drawable.ic_today)
            .setContentTitle(getString(reminder.kind.channelName))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
        reminder.exam?.let { exam ->
            // A request code of its own: PendingIntents differing only in extras are one, so the next exam's would replace this one's.
            val add = PendingIntent.getActivity(this, reminder.key.hashCode(), calendarIntent(exam), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            notification.addAction(0, getString(R.string.schedule_add_to_calendar), add)
        }
        NotificationManagerCompat.from(this).notify(reminder.key.hashCode(), notification.build())
        sent.mark(reminder.key)
    }
}
