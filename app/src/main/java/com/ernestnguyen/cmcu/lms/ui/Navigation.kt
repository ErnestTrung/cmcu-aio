package com.ernestnguyen.cmcu.lms.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.toRoute
import com.ernestnguyen.cmcu.lms.LmsContainer
import com.ernestnguyen.cmcu.lms.data.LmsLink
import com.ernestnguyen.cmcu.lms.data.LmsSession
import kotlinx.serialization.Serializable

/** The LMS tab: the school's Canvas site, starting at [LmsHomeRoute]. */
@Serializable
object LmsGraph

@Serializable
object LmsHomeRoute

@Serializable
data class LmsCourseRoute(val courseId: String, val name: String)

@Serializable
data class LmsAssignmentRoute(val courseId: String, val assignmentId: String, val name: String)

@Serializable
data class LmsPageRoute(val courseId: String, val pageUrl: String, val title: String)

@Serializable
data class LmsWebRoute(val url: String, val title: String)

/**
 * The LMS's screens, nested in the app's navigation. As with EduX, signing in is the app's job:
 * without a session [LmsHomeRoute] shows [signIn], and the app pops the rest of the graph back to it.
 */
fun NavGraphBuilder.lmsGraph(
    app: LmsContainer,
    nav: NavController,
    onSignOut: () -> Unit,
    signIn: @Composable () -> Unit,
) {
    // Files and outside links never get here: the screen's LmsOpener handles those itself.
    val navigate: (LmsLink, String) -> Unit = { link, title ->
        when (link) {
            is LmsLink.Assignment -> nav.navigate(LmsAssignmentRoute(link.courseId, link.assignmentId, title))
            is LmsLink.Page -> nav.navigate(LmsPageRoute(link.courseId, link.pageUrl, title))
            is LmsLink.Web -> nav.navigate(LmsWebRoute(link.url, title))
            is LmsLink.File, is LmsLink.External -> Unit
        }
    }
    navigation<LmsGraph>(startDestination = LmsHomeRoute) {
        composable<LmsHomeRoute> {
            val state by app.session.state.collectAsStateWithLifecycle()
            when (state) {
                LmsSession.State.SignedOut -> signIn()
                is LmsSession.State.SignedIn -> LmsHomeScreen(
                    app,
                    onOpenCourse = { nav.navigate(LmsCourseRoute(it.id, it.title)) },
                    onOpenAssignment = { nav.navigate(LmsAssignmentRoute(it.courseId, it.id, it.name.orEmpty())) },
                    onSignOut = onSignOut,
                )
            }
        }
        composable<LmsCourseRoute> { entry ->
            LmsCourseScreen(app, entry.toRoute(), onBack = { nav.popBackStack() }, onNavigate = navigate)
        }
        composable<LmsAssignmentRoute> { entry ->
            LmsAssignmentScreen(app, entry.toRoute(), onBack = { nav.popBackStack() }, onNavigate = navigate)
        }
        composable<LmsPageRoute> { entry ->
            LmsPageScreen(app, entry.toRoute(), onBack = { nav.popBackStack() }, onNavigate = navigate)
        }
        composable<LmsWebRoute> { entry ->
            LmsWebScreen(app, entry.toRoute(), onBack = { nav.popBackStack() }, onNavigate = navigate)
        }
    }
}
