package com.ernestnguyen.cmcu.lms.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.courses.subjectName
import com.ernestnguyen.cmcu.lms.LmsContainer
import com.ernestnguyen.cmcu.lms.data.LmsLink
import com.ernestnguyen.cmcu.lms.data.courseTitle
import com.ernestnguyen.cmcu.lms.data.dateTimeLabel
import com.ernestnguyen.cmcu.lms.data.due
import com.ernestnguyen.cmcu.lms.data.instant
import com.ernestnguyen.cmcu.lms.data.link
import com.ernestnguyen.cmcu.lms.data.net.Assignment
import com.ernestnguyen.cmcu.lms.data.net.Module
import com.ernestnguyen.cmcu.lms.data.net.ModuleItem
import com.ernestnguyen.cmcu.lms.data.points
import com.ernestnguyen.cmcu.lms.data.sections
import com.ernestnguyen.cmcu.lms.data.status
import com.ernestnguyen.cmcu.ui.common.ListViewModel
import com.ernestnguyen.cmcu.ui.common.LoadingLogo
import com.ernestnguyen.cmcu.ui.common.appLocale
import com.ernestnguyen.cmcu.ui.common.resolve
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.Instant
import java.time.ZoneId

/** A module and the course it's from, which its items' links need. */
data class CourseModule(val courseId: String, val module: Module)

/** The modules of every LMS course a subject has (normally one). */
class ModulesViewModel(app: LmsContainer, private val courseIds: List<String>) : ListViewModel<CourseModule>(R.string.site_lms) {
    private val repo = app.repository

    override suspend fun fetch() = coroutineScope {
        courseIds.map { id -> async { repo.modules(id).map { CourseModule(id, it) } } }.awaitAll().flatten()
    }
}

class CourseAssignmentsViewModel(app: LmsContainer, private val courseIds: List<String>) : ListViewModel<Assignment>(R.string.site_lms) {
    private val repo = app.repository

    override suspend fun fetch() = coroutineScope {
        courseIds.map { id -> async { repo.assignments(id).map { it.copy(courseId = id) } } }.awaitAll().flatten()
    }
}

