package com.ernestnguyen.cmcu.courses

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.toRoute
import com.ernestnguyen.cmcu.AppContainer
import com.ernestnguyen.cmcu.auth.MicrosoftSignInScreen
import com.ernestnguyen.cmcu.edux.data.Session as EduxSession
import com.ernestnguyen.cmcu.edux.ui.ChatRoute
import com.ernestnguyen.cmcu.edux.ui.ExamRoute
import com.ernestnguyen.cmcu.edux.ui.LessonsRoute
import com.ernestnguyen.cmcu.edux.ui.SlidesRoute
import com.ernestnguyen.cmcu.edux.ui.eduxScreens
import com.ernestnguyen.cmcu.elearning.data.ElearningSession
import com.ernestnguyen.cmcu.elearning.ui.ElearningLectureRoute
import com.ernestnguyen.cmcu.elearning.ui.ElearningMaterialRoute
import com.ernestnguyen.cmcu.elearning.ui.ElearningWebRoute
import com.ernestnguyen.cmcu.elearning.ui.elearningScreens
import com.ernestnguyen.cmcu.elearning.ui.openElearningItem
import com.ernestnguyen.cmcu.lms.data.LmsSession
import com.ernestnguyen.cmcu.lms.ui.LmsAssignmentRoute
import com.ernestnguyen.cmcu.lms.ui.LmsPageRoute
import com.ernestnguyen.cmcu.lms.ui.LmsWebRoute
import com.ernestnguyen.cmcu.lms.ui.lmsScreens
import com.ernestnguyen.cmcu.lms.ui.openLmsLink
import com.ernestnguyen.cmcu.ui.common.LoadingState
import kotlinx.serialization.Serializable

/** The Courses tab: every subject from EduX, the LMS and E-Learning together, starting at [CoursesRoute]. */
@Serializable
object CoursesGraph

@Serializable
object CoursesRoute

/** A [CourseSubject], by the ids of what it has on each site (E-Learning's API goes by course code). */
@Serializable
data class SubjectRoute(val name: String, val eduxIds: List<String>, val lmsIds: List<String>, val elearningCodes: List<String> = emptyList())

/**
 * The merged subject list and subject screen, with each site's own screens behind them. Signing
 * in is done here rather than per screen: [CoursesRoute] signs in whichever site has no session,
 * and the app pops the rest of the graph back to it when one runs out.
 */
fun NavGraphBuilder.coursesGraph(app: AppContainer, nav: NavController, onOpenSettings: () -> Unit) {
    navigation<CoursesGraph>(startDestination = CoursesRoute) {
        composable<CoursesRoute> {
            CoursesRoot(app, nav, onOpenSettings)
        }
        composable<SubjectRoute> { entry ->
            SubjectScreen(
                app,
                entry.toRoute(),
                onBack = { nav.popBackStack() },
                onOpenTutor = { nav.navigate(LessonsRoute(it.id, it.displayName, it.hasExam)) },
                onNavigate = nav::openLmsLink,
                onOpenElearningItem = nav::openElearningItem,
            )
        }
        eduxScreens(app.edux, nav)
        lmsScreens(app.lms, nav)
        elearningScreens(app.elearning, nav)
    }
}

@Composable
private fun CoursesRoot(app: AppContainer, nav: NavController, onOpenSettings: () -> Unit) {
    val eduxState by app.edux.session.state.collectAsStateWithLifecycle()
    val lmsState by app.lms.session.state.collectAsStateWithLifecycle()
    val elearningState by app.elearning.session.state.collectAsStateWithLifecycle()
    if (eduxState == EduxSession.State.Checking) {
        LoadingState()
        return
    }
    val signedOut = listOfNotNull(
        app.eduxSignIn.takeIf { eduxState == EduxSession.State.SignedOut },
        app.lmsSignIn.takeIf { lmsState == LmsSession.State.SignedOut },
        app.elearningSignIn.takeIf { elearningState == ElearningSession.State.SignedOut },
    )
    val signedOutNames = signedOut.map { it.siteName }
    // Sites the student chose to do without for now: one site being down shouldn't lock them out of the other.
    var skipped by rememberSaveable { mutableStateOf(emptyList<String>()) }
    // A skipped site that's signed in again goes back to signing itself in when its session runs out.
    LaunchedEffect(signedOutNames) { skipped = skipped.filter { it in signedOutNames } }

    val toSignIn = signedOut.filter { it.siteName !in skipped }
    if (toSignIn.isNotEmpty()) {
        MicrosoftSignInScreen(toSignIn, onSkip = { skipped = (skipped + signedOutNames).distinct() })
        return
    }
    CoursesScreen(
        app,
        eduxSignedIn = eduxState is EduxSession.State.SignedIn,
        lmsSignedIn = lmsState is LmsSession.State.SignedIn,
        elearningSignedIn = elearningState is ElearningSession.State.SignedIn,
        skippedSites = signedOut.map { it.displayName },
        onSignIn = { skipped = emptyList() },
        onOpenSubject = { subject ->
            nav.navigate(SubjectRoute(subject.name, subject.edux.map { it.id }, subject.lms.map { it.id }, subject.elearning.map { it.code }))
        },
        onOpenAssignment = { nav.navigate(LmsAssignmentRoute(it.courseId, it.id, it.name.orEmpty())) },
        onOpenSettings = onOpenSettings,
    )
}

/** When a site signs out partway into a subject, the tab goes back to [CoursesRoute], which signs it in again. */
@Composable
fun CoursesSignOutEffect(app: AppContainer, nav: NavController) {
    val eduxState by app.edux.session.state.collectAsStateWithLifecycle()
    val lmsState by app.lms.session.state.collectAsStateWithLifecycle()
    val elearningState by app.elearning.session.state.collectAsStateWithLifecycle()
    val eduxSignedOut = eduxState == EduxSession.State.SignedOut
    val lmsSignedOut = lmsState == LmsSession.State.SignedOut
    val elearningSignedOut = elearningState == ElearningSession.State.SignedOut
    // Keyed on the sessions alone: a site the student skipped stays signed out while they browse the others.
    LaunchedEffect(eduxSignedOut, lmsSignedOut, elearningSignedOut) {
        val current = nav.currentDestination ?: return@LaunchedEffect
        if ((eduxSignedOut && current.needsEdux()) || (lmsSignedOut && current.needsLms()) || (elearningSignedOut && current.needsElearning())) {
            nav.popBackStack<CoursesRoute>(inclusive = false)
        }
    }
}

private fun NavDestination.needsEdux() = hasRoute<SubjectRoute>() || hasRoute<LessonsRoute>() ||
    hasRoute<SlidesRoute>() || hasRoute<ChatRoute>() || hasRoute<ExamRoute>()

private fun NavDestination.needsLms() = hasRoute<SubjectRoute>() || hasRoute<LmsAssignmentRoute>() ||
    hasRoute<LmsPageRoute>() || hasRoute<LmsWebRoute>()

private fun NavDestination.needsElearning() = hasRoute<SubjectRoute>() || hasRoute<ElearningLectureRoute>() ||
    hasRoute<ElearningMaterialRoute>() || hasRoute<ElearningWebRoute>()
