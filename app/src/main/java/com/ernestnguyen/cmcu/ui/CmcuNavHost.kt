package com.ernestnguyen.cmcu.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Grading
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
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
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.auth.MicrosoftSignInScreen
import com.ernestnguyen.cmcu.courses.CoursesGraph
import com.ernestnguyen.cmcu.courses.CoursesRoute
import com.ernestnguyen.cmcu.courses.CoursesSignOutEffect
import com.ernestnguyen.cmcu.courses.coursesGraph
import com.ernestnguyen.cmcu.edux.data.Session as EduxSession
import com.ernestnguyen.cmcu.elearning.data.ElearningSession
import com.ernestnguyen.cmcu.iu.portal.Session as IuSession
import com.ernestnguyen.cmcu.iu.ui.GradesScreen
import com.ernestnguyen.cmcu.iu.ui.GradesViewModel
import com.ernestnguyen.cmcu.iu.ui.ScheduleScreen
import com.ernestnguyen.cmcu.iu.ui.ScheduleViewModel
import com.ernestnguyen.cmcu.lms.data.LmsSession
import com.ernestnguyen.cmcu.missions.MissionsItem
import com.ernestnguyen.cmcu.notifications.ReminderKind
import com.ernestnguyen.cmcu.settings.SettingsScreen
import com.ernestnguyen.cmcu.ui.common.LoadingState
import com.ernestnguyen.cmcu.widget.CmcuWidget
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.IOException

/** The Schedule tab: the IU portal's timetable and check-in. */
@Serializable
object ScheduleRoute

/** The Grades tab: the IU portal's transcript. */
@Serializable
object GradesRoute

/** Theme, language and signing out, opened from any tab's top bar. */
@Serializable
object SettingsRoute

private enum class Tab(@param:StringRes val label: Int, val icon: ImageVector, val route: Any) {
    Schedule(R.string.tab_schedule, Icons.Outlined.CalendarMonth, ScheduleRoute),
    Grades(R.string.tab_grades, Icons.AutoMirrored.Outlined.Grading, GradesRoute),
    Courses(R.string.tab_courses, Icons.Outlined.School, CoursesGraph),
}

/** Where tapping a reminder of this kind leads. */
private val ReminderKind.tab: Tab
    get() = when (this) {
        ReminderKind.Class, ReminderKind.Exam, ReminderKind.Attendance -> Tab.Schedule
        ReminderKind.Grades -> Tab.Grades
        ReminderKind.Assignment, ReminderKind.Lessons, ReminderKind.Missions -> Tab.Courses
    }

/**
 * Every school site in one app: the IU portal under Schedule and Grades, EduX, the LMS and E-Learning
 * together under Courses. With none signed in, the app signs in to all of them through one Microsoft sign-in;
 * after that, a site whose session runs out signs itself back in from its tab.
 */
