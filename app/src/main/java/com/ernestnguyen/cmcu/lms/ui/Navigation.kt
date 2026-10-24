package com.ernestnguyen.cmcu.lms.ui

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.ernestnguyen.cmcu.lms.LmsContainer
import com.ernestnguyen.cmcu.lms.data.LmsLink
import kotlinx.serialization.Serializable

@Serializable
data class LmsAssignmentRoute(val courseId: String, val assignmentId: String, val name: String)

@Serializable
data class LmsPageRoute(val courseId: String, val pageUrl: String, val title: String)

@Serializable
data class LmsWebRoute(val url: String, val title: String)

/** Opens what an LMS link points at on its own screen. Files and outside links are for [LmsOpener]. */
fun NavController.openLmsLink(link: LmsLink, title: String) {
    when (link) {
        is LmsLink.Assignment -> navigate(LmsAssignmentRoute(link.courseId, link.assignmentId, title))
        is LmsLink.Page -> navigate(LmsPageRoute(link.courseId, link.pageUrl, title))
        is LmsLink.Web -> navigate(LmsWebRoute(link.url, title))
        is LmsLink.File, is LmsLink.External -> Unit
    }
}

/** The LMS's own screens: the Courses tab opens them from a subject's material and assignments. */
fun NavGraphBuilder.lmsScreens(app: LmsContainer, nav: NavController) {
    composable<LmsAssignmentRoute> { entry ->
        LmsAssignmentScreen(app, entry.toRoute(), onBack = { nav.popBackStack() }, onNavigate = nav::openLmsLink)
    }
    composable<LmsPageRoute> { entry ->
        LmsPageScreen(app, entry.toRoute(), onBack = { nav.popBackStack() }, onNavigate = nav::openLmsLink)
    }
    composable<LmsWebRoute> { entry ->
        LmsWebScreen(app, entry.toRoute(), onBack = { nav.popBackStack() }, onNavigate = nav::openLmsLink)
    }
}
