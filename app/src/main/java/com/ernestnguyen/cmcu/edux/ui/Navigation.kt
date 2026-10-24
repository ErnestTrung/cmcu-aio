package com.ernestnguyen.cmcu.edux.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.toRoute
import com.ernestnguyen.cmcu.edux.EduxContainer
import com.ernestnguyen.cmcu.edux.data.Session
import com.ernestnguyen.cmcu.edux.ui.chat.ChatScreen
import com.ernestnguyen.cmcu.ui.common.LoadingState
import com.ernestnguyen.cmcu.edux.ui.exam.ExamScreen
import com.ernestnguyen.cmcu.edux.ui.lessons.LessonsScreen
import com.ernestnguyen.cmcu.edux.ui.lessons.SlidesScreen
import com.ernestnguyen.cmcu.edux.ui.subjects.SubjectScreen
import com.ernestnguyen.cmcu.edux.ui.subjects.SubjectsScreen
import kotlinx.serialization.Serializable

/** The Courses tab: every EduX screen, starting at [SubjectsRoute]. */
@Serializable
object CoursesGraph

@Serializable
object SubjectsRoute

@Serializable
data class SubjectRoute(val subjectId: String, val name: String)

@Serializable
data class LessonsRoute(val modelId: String, val name: String, val hasTest: Boolean)

@Serializable
data class SlidesRoute(val modelId: String, val name: String, val index: Int)

@Serializable
data class ChatRoute(val modelId: String, val documentId: String, val title: String)

@Serializable
data class ExamRoute(val modelId: String, val name: String)

/**
 * EduX's screens, nested in the app's navigation. Signing in is the app's job: when EduX has no
 * session, [SubjectsRoute] shows [signIn] instead, and the app pops the rest of the graph back to it.
 */
fun NavGraphBuilder.eduxGraph(
    app: EduxContainer,
    nav: NavController,
    onSignOut: () -> Unit,
    signIn: @Composable () -> Unit,
) {
    navigation<CoursesGraph>(startDestination = SubjectsRoute) {
        composable<SubjectsRoute> {
            val state by app.session.state.collectAsStateWithLifecycle()
            when (state) {
                Session.State.Checking -> LoadingState()
                Session.State.SignedOut -> signIn()
                is Session.State.SignedIn ->
                    SubjectsScreen(app, onOpen = { nav.navigate(SubjectRoute(it.id, it.name)) }, onSignOut = onSignOut)
            }
        }
        composable<SubjectRoute> { entry ->
            val route = entry.toRoute<SubjectRoute>()
            SubjectScreen(
                app,
                route,
                onBack = { nav.popBackStack() },
                onOpen = { nav.navigate(LessonsRoute(it.id, it.displayName, it.hasExam)) },
            )
        }
        composable<LessonsRoute> { entry ->
            val route = entry.toRoute<LessonsRoute>()
            LessonsScreen(
                app,
                route,
                onBack = { nav.popBackStack() },
                onOpenSlide = { index -> nav.navigate(SlidesRoute(route.modelId, route.name, index)) },
                onOpenTest = { nav.navigate(ExamRoute(route.modelId, route.name)) },
            )
        }
        composable<SlidesRoute> { entry ->
            val route = entry.toRoute<SlidesRoute>()
            SlidesScreen(
                app,
                route,
                onBack = { nav.popBackStack() },
                onAskTutor = { doc -> nav.navigate(ChatRoute(route.modelId, doc.id, doc.title ?: "Slide ${doc.number ?: ""}".trim())) },
            )
        }
        composable<ChatRoute> { entry ->
            ChatScreen(app, entry.toRoute<ChatRoute>(), onBack = { nav.popBackStack() })
        }
        composable<ExamRoute> { entry ->
            ExamScreen(app, entry.toRoute<ExamRoute>(), onBack = { nav.popBackStack() })
        }
    }
}