@Composable
fun CmcuNavHost(
    app: AppContainer,
    checkInRequested: Boolean,
    onCheckInRequestHandled: () -> Unit,
    openedReminder: ReminderKind?,
    onReminderHandled: () -> Unit,
    /** The key of a subject tapped in a home-screen widget. */
    openedSubject: String?,
    onSubjectHandled: () -> Unit,
) {
    val iuSession by app.iuSessions.session.collectAsStateWithLifecycle()
    val eduxState by app.edux.session.state.collectAsStateWithLifecycle()
    val lmsState by app.lms.session.state.collectAsStateWithLifecycle()
    val elearningState by app.elearning.session.state.collectAsStateWithLifecycle()
    val missing by app.lms.repository.missing.collectAsStateWithLifecycle()
    // A portal session that turns up after launch came from signing in, not from storage.
    val storedIuSession = remember { app.iuSessions.session.value }
    var signingIn by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { app.edux.session.refresh() }
    // For the Courses tab's badge, before the tab itself is ever opened.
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
    val allSignedOut = iuSession == null && eduxState == EduxSession.State.SignedOut && !lmsSignedIn &&
        elearningState == ElearningSession.State.SignedOut
    if (allSignedOut || signingIn) {
        // Stay here until every site has been tried, even once the first one is signed in.
        LaunchedEffect(Unit) { signingIn = true }
        MicrosoftSignInScreen(listOf(app.iuSignIn, app.eduxSignIn, app.lmsSignIn, app.elearningSignIn), onFinished = { signingIn = false })
        return
    }

    val nav = rememberNavController()
    val scope = rememberCoroutineScope()
    val signOut: () -> Unit = { scope.launch { app.signOut() } }
    val openSettings: () -> Unit = { nav.navigate(SettingsRoute) { launchSingleTop = true } }
    val backStack by nav.currentBackStackEntryAsState()
    val destination = backStack?.destination

    LaunchedEffect(checkInRequested) {
        if (checkInRequested) nav.openTab(Tab.Schedule)
    }
    LaunchedEffect(openedReminder) {
        if (openedReminder == null) return@LaunchedEffect
        nav.openTab(openedReminder.tab)
        onReminderHandled()
    }
    LaunchedEffect(openedSubject) {
        if (openedSubject == null) return@LaunchedEffect
        onSubjectHandled()
        // Only subjects the widgets were given: MainActivity is exported, so the key could be anything.
        val subject = app.savedSubjects.find(openedSubject) ?: return@LaunchedEffect
        nav.openTab(Tab.Courses)
        nav.navigate(subject.route)
    }
    // Asked here rather than at launch, so it comes after sign-in; Android stops showing it once it's been turned down twice.
    val askForNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) askForNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    CoursesSignOutEffect(app, nav)
    // Counts as opening the app today. Keyed on the sessions too, so a site that signs in gets its mission.
    LifecycleResumeEffect(iuSession, eduxState, elearningState) {
        val opening = scope.launch { app.missions.open() }
        onPauseOrDispose { opening.cancel() }
    }

    val onTabRoot = destination?.hasRoute<ScheduleRoute>() == true || destination?.hasRoute<GradesRoute>() == true ||
        destination?.hasRoute<CoursesRoute>() == true
    val missingCount = if (lmsSignedIn) missing?.size ?: 0 else 0
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (onTabRoot) Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    val itemColors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                        indicatorColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    )
                    for (tab in Tab.entries) {
                        val selected = destination.hierarchy.any { it.hasRoute(tab.route::class) }
                        NavigationBarItem(
                            selected = selected,
                            onClick = { nav.openTab(tab) },
                            icon = {
                                if (tab == Tab.Courses && missingCount > 0) {
                                    BadgedBox(badge = { Badge { Text("$missingCount") } }) {
                                        Icon(tab.icon, contentDescription = pluralStringResource(R.plurals.tab_missing, missingCount, missingCount))
                                    }
                                } else {
                                    Icon(tab.icon, contentDescription = null)
                                }
                            },
                            label = { Text(stringResource(tab.label), fontWeight = if (selected) FontWeight.Bold else null) },
                            colors = itemColors,
                        )
                    }
                    MissionsItem(app.missions, itemColors)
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
                LaunchedEffect(iuSession) { CmcuWidget.refreshAll(context.applicationContext) }
                when (val session = iuSession) {
                    null -> MicrosoftSignInScreen(listOf(app.iuSignIn))
                    else -> ScheduleTab(
                        app,
                        session,
                        freshSignIn = session != storedIuSession,
                        checkInRequested = checkInRequested,
                        onCheckInRequestHandled = onCheckInRequestHandled,
                        onOpenSettings = openSettings,
                    )
                }
            }
            composable<GradesRoute> {
                when (val session = iuSession) {
                    null -> MicrosoftSignInScreen(listOf(app.iuSignIn))
                    else -> GradesTab(app, session, freshSignIn = session != storedIuSession, onOpenSettings = openSettings)
                }
            }
            coursesGraph(app, nav, onOpenSettings = openSettings)
            composable<SettingsRoute> {
                // Signing out swaps this whole NavHost for the sign-in screen, so there's nothing to pop.
                SettingsScreen(app.settings, onBack = { nav.popBackStack() }, onSignOut = signOut)
            }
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
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val viewModel = viewModel(key = session.id) {
        ScheduleViewModel(app.portal, freshSignIn = freshSignIn) { weekStart, entries ->
            app.scheduleCache.save(weekStart, entries)
            CmcuWidget.refreshAll(context)
        }
    }
    ScheduleScreen(
        viewModel = viewModel,
        checkInRequested = checkInRequested,
        onCheckInRequestHandled = onCheckInRequestHandled,
        onOpenSettings = onOpenSettings,
        // Microsoft's cookies stay, so the tab signs straight back in.
        onSessionExpired = { app.iuSessions.clear() },
    )
}

@Composable
private fun GradesTab(app: AppContainer, session: IuSession, freshSignIn: Boolean, onOpenSettings: () -> Unit) {
    val viewModel = viewModel(key = session.id) {
        GradesViewModel(app.portal, app.courseGoals, freshSignIn = freshSignIn)
    }
    GradesScreen(
        viewModel = viewModel,
        onOpenSettings = onOpenSettings,
        // Microsoft's cookies stay, so the tab signs straight back in.
        onSessionExpired = { app.iuSessions.clear() },
    )
}
