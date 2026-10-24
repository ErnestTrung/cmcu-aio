package com.ernestnguyen.cmcu.elearning.ui

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.ernestnguyen.cmcu.elearning.ElearningContainer
import com.ernestnguyen.cmcu.elearning.data.ItemKind
import com.ernestnguyen.cmcu.elearning.data.OpenItem
import com.ernestnguyen.cmcu.elearning.data.kind
import com.ernestnguyen.cmcu.elearning.data.net.CourseDetail
import com.ernestnguyen.cmcu.elearning.data.net.Lesson
import com.ernestnguyen.cmcu.elearning.data.net.LessonItem
import com.ernestnguyen.cmcu.elearning.data.net.SITE_URL
import com.ernestnguyen.cmcu.elearning.data.tidyTitle
import kotlinx.serialization.Serializable

/** A lecture: slides with a recorded voiceover, played by the school's own player. */
@Serializable
data class ElearningLectureRoute(
    val courseCode: String,
    val courseId: Int,
    val courseTitle: String,
    val lessonId: Int,
    val itemId: String,
    val title: String,
    val completed: Boolean,
)

/** An article: the course material for a chapter, usually its slides as a PDF. */
@Serializable
data class ElearningMaterialRoute(
    val courseCode: String,
    val courseId: Int,
    val courseTitle: String,
    val lessonId: Int,
    val itemId: String,
    val title: String,
)

/** The website itself, for what the app doesn't show on its own: quizzes and exams above all. */
@Serializable
data class ElearningWebRoute(val url: String, val title: String, val exitBehavior: Int? = null)

/** The website's page for an item, which opens the course on it. */
fun learningUrl(courseCode: String, lessonId: Int, itemId: String): String =
    "$SITE_URL/learning/${courseCode.lowercase()}?lesson=$lessonId&item=$itemId"

val ElearningLectureRoute.item: OpenItem get() = OpenItem(courseId, courseTitle, itemId, title)

val ElearningMaterialRoute.item: OpenItem get() = OpenItem(courseId, courseTitle, itemId, title)

/** Lectures and material open in the app; everything else on the website. */
fun NavController.openElearningItem(course: CourseDetail, lesson: Lesson, item: LessonItem) {
    val title = item.title.tidyTitle()
    when (item.kind) {
        ItemKind.Lecture -> navigate(
            ElearningLectureRoute(course.code, course.id, course.title, lesson.lessonId, item.itemId, title, item.isCompleted || item.progress?.isCompleted == true),
        )
        ItemKind.Article -> navigate(ElearningMaterialRoute(course.code, course.id, course.title, lesson.lessonId, item.itemId, title))
        else -> {
            val quiz = item.kind == ItemKind.Quiz || item.kind == ItemKind.Assignment
            navigate(ElearningWebRoute(learningUrl(course.code, lesson.lessonId, item.itemId), title, item.exitBehavior.takeIf { quiz }))
        }
    }
}

/** E-Learning's own screens: the Courses tab opens them from a subject's E-Learning tab. */
fun NavGraphBuilder.elearningScreens(app: ElearningContainer, nav: NavController) {
    composable<ElearningLectureRoute> { entry ->
        val route = entry.toRoute<ElearningLectureRoute>()
        LectureScreen(
            app,
            route,
            onBack = { nav.popBackStack() },
            onOpenWebsite = { nav.navigate(ElearningWebRoute(learningUrl(route.courseCode, route.lessonId, route.itemId), route.title)) },
        )
    }
    composable<ElearningMaterialRoute> { entry ->
        val route = entry.toRoute<ElearningMaterialRoute>()
        MaterialScreen(
            app,
            route,
            onBack = { nav.popBackStack() },
            onOpenPage = { url, title -> nav.navigate(ElearningWebRoute(url, title)) },
            onOpenWebsite = { nav.navigate(ElearningWebRoute(learningUrl(route.courseCode, route.lessonId, route.itemId), route.title)) },
        )
    }
    composable<ElearningWebRoute> { entry ->
        ElearningWebScreen(app, entry.toRoute(), onBack = { nav.popBackStack() })
    }
}
