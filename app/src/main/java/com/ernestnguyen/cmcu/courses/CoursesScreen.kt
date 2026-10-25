package com.ernestnguyen.cmcu.courses

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ernestnguyen.cmcu.AppContainer
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.edux.data.Session as EduxSession
import com.ernestnguyen.cmcu.edux.data.net.Subject
import com.ernestnguyen.cmcu.elearning.data.ElearningSession
import com.ernestnguyen.cmcu.elearning.data.net.ElearningCourse
import com.ernestnguyen.cmcu.lms.data.LmsSession
import com.ernestnguyen.cmcu.lms.data.net.Assignment
import com.ernestnguyen.cmcu.lms.data.net.Course
import com.ernestnguyen.cmcu.lms.ui.MissingRow
import com.ernestnguyen.cmcu.lms.ui.SectionHeader
import com.ernestnguyen.cmcu.ui.common.ListBody
import com.ernestnguyen.cmcu.ui.common.Loadable
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.resolve
import com.ernestnguyen.cmcu.ui.common.unreachable
import com.ernestnguyen.cmcu.ui.common.userText
import com.ernestnguyen.cmcu.ui.theme.subjectTint
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.Instant

/** Every site's list. A site that fails to load keeps the list it had, with the reason beside it. */
data class CoursesState(
    val edux: List<Subject> = emptyList(),
    val lms: List<Course> = emptyList(),
    val elearning: List<ElearningCourse> = emptyList(),
    val loading: Boolean = true,
    val eduxError: UiText? = null,
    val lmsError: UiText? = null,
    val elearningError: UiText? = null,
) {
    val subjects: List<CourseSubject> = mergeSubjects(edux, lms, elearning)
}

class CoursesViewModel(private val app: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(CoursesState())
    val state: StateFlow<CoursesState> = _state

    val missing: StateFlow<List<Assignment>?> = app.lms.repository.missing
    val hiddenIds: StateFlow<Set<String>> = app.hiddenSubjects.ids

    fun isHidden(subject: CourseSubject, ids: Set<String>) = app.hiddenSubjects.isHidden(subject, ids)

    fun setHidden(subject: CourseSubject, hidden: Boolean) = app.hiddenSubjects.setHidden(subject, hidden)

    fun load() = load(quietly = false)

    /** Loads the first time; after that refreshes behind the current rows, e.g. on returning to the screen. */
    fun refresh() = load(quietly = _state.value.edux.isNotEmpty() || _state.value.lms.isNotEmpty() || _state.value.elearning.isNotEmpty())

    private fun load(quietly: Boolean) {
        if (!quietly) _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            // A site that isn't signed in contributes nothing, rather than a stale list.
            val eduxSignedIn = app.edux.session.state.value is EduxSession.State.SignedIn
            val lmsSignedIn = app.lms.session.state.value is LmsSession.State.SignedIn
            val elearningSignedIn = app.elearning.session.state.value is ElearningSession.State.SignedIn
            val (edux, lms, elearning) = coroutineScope {
                val edux = async { if (eduxSignedIn) site(R.string.site_edux) { app.edux.repository.joinedSubjects() } else SiteResult(emptyList()) }
                val lms = async {
                    if (!lmsSignedIn) return@async SiteResult(emptyList())
                    site(R.string.site_lms) {
                        coroutineScope {
                            val missing = async { app.lms.repository.refreshMissing() }
                            app.lms.repository.courses().also { missing.await() }
                        }
                    }
                }
                val elearning = async { if (elearningSignedIn) site(R.string.site_elearning) { app.elearning.repository.courses() } else SiteResult(emptyList()) }
                Triple(edux.await(), lms.await(), elearning.await())
            }
            _state.update {
                it.copy(
                    edux = edux.items ?: it.edux,
                    lms = lms.items ?: it.lms,
                    elearning = elearning.items ?: it.elearning,
                    eduxError = edux.error,
                    lmsError = lms.error,
                    elearningError = elearning.error,
                    loading = false,
                )
            }
        }
    }

    private class SiteResult<T>(val items: List<T>?, val error: UiText? = null)

    private suspend fun <T> site(@StringRes name: Int, fetch: suspend () -> List<T>): SiteResult<T> = try {
        SiteResult(fetch())
    } catch (e: IOException) {
        SiteResult(null, e.userText(unreachable(name)))
    }
}

