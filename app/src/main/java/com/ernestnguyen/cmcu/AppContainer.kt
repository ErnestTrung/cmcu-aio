package com.ernestnguyen.cmcu

import android.app.Application
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebStorage
import com.ernestnguyen.cmcu.auth.SignInHistory
import com.ernestnguyen.cmcu.edux.EduxContainer
import com.ernestnguyen.cmcu.edux.data.EduxSignIn
import com.ernestnguyen.cmcu.iu.portal.PortalSignIn
import com.ernestnguyen.cmcu.iu.portal.ScheduleCache
import com.ernestnguyen.cmcu.iu.portal.SessionStore
import com.ernestnguyen.cmcu.iu.widget.CheckInWidget

class AppContainer(private val context: Context) {
    val edux = EduxContainer(context)
    val iuSessions = SessionStore(context)
    val scheduleCache = ScheduleCache(context)

    val iuSignIn = PortalSignIn(iuSessions)
    val eduxSignIn = EduxSignIn(edux.session)

    /** Signs out of both sites and Microsoft too, so the next sign-in asks for the account again. */
    suspend fun signOut() {
        iuSessions.clear()
        scheduleCache.clear()
        edux.session.signOut()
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
    }
}

val Context.container: AppContainer get() = (applicationContext as CmcuApp).container
