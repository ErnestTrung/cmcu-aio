package com.ernestnguyen.cmcu

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationManagerCompat
import com.ernestnguyen.cmcu.auth.SignInHistory
import com.ernestnguyen.cmcu.courses.HiddenSubjects
import com.ernestnguyen.cmcu.courses.SavedSubjects
import com.ernestnguyen.cmcu.courses.SubjectIcons
import com.ernestnguyen.cmcu.edux.EduxContainer
import com.ernestnguyen.cmcu.edux.data.EduxSignIn
import com.ernestnguyen.cmcu.elearning.ElearningContainer
import com.ernestnguyen.cmcu.elearning.data.ElearningSignIn
import com.ernestnguyen.cmcu.iu.portal.CourseGoals
import com.ernestnguyen.cmcu.iu.portal.PortalApi
import com.ernestnguyen.cmcu.iu.portal.PortalSignIn
import com.ernestnguyen.cmcu.iu.portal.ScheduleCache
import com.ernestnguyen.cmcu.iu.portal.SessionStore
import com.ernestnguyen.cmcu.lms.LmsContainer
import com.ernestnguyen.cmcu.lms.data.LmsSignIn
import com.ernestnguyen.cmcu.lms.data.net.WebViewCookieJar
import com.ernestnguyen.cmcu.missions.DailyMissions
import com.ernestnguyen.cmcu.notifications.ReminderJob
import com.ernestnguyen.cmcu.notifications.SentReminders
import com.ernestnguyen.cmcu.settings.AppSettings
import com.ernestnguyen.cmcu.widget.CmcuWidget
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

class AppContainer(private val context: Context) {
    val edux = EduxContainer(context)
    val lms = LmsContainer(context)
    val elearning = ElearningContainer(context)
    val iuSessions = SessionStore(context)
    val scheduleCache = ScheduleCache(context)
    val hiddenSubjects = HiddenSubjects(context)
    val subjectIcons = SubjectIcons(context)
    val savedSubjects = SavedSubjects(context)
    val courseGoals = CourseGoals(context)
    val settings = AppSettings(context)
    val sentReminders = SentReminders(context)
    val portal = PortalApi(
        OkHttpClient.Builder()
            .cookieJar(WebViewCookieJar())
            .followRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    )

    val iuSignIn = PortalSignIn(iuSessions)
    val eduxSignIn = EduxSignIn(edux.session)
    val lmsSignIn = LmsSignIn(lms.session)
    val elearningSignIn = ElearningSignIn(elearning.session)
    val missions = DailyMissions(context, this)

    /** Signs out of every site and Microsoft too, so the next sign-in asks for the account again. */
    suspend fun signOut() {
        iuSessions.clear()
        scheduleCache.clear()
        savedSubjects.clear()
        // Whoever signs in next has their own grades, and shouldn't see this student's reminders.
        sentReminders.clear()
        courseGoals.clear()
        missions.clear()
        NotificationManagerCompat.from(context).cancelAll()
        edux.session.signOut()
        // The LMS session is only cookies, which go below.
        lms.session.expire()
        lms.repository.clear()
        // E-Learning's refresh token is a cookie too, and the website's copy of the session is in the WebView's storage.
        elearning.session.expire()
        CookieManager.getInstance().apply {
            removeAllCookies(null)
            flush()
        }
        WebStorage.getInstance().deleteAllData()
        SignInHistory.clear()
        CmcuWidget.refreshAll(context)
    }
}

class CmcuApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Before any activity starts, so the first one opens in the chosen theme.
        AppCompatDelegate.setDefaultNightMode(container.settings.theme.value.nightMode)
        ReminderJob.start(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Widgets' text and colours are set from code, so a language or dark mode change only reaches them on a redraw.
        CmcuWidget.refreshAll(this)
    }
}

val Context.container: AppContainer get() = (applicationContext as CmcuApp).container