/** The Courses tab's first screen: what's missing on the LMS, then every subject from EduX, the LMS and E-Learning. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoursesScreen(
    app: AppContainer,
    eduxSignedIn: Boolean,
    lmsSignedIn: Boolean,
    elearningSignedIn: Boolean,
    /** Sites the student skipped signing in to, as `site_*` strings. */
    skippedSites: List<Int>,
    onSignIn: () -> Unit,
    onOpenSubject: (CourseSubject) -> Unit,
    onOpenAssignment: (Assignment) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val vm = viewModel { CoursesViewModel(app) }
    val state by vm.state.collectAsStateWithLifecycle()
    val missing by vm.missing.collectAsStateWithLifecycle()
    val hiddenIds by vm.hiddenIds.collectAsStateWithLifecycle()
    // Also reloads when a site signs in: its subjects join the list.
    LifecycleResumeEffect(eduxSignedIn, lmsSignedIn, elearningSignedIn) {
        vm.refresh()
        onPauseOrDispose { }
    }
    // Choosing mode lists every subject, hidden ones too, with a box to tick for the ones to show.
    var choosing by rememberSaveable { mutableStateOf(false) }
    BackHandler(choosing) { choosing = false }

    val subjects = state.subjects
    // Colours follow the subject rather than its row, so hiding one doesn't recolour the rest.
    val tints = remember(subjects) { subjects.map { it.key }.sorted().withIndex().associate { it.value to it.index } }
    val hiddenCount = subjects.count { vm.isHidden(it, hiddenIds) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (choosing) R.string.courses_choose_title else R.string.courses_title)) },
                actions = {
                    if (choosing) {
                        TextButton(onClick = { choosing = false }) { Text(stringResource(R.string.common_done)) }
                    } else {
                        if (subjects.isNotEmpty()) {
                            IconButton(onClick = { choosing = true }) {
                                Icon(Icons.Filled.VisibilityOff, contentDescription = stringResource(R.string.courses_hide))
                            }
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings_title))
                        }
                    }
                },
            )
        },
    ) { padding ->
        val errors = listOfNotNull(
            state.eduxError?.let { "EduX: ${it.resolve()}" },
            state.lmsError?.let { "LMS: ${it.resolve()}" },
            state.elearningError?.let { "E-Learning: ${it.resolve()}" },
        )
        ListBody(
            Loadable(subjects, state.loading, errors.joinToString("\n\n").ifEmpty { null }?.let(UiText::Raw)),
            vm::load,
            Modifier.padding(padding),
            empty = "",
            showRowsWhenEmpty = true,
            contentPadding = PaddingValues(bottom = 8.dp),
        ) {
            for (site in skippedSites) {
                item(key = "skipped:$site") {
                    Banner(stringResource(R.string.courses_not_signed_in, stringResource(site)), stringResource(R.string.courses_sign_in), onSignIn)
                }
            }
            for (error in errors) {
                item(key = "error:$error") { Banner(error, stringResource(R.string.common_try_again), vm::load) }
            }

            val showMissing = lmsSignedIn && !choosing && missing != null
            if (showMissing) {
                val missingList = missing.orEmpty()
                val now = Instant.now()
                item(key = "missing-header") {
                    SectionHeader(
                        if (missingList.isEmpty()) stringResource(R.string.courses_missing)
                        else stringResource(R.string.courses_missing_count, missingList.size),
                    )
                }
                if (missingList.isEmpty()) {
                    item(key = "nothing-missing") {
                        ListItem(
                            leadingContent = { Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                            headlineContent = { Text(stringResource(R.string.courses_nothing_missing)) },
                            supportingContent = { Text(stringResource(R.string.courses_nothing_missing_detail)) },
                        )
                    }
                }
                items(missingList, key = { "missing:${it.courseId}:${it.id}" }) { assignment ->
                    MissingRow(assignment, now, onClick = { onOpenAssignment(assignment) })
                }
                item(key = "subjects-header") { SectionHeader(stringResource(R.string.courses_subjects)) }
            }

            val shown = if (choosing) subjects else subjects.filterNot { vm.isHidden(it, hiddenIds) }
            if (shown.isEmpty()) {
                item(key = "no-subjects") {
                    Text(
                        stringResource(if (subjects.isEmpty()) R.string.courses_no_subjects else R.string.courses_all_hidden),
                        Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(shown, key = { "subject:${it.key}" }) { subject ->
                val hidden = vm.isHidden(subject, hiddenIds)
                SubjectCard(
                    subject,
                    tint = subjectTint(tints[subject.key] ?: 0),
                    choosing = choosing,
                    hidden = hidden,
                    onClick = { if (choosing) vm.setHidden(subject, !hidden) else onOpenSubject(subject) },
                )
            }
            if (!choosing && hiddenCount > 0) {
                item(key = "hidden") {
                    Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                        TextButton(onClick = { choosing = true }) {
                            Text(pluralStringResource(R.plurals.courses_hidden_count, hiddenCount, hiddenCount))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubjectCard(subject: CourseSubject, tint: Color, choosing: Boolean, hidden: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = tint, contentColor = MaterialTheme.colorScheme.onSurface),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).alpha(if (choosing && hidden) 0.5f else 1f),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 14.dp, end = 8.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(subject.name, style = MaterialTheme.typography.titleMedium)
                subject.code?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (subject.onEdux) SiteTag(Icons.Filled.School, "EduX")
                    if (subject.onLms) SiteTag(Icons.AutoMirrored.Filled.Assignment, "LMS")
                    if (subject.onElearning) SiteTag(Icons.Filled.Slideshow, "E-Learning")
                }
            }
            // The card takes the tap, so the box only shows the state.
            if (choosing) Checkbox(checked = !hidden, onCheckedChange = null)
        }
    }
}

/** Says a subject is on a site: the same icons as the site's tabs used to have. */
@Composable
private fun SiteTag(icon: ImageVector, site: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, contentDescription = null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(site, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Banner(message: String, action: String, onAction: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}
