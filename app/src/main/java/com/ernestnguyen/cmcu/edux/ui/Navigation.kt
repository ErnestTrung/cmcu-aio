package com.ernestnguyen.cmcu.edux.ui

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.ernestnguyen.cmcu.edux.EduxContainer
import com.ernestnguyen.cmcu.edux.ui.chat.ChatScreen
import com.ernestnguyen.cmcu.edux.ui.exam.ExamScreen
import com.ernestnguyen.cmcu.edux.ui.lessons.LessonsScreen
import com.ernestnguyen.cmcu.edux.ui.lessons.SlidesScreen
import kotlinx.serialization.Serializable

@Serializable
data class LessonsRoute(val modelId: String, val name: String, val hasTest: Boolean)

@Serializable
data class SlidesRoute(val modelId: String, val name: String, val index: Int)

@Serializable
data class ChatRoute(val modelId: String, val documentId: String, val title: String)

@Serializable
data class ExamRoute(val modelId: String, val name: String)

/** EduX's own screens, from a tutor's lessons on: the Courses tab opens them from a subject's Lessons tab. */
fun NavGraphBuilder.eduxScreens(app: EduxContainer, nav: NavController) {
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
