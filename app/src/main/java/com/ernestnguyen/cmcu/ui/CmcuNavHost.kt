package com.ernestnguyen.cmcu.ui

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebSettings
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ernestnguyen.cmcu.AppContainer
import com.ernestnguyen.cmcu.auth.MicrosoftSignInScreen
import com.ernestnguyen.cmcu.edux.data.Session as EduxSession
import com.ernestnguyen.cmcu.edux.ui.CoursesGraph
import com.ernestnguyen.cmcu.edux.ui.SubjectsRoute
import com.ernestnguyen.cmcu.edux.ui.eduxGraph
import com.ernestnguyen.cmcu.iu.portal.PortalApi
import com.ernestnguyen.cmcu.iu.portal.Session as IuSession
import com.ernestnguyen.cmcu.iu.ui.ScheduleScreen
import com.ernestnguyen.cmcu.iu.ui.ScheduleViewModel
import com.ernestnguyen.cmcu.iu.widget.CheckInWidget
import com.ernestnguyen.cmcu.lms.data.LmsSession
import com.ernestnguyen.cmcu.lms.ui.LmsGraph
import com.ernestnguyen.cmcu.lms.ui.LmsHomeRoute
import com.ernestnguyen.cmcu.lms.ui.lmsGraph
import com.ernestnguyen.cmcu.ui.common.LoadingState
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.IOException

/** The Schedule tab: the IU portal's timetable and check-in. */
@Serializable
object ScheduleRoute

private enum class Tab(val label: String, val icon: ImageVector, val route: Any) {
    Schedule("Schedule", Icons.Filled.CalendarMonth, ScheduleRoute),
    Courses("Courses", Icons.Filled.School, CoursesGraph),
    Lms("LMS", Icons.AutoMirrored.Filled.Assignment, LmsGraph),
}

/**
 * Every school site in one app. With none signed in, the app signs in to all of them through one
 * Microsoft sign-in; after that, a site whose session runs out signs itself back in from its own tab.
 */
