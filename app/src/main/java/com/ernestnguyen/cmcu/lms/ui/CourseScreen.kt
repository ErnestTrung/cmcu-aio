package com.ernestnguyen.cmcu.lms.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ernestnguyen.cmcu.lms.LmsContainer
import com.ernestnguyen.cmcu.lms.data.LmsLink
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
import com.ernestnguyen.cmcu.ui.common.ListBody
import com.ernestnguyen.cmcu.ui.common.ListViewModel
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class ModulesViewModel(app: LmsContainer, private val courseId: String) : ListViewModel<Module>("the LMS") {
    private val repo = app.repository

    override suspend fun fetch() = repo.modules(courseId)
}

class CourseAssignmentsViewModel(app: LmsContainer, private val courseId: String) : ListViewModel<Assignment>("the LMS") {
    private val repo = app.repository

    override suspend fun fetch() = repo.assignments(courseId)
}

/** One course: its material (the website's modules) and its assignments, a tab each. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LmsCourseScreen(app: LmsContainer, route: LmsCourseRoute, onBack: () -> Unit, onNavigate: (LmsLink, String) -> Unit) {
    val modulesVm = viewModel { ModulesViewModel(app, route.courseId) }
    val assignmentsVm = viewModel { CourseAssignmentsViewModel(app, route.courseId) }
    val modules by modulesVm.state.collectAsStateWithLifecycle()
    val assignments by assignmentsVm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val opener = rememberLmsOpener(app, snackbar, onNavigate)
    // Statuses change while the student is away, turning something in on the website say.
    LifecycleResumeEffect(Unit) {
        modulesVm.refresh()
        assignmentsVm.refresh()
        onPauseOrDispose { }
    }

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var tabSettled by rememberSaveable { mutableStateOf(false) }
    // Not every course puts material on the LMS: one with only assignments opens on those.
    LaunchedEffect(modules.loading, assignments.loading) {
        if (tabSettled || modules.loading || assignments.loading) return@LaunchedEffect
        if (modules.items.isEmpty() && assignments.items.isNotEmpty()) tab = 1
        tabSettled = true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(route.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            PrimaryTabRow(selectedTabIndex = tab) {
                val materialCount = modules.items.sumOf { m -> m.items.orEmpty().count { it.type != "SubHeader" } }
                Tab(
                    selected = tab == 0,
                    onClick = { tab = 0; tabSettled = true },
                    text = { Text(if (modules.loading && modules.items.isEmpty()) "Material" else "Material ($materialCount)") },
                )
                Tab(
                    selected = tab == 1,
                    onClick = { tab = 1; tabSettled = true },
                    text = {
                        Text(if (assignments.loading && assignments.items.isEmpty()) "Assignments" else "Assignments (${assignments.items.size})")
                    },
                )
            }
            val now = Instant.now()
            if (tab == 0) {
                ListBody(modules, modulesVm::load, Modifier.weight(1f), empty = "This course has no material on the LMS.") {
                    moduleRows(modules.items, route.courseId, now, opener)
                }
            } else {
                ListBody(assignments, assignmentsVm::load, Modifier.weight(1f), empty = "This course has no assignments on the LMS.") {
                    for ((section, list) in assignments.items.sections(now)) {
                        item(key = "section:$section") { SectionHeader(section) }
                        items(list, key = { "assignment:${it.id}" }) { assignment ->
                            AssignmentRow(assignment, now) {
                                onNavigate(LmsLink.Assignment(route.courseId, assignment.id), assignment.name.orEmpty())
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.moduleRows(modules: List<Module>, courseId: String, now: Instant, opener: LmsOpener) {
    for (module in modules) {
        item(key = "module:${module.id}") {
            SectionHeader(if (module.state == "locked") "${module.name.orEmpty()} (locked)" else module.name.orEmpty())
        }
        val items = module.items.orEmpty()
        if (items.isEmpty()) {
            item(key = "module-empty:${module.id}") {
                Text(
                    "Nothing in this module yet.",
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(items, key = { "item:${module.id}:${it.id}" }) { item ->
            ModuleItemRow(item, courseId, now, opener)
        }
    }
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
    val due = instant(item.details?.dueAt)?.let { "Due ${dateTimeLabel(it, now, ZoneId.systemDefault(), Locale.getDefault())}" }
    val downloading = link is LmsLink.File && link.fileId in opener.downloading
    ListItem(
        leadingContent = { Icon(itemIcon(item), contentDescription = item.type) },
        headlineContent = { Text(item.title ?: "Untitled", maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = when {
            locked -> ({ Text("Locked") })
            due != null -> ({ Text(due) })
            else -> null
        },
        trailingContent = when {
            downloading -> ({ CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) })
            locked -> ({ Icon(Icons.Filled.Lock, contentDescription = null) })
            link is LmsLink.External -> ({ Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Opens in your browser") })
            else -> null
        },
        modifier = Modifier.clickable(enabled = link != null) { link?.let { opener.open(it, item.title.orEmpty()) } }.then(indent),
    )
}

@Composable
private fun AssignmentRow(assignment: Assignment, now: Instant, onClick: () -> Unit) {
    val due = assignment.due?.let { "Due ${dateTimeLabel(it, now, ZoneId.systemDefault(), Locale.getDefault())}" }
    val points = assignment.pointsPossible?.takeIf { it > 0 }?.let { "${it.points()} pts" }
    val status = assignment.status()
    ListItem(
        headlineContent = { Text(assignment.name ?: "Untitled assignment", maxLines = 2, overflow = TextOverflow.Ellipsis) },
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
