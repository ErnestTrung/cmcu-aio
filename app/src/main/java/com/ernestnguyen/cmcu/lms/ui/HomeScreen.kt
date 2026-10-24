package com.ernestnguyen.cmcu.lms.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ernestnguyen.cmcu.lms.LmsContainer
import com.ernestnguyen.cmcu.lms.data.courseTitle
import com.ernestnguyen.cmcu.lms.data.dateTimeLabel
import com.ernestnguyen.cmcu.lms.data.due
import com.ernestnguyen.cmcu.lms.data.net.Assignment
import com.ernestnguyen.cmcu.lms.data.net.Course
import com.ernestnguyen.cmcu.ui.common.ListBody
import com.ernestnguyen.cmcu.ui.common.ListViewModel
import com.ernestnguyen.cmcu.ui.theme.subjectTint
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class LmsHomeViewModel(app: LmsContainer) : ListViewModel<Course>("the LMS") {
    private val repo = app.repository
    val missing: StateFlow<List<Assignment>?> = repo.missing

    override suspend fun fetch(): List<Course> = coroutineScope {
        val missing = async { repo.refreshMissing() }
        repo.courses().also { missing.await() }
    }
}

/** The LMS tab's first screen: what's missing across every course, then the courses themselves. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LmsHomeScreen(
    app: LmsContainer,
    onOpenCourse: (Course) -> Unit,
    onOpenAssignment: (Assignment) -> Unit,
    onSignOut: () -> Unit,
) {
    val vm = viewModel { LmsHomeViewModel(app) }
    val state by vm.state.collectAsStateWithLifecycle()
    val missing by vm.missing.collectAsStateWithLifecycle()
    // Turning something in (on the website or in the app's LMS browser) takes it off the missing list.
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    // Colours follow the course rather than its row, like the Courses tab's subjects.
    val tints = remember(state.items) { state.items.map { it.id }.sorted().withIndex().associate { it.value to it.index } }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("LMS") },
                actions = {
                    IconButton(onClick = onSignOut) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign out")
                    }
                },
            )
        },
    ) { padding ->
        ListBody(
            state,
            vm::load,
            Modifier.padding(padding),
            empty = "",
            showRowsWhenEmpty = true,
            contentPadding = PaddingValues(bottom = 8.dp),
        ) {
            val missingList = missing.orEmpty()
            val now = Instant.now()
            item(key = "missing-header") {
                SectionHeader(if (missingList.isEmpty()) "Missing" else "Missing (${missingList.size})")
            }
            if (missingList.isEmpty()) {
                item(key = "nothing-missing") {
                    ListItem(
                        leadingContent = { Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        headlineContent = { Text("Nothing missing") },
                        supportingContent = { Text("Everything past its due date has been turned in.") },
                    )
                }
            }
            items(missingList, key = { "missing:${it.courseId}:${it.id}" }) { assignment ->
                MissingRow(assignment, now, onClick = { onOpenAssignment(assignment) })
            }
            item(key = "courses-header") { SectionHeader("Courses") }
            if (state.items.isEmpty()) {
                item(key = "no-courses") {
                    Text(
                        "You aren't in any courses on the LMS.",
                        Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(state.items, key = { "course:${it.id}" }) { course ->
                CourseCard(course, tint = subjectTint(tints[course.id] ?: 0), onClick = { onOpenCourse(course) })
            }
        }
    }
}

@Composable
private fun MissingRow(assignment: Assignment, now: Instant, onClick: () -> Unit) {
    val course = assignment.course?.name?.let(::courseTitle)
    val due = assignment.due?.let { "Due ${dateTimeLabel(it, now, ZoneId.systemDefault(), Locale.getDefault())}" }
    ListItem(
        leadingContent = {
            Icon(Icons.AutoMirrored.Filled.Assignment, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        },
        headlineContent = { Text(assignment.name ?: "Untitled assignment", maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = listOfNotNull(course, due).takeIf { it.isNotEmpty() }?.let { lines ->
            { Text(lines.joinToString("\n"), maxLines = 2, overflow = TextOverflow.Ellipsis) }
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun CourseCard(course: Course, tint: Color, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = tint, contentColor = MaterialTheme.colorScheme.onSurface),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(course.title, style = MaterialTheme.typography.titleMedium)
            course.courseCode?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

val Course.title: String get() = courseTitle(originalName ?: shortName ?: courseCode ?: "Course $id")