@Composable
fun CmcuNavHost(app: AppContainer, checkInRequested: Boolean, onCheckInRequestHandled: () -> Unit) {
    val iuSession by app.iuSessions.session.collectAsStateWithLifecycle()
    val eduxState by app.edux.session.state.collectAsStateWithLifecycle()
    val lmsState by app.lms.session.state.collectAsStateWithLifecycle()
    val missing by app.lms.repository.missing.collectAsStateWithLifecycle()
    // A portal session that turns up after launch came from signing in, not from storage.
    val storedIuToken = remember { app.iuSessions.session.value?.token }
    var signingIn by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { app.edux.session.refresh() }
    // For the LMS tab's badge, before the tab itself is ever opened.
    val lmsSignedIn = lmsState is LmsSession.State.SignedIn
    LaunchedEffect(lmsSignedIn) {
        if (!lmsSignedIn) return@LaunchedEffect
        try {
            app.lms.repository.refreshMissing()
        } catch (e: IOException) {
            // The tab shows what went wrong once it's opened.
        }
    }

    if (iuSession == null && eduxState == EduxSession.State.Checking) {
        LoadingState()
        return
    }
    val allSignedOut = iuSession == null && eduxState == EduxSession.State.SignedOut && !lmsSignedIn
    if (allSignedOut || signingIn) {
        // Stay here until every site has been tried, even once the first one is signed in.
        LaunchedEffect(Unit) { signingIn = true }
        MicrosoftSignInScreen(listOf(app.iuSignIn, app.eduxSignIn, app.lmsSignIn), onFinished = { signingIn = false })
        return
    }

    val nav = rememberNavController()
    val scope = rememberCoroutineScope()
    val signOut: () -> Unit = { scope.launch { app.signOut() } }
    val backStack by nav.currentBackStackEntryAsState()
    val destination = backStack?.destination

    LaunchedEffect(checkInRequested) {
        if (checkInRequested) nav.openTab(Tab.Schedule)
    }
    // EduX signed out mid-lesson: back to the Courses tab's first screen, which signs in again.
    val eduxSignedOut = eduxState == EduxSession.State.SignedOut
    LaunchedEffect(eduxSignedOut, destination) {
        val inCourses = destination?.hierarchy?.any { it.hasRoute<CoursesGraph>() } == true
        if (eduxSignedOut && inCourses && !destination.hasRoute<SubjectsRoute>()) {
            nav.popBackStack<SubjectsRoute>(inclusive = false)
        }
    }
    // Same for the LMS.
    LaunchedEffect(lmsSignedIn, destination) {
        val inLms = destination?.hierarchy?.any { it.hasRoute<LmsGraph>() } == true
        if (!lmsSignedIn && inLms && !destination.hasRoute<LmsHomeRoute>()) {
            nav.popBackStack<LmsHomeRoute>(inclusive = false)
        }
    }

    val onTabRoot = destination?.hasRoute<ScheduleRoute>() == true ||
        destination?.hasRoute<SubjectsRoute>() == true ||
        destination?.hasRoute<LmsHomeRoute>() == true
    val missingCount = if (lmsSignedIn) missing?.size ?: 0 else 0
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (onTabRoot) {
                NavigationBar {
                    for (tab in Tab.entries) {
                        NavigationBarItem(
                            selected = destination.hierarchy.any { it.hasRoute(tab.route::class) },
                            onClick = { nav.openTab(tab) },
                            icon = {
                                if (tab == Tab.Lms && missingCount > 0) {
                                    BadgedBox(badge = { Badge { Text("$missingCount") } }) {
                                        Icon(tab.icon, contentDescription = "$missingCount missing")
                                    }
                                } else {
                                    Icon(tab.icon, contentDescription = null)
                                }
                            },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            nav,
            startDestination = ScheduleRoute,
            // The tabs' own Scaffolds would otherwise pad for the navigation bar the bottom bar already covers.
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
        ) {
            composable<ScheduleRoute> {
                val context = LocalContext.current
                LaunchedEffect(iuSession) { CheckInWidget.refresh(context.applicationContext) }
                when (val session = iuSession) {
                    null -> MicrosoftSignInScreen(listOf(app.iuSignIn))
                    else -> ScheduleTab(
                        app,
                        session,
                        freshSignIn = session.token != storedIuToken,
                        checkInRequested = checkInRequested,
                        onCheckInRequestHandled = onCheckInRequestHandled,
                        onSignOut = signOut,
                    )
                }
            }
            eduxGraph(app.edux, nav, onSignOut = signOut, signIn = { MicrosoftSignInScreen(listOf(app.eduxSignIn)) })
            lmsGraph(app.lms, nav, onSignOut = signOut, signIn = { MicrosoftSignInScreen(listOf(app.lmsSignIn)) })
        }
    }
}

/** Switches tabs the usual bottom-navigation way: each tab keeps its own back stack. */
private fun NavHostController.openTab(tab: Tab) = navigate(tab.route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
private fun ScheduleTab(
    app: AppContainer,
    session: IuSession,
    freshSignIn: Boolean,
    checkInRequested: Boolean,
    onCheckInRequestHandled: () -> Unit,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val viewModel = viewModel(key = session.token) {
        val api = PortalApi(session, userAgent(context)) { url -> CookieManager.getInstance().getCookie(url) }
        ScheduleViewModel(api, fallbackIp = session.portalIp, freshSignIn = freshSignIn) { weekStart, entries ->
            app.scheduleCache.save(weekStart, entries)
            CheckInWidget.refresh(context)
        }
    }
    ScheduleScreen(
        viewModel = viewModel,
        checkInRequested = checkInRequested,
        onCheckInRequestHandled = onCheckInRequestHandled,
        onSignOut = onSignOut,
        // Microsoft's cookies stay, so the tab signs straight back in.
        onSessionExpired = { app.iuSessions.clear() },
    )
}

private fun userAgent(context: Context): String = WebSettings.getDefaultUserAgent(context)