/** The website's modules page: each module's name, then its files, pages, assignments and links. */
fun LazyListScope.moduleRows(modules: List<CourseModule>, now: Instant, opener: LmsOpener) {
    for ((courseId, module) in modules) {
        item(key = "module:$courseId:${module.id}") {
            SectionHeader(if (module.state == "locked") stringResource(R.string.lms_module_locked, module.name.orEmpty()) else module.name.orEmpty())
        }
        val items = module.items.orEmpty()
        if (items.isEmpty()) {
            item(key = "module-empty:$courseId:${module.id}") {
                Text(
                    stringResource(R.string.lms_module_empty),
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(items, key = { "item:$courseId:${module.id}:${it.id}" }) { item ->
            ModuleItemRow(item, courseId, now, opener)
        }
    }
}

/** Assignments in the website's sections: missing, upcoming, undated, past. */
fun LazyListScope.assignmentRows(assignments: List<Assignment>, now: Instant, onOpen: (Assignment) -> Unit) {
    for ((section, list) in assignments.sections(now)) {
        item(key = "section:$section") { SectionHeader(stringResource(section.title)) }
        items(list, key = { "assignment:${it.courseId}:${it.id}" }) { assignment ->
            AssignmentRow(assignment, now, onClick = { onOpen(assignment) })
        }
    }
}

/** A missing assignment, with the course it's for since the list spans every course. */
@Composable
fun MissingRow(assignment: Assignment, now: Instant, onClick: () -> Unit) {
    val course = assignment.course?.name?.let { subjectName(courseTitle(it)) }
    val due = assignment.due?.let { stringResource(R.string.lms_due, dateTimeLabel(it, now, ZoneId.systemDefault(), appLocale()).resolve()) }
    ListItem(
        leadingContent = {
            Icon(Icons.AutoMirrored.Filled.Assignment, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        },
        headlineContent = { Text(assignment.name ?: stringResource(R.string.lms_untitled_assignment), maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = listOfNotNull(course, due).takeIf { it.isNotEmpty() }?.let { lines ->
            { Text(lines.joinToString("\n"), maxLines = 2, overflow = TextOverflow.Ellipsis) }
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun ModuleItemRow(item: ModuleItem, courseId: String, now: Instant, opener: LmsOpener) {
    val indent = Modifier.padding(start = (item.indent.coerceIn(0, 5) * 16).dp)
    if (item.type == "SubHeader") {
        Text(
            item.title.orEmpty(),
            style = MaterialTheme.typography.labelLarge,
            modifier = indent.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp),
        )
        return
    }
    val link = item.link(courseId)
    val locked = item.details?.lockedForUser == true
    val due = instant(item.details?.dueAt)?.let { stringResource(R.string.lms_due, dateTimeLabel(it, now, ZoneId.systemDefault(), appLocale()).resolve()) }
    val downloading = link is LmsLink.File && link.fileId in opener.downloading
    ListItem(
        leadingContent = { Icon(itemIcon(item), contentDescription = item.type) },
        headlineContent = { Text(item.title ?: stringResource(R.string.lms_untitled), maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = when {
            locked -> ({ Text(stringResource(R.string.lms_locked)) })
            due != null -> ({ Text(due) })
            else -> null
        },
        trailingContent = when {
            downloading -> ({ LoadingLogo(Modifier.size(24.dp)) })
            locked -> ({ Icon(Icons.Filled.Lock, contentDescription = null) })
            link is LmsLink.External -> ({ Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = stringResource(R.string.lms_opens_in_browser)) })
            else -> null
        },
        modifier = Modifier.clickable(enabled = link != null) { link?.let { opener.open(it, item.title.orEmpty()) } }.then(indent),
    )
}

@Composable
private fun AssignmentRow(assignment: Assignment, now: Instant, onClick: () -> Unit) {
    val due = assignment.due?.let { stringResource(R.string.lms_due, dateTimeLabel(it, now, ZoneId.systemDefault(), appLocale()).resolve()) }
    val points = assignment.pointsPossible?.takeIf { it > 0 }?.let { stringResource(R.string.lms_points_short, it.points()) }
    val status = assignment.status()
    ListItem(
        headlineContent = { Text(assignment.name ?: stringResource(R.string.lms_untitled_assignment), maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = listOfNotNull(due, points).takeIf { it.isNotEmpty() }?.let { parts ->
            { Text(parts.joinToString(" · ")) }
        },
        trailingContent = status?.let { { StatusChip(it) } },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

private fun itemIcon(item: ModuleItem): ImageVector = when (item.type) {
    "File" -> fileIcon(item.title.orEmpty())
    "Page" -> Icons.AutoMirrored.Filled.Article
    "Assignment" -> Icons.AutoMirrored.Filled.Assignment
    "Quiz" -> Icons.Filled.Quiz
    "Discussion" -> Icons.Filled.Forum
    "ExternalUrl" -> Icons.Filled.Link
    "ExternalTool" -> Icons.Filled.Extension
    else -> Icons.Filled.Description
}

private fun fileIcon(name: String): ImageVector = when (name.substringAfterLast('.', "").lowercase()) {
    "pdf" -> Icons.Filled.PictureAsPdf
    "ppt", "pptx", "key", "odp" -> Icons.Filled.Slideshow
    "doc", "docx", "odt", "txt", "rtf" -> Icons.Filled.Description
    "xls", "xlsx", "csv", "ods" -> Icons.Filled.TableChart
    "zip", "rar", "7z", "tar", "gz" -> Icons.Filled.FolderZip
    "png", "jpg", "jpeg", "gif", "webp", "bmp", "svg" -> Icons.Filled.Image
    "mp4", "mov", "mkv", "webm", "avi" -> Icons.Filled.Movie
    else -> Icons.AutoMirrored.Filled.InsertDriveFile
}
