package com.ernestnguyen.cmcu

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.appcompat.app.AppCompatDelegate
import com.ernestnguyen.cmcu.auth.SignInHistory
import com.ernestnguyen.cmcu.courses.HiddenSubjects
import com.ernestnguyen.cmcu.edux.EduxContainer
import com.ernestnguyen.cmcu.edux.data.EduxSignIn
import com.ernestnguyen.cmcu.elearning.ElearningContainer
import com.ernestnguyen.cmcu.elearning.data.ElearningSignIn
import com.ernestnguyen.cmcu.iu.portal.PortalSignIn
import com.ernestnguyen.cmcu.iu.portal.ScheduleCache
import com.ernestnguyen.cmcu.iu.portal.SessionStore
import com.ernestnguyen.cmcu.iu.widget.CheckInWidget
import com.ernestnguyen.cmcu.lms.LmsContainer
import com.ernestnguyen.cmcu.lms.data.LmsSignIn
import com.ernestnguyen.cmcu.settings.AppSettings

class AppContainer(private val context: Context) {
    val edux = EduxContainer(context)
    val lms = LmsContainer(context)
    val elearning = ElearningContainer(context)
    val iuSessions = SessionStore(context)
    val scheduleCache = ScheduleCache(context)
    val hiddenSubjects = HiddenSubjects(context)
    val settings = AppSettings(context)

    val iuSignIn = PortalSignIn(iuSessions)
    val eduxSignIn = EduxSignIn(edux.session)
    val lmsSignIn = LmsSignIn(lms.session)
    val elearningSignIn = ElearningSignIn(elearning.session)

    /** Signs out of every site and Microsoft too, so the next sign-in asks for the account again. */
    suspend fun signOut() {
        iuSessions.clear()
        scheduleCache.clear()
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
        CheckInWidget.refresh(context)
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
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // The widget's text is set from code, so a language change only reaches it on a redraw.
        CheckInWidget.refresh(this)
    }
}

val Context.container: AppContainer get() = (applicationContext as CmcuApp).container
