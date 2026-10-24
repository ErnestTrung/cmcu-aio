package com.ernestnguyen.cmcu.elearning.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Poll
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ernestnguyen.cmcu.elearning.ElearningContainer
import com.ernestnguyen.cmcu.elearning.data.ItemKind
import com.ernestnguyen.cmcu.elearning.data.ItemStatus
import com.ernestnguyen.cmcu.elearning.data.Lock
import com.ernestnguyen.cmcu.elearning.data.isRealDate
import com.ernestnguyen.cmcu.elearning.data.itemStatus
import com.ernestnguyen.cmcu.elearning.data.kind
import com.ernestnguyen.cmcu.elearning.data.lock
import com.ernestnguyen.cmcu.elearning.data.net.CourseDetail
import com.ernestnguyen.cmcu.elearning.data.net.Lesson
import com.ernestnguyen.cmcu.elearning.data.net.LessonItem
import com.ernestnguyen.cmcu.elearning.data.tidyTitle
import com.ernestnguyen.cmcu.lms.data.dateTimeLabel
import com.ernestnguyen.cmcu.lms.data.points
import com.ernestnguyen.cmcu.lms.ui.SectionHeader
import com.ernestnguyen.cmcu.ui.common.ListViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToLong

/** The outline of every E-Learning course a subject has (normally one). */
class OutlineViewModel(app: ElearningContainer, private val courseCodes: List<String>) : ListViewModel<CourseDetail>("E-Learning") {
    private val repo = app.repository

    override suspend fun fetch() = coroutineScope { courseCodes.map { async { repo.course(it) } }.awaitAll() }
}

/**
 * The website's course outline: each week's lessons and their lectures, material and quizzes,
 * with how far the student is through each and what's still locked. Tapping a locked item
 * says why instead of opening it.
 */
fun LazyListScope.outlineRows(
    courses: List<CourseDetail>,
    email: String?,
    now: Instant,
    onOpen: (CourseDetail, Lesson, LessonItem) -> Unit,
    onLocked: (String) -> Unit,
) {
    val zone = ZoneId.systemDefault()
    for (course in courses) {
        item(key = "course:${course.id}") { CourseProgress(course, showTitle = courses.size > 1) }
        for (section in course.sections.filter { it.isPublished }) {
            item(key = "section:${course.id}:${section.sectionId}") { SectionHeader(section.title.tidyTitle()) }
            for (lesson in section.lessons.filter { it.isPublished }) {
                val items = lesson.items.filter { it.isPublished }
                val title = lesson.title.tidyTitle()
                // A lesson that's only one item of the same name doesn't need its own heading.
                if (items.isEmpty() || items.singleOrNull()?.title?.tidyTitle() != title) {
                    item(key = "lesson:${course.id}:${lesson.lessonId}") { LessonHeading(title, note = items.isEmpty()) }
                }
                items(items, key = { "item:${course.id}:${it.itemId}" }) { item ->
                    val lock = if (course.isLocked) null else course.lock(section, item, email, now, zone)
                    val status = itemStatus(section, item, email, now, zone)
                    val lockReason = when {
                        course.isLocked -> "This course is locked"
                        lock != null -> lockLabel(lock, now, zone)
                        else -> null
                    }
                    ItemRow(
                        item,
                        status = lockReason ?: status?.let { statusLabel(it, now, zone) },
                        locked = lockReason != null,
                        onClick = { if (lockReason != null) onLocked(lockReason) else onOpen(course, lesson, item) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CourseProgress(course: CourseDetail, showTitle: Boolean) {
    val percent = course.progress.coerceIn(0.0, 100.0)
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (showTitle) Text(course.title, style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LinearProgressIndicator(progress = { (percent / 100).toFloat() }, Modifier.weight(1f))
            Text("${percent.toInt()}% done", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun LessonHeading(title: String, note: Boolean) {
    Text(
        title,
        style = if (note) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.labelLarge,
        color = if (note) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun ItemRow(item: LessonItem, status: String?, locked: Boolean, onClick: () -> Unit) {
    val done = item.isCompleted || item.progress?.isCompleted == true
    ListItem(
        leadingContent = { Icon(itemIcon(item.kind), contentDescription = null) },
        headlineContent = { Text(item.title.tidyTitle(), maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = status?.let { { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) } },
        trailingContent = when {
            locked -> ({ Icon(Icons.Filled.Lock, contentDescription = "Locked") })
            done && item.hasGrading -> ({ Icon(Icons.Filled.CheckCircle, contentDescription = "Done", tint = MaterialTheme.colorScheme.primary) })
            else -> null
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

private fun itemIcon(kind: ItemKind): ImageVector = when (kind) {
    ItemKind.Lecture -> Icons.Filled.Slideshow
    ItemKind.Article -> Icons.AutoMirrored.Filled.Article
    ItemKind.Quiz -> Icons.Filled.Quiz
    ItemKind.Assignment -> Icons.AutoMirrored.Filled.Assignment
    ItemKind.Video -> Icons.Filled.Movie
    ItemKind.Survey -> Icons.Filled.Poll
    else -> Icons.Filled.Description
}

private fun statusLabel(status: ItemStatus, now: Instant, zone: ZoneId): String = when (status) {
    ItemStatus.Completed -> "Done"
    is ItemStatus.InProgress -> "${status.percent}% watched"
    ItemStatus.NotStarted -> "Not started"
    is ItemStatus.Scored -> "Score ${status.score.rounded()}/${status.outOf.rounded()}"
    ItemStatus.ScoreHidden -> "Submitted, score not out yet"
    ItemStatus.Grading -> "Submitted, waiting to be marked"
    ItemStatus.Rejected -> "Submission rejected"
    is ItemStatus.NotSubmitted -> status.due?.let { "Due ${label(it, now, zone)}" } ?: "Not submitted"
    is ItemStatus.Opens -> "Opens ${label(status.at, now, zone)}"
    ItemStatus.Overdue -> "Overdue"
}

private fun lockLabel(lock: Lock, now: Instant, zone: ZoneId): String = when (lock) {
    is Lock.Prerequisites -> "Finish ${lock.sections.joinToString(", ")} first"
    Lock.Sequence -> "Finish the one before it first"
    is Lock.NotYetOpen -> lock.opens?.takeIf { it.isRealDate(zone) }?.let { "Opens ${label(it, now, zone)}" } ?: "Not open yet"
    is Lock.Closed -> lock.closed?.takeIf { it.isRealDate(zone) }?.let { "Closed ${label(it, now, zone)}" } ?: "Closed"
}

private fun label(at: Instant, now: Instant, zone: ZoneId) = dateTimeLabel(at, now, zone, Locale.getDefault())

/** Scores come out of the API as 9.200000000000003; the website rounds them to two places. */
private fun Double.rounded(): String = ((this * 100).roundToLong() / 100.0).points()
