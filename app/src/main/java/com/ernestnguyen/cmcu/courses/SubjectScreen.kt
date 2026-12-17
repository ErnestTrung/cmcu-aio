package com.ernestnguyen.cmcu.courses

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ernestnguyen.cmcu.AppContainer
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.edux.data.Session as EduxSession
import com.ernestnguyen.cmcu.edux.data.net.TutorModel
import com.ernestnguyen.cmcu.edux.ui.tutors.TutorsViewModel
import com.ernestnguyen.cmcu.edux.ui.tutors.tutorRows
import com.ernestnguyen.cmcu.elearning.data.ElearningSession
import com.ernestnguyen.cmcu.elearning.data.net.CourseDetail
import com.ernestnguyen.cmcu.elearning.data.net.Lesson
import com.ernestnguyen.cmcu.elearning.data.net.LessonItem
import com.ernestnguyen.cmcu.elearning.ui.OutlineViewModel
import com.ernestnguyen.cmcu.elearning.ui.outlineRows
import com.ernestnguyen.cmcu.lms.data.LmsLink
import com.ernestnguyen.cmcu.lms.data.LmsSession
import com.ernestnguyen.cmcu.lms.ui.CourseAssignmentsViewModel
import com.ernestnguyen.cmcu.lms.ui.ModulesViewModel
import com.ernestnguyen.cmcu.lms.ui.assignmentRows
import com.ernestnguyen.cmcu.lms.ui.moduleRows
import com.ernestnguyen.cmcu.lms.ui.rememberLmsOpener
import com.ernestnguyen.cmcu.ui.common.ListBody
import com.ernestnguyen.cmcu.ui.common.Loadable
import com.ernestnguyen.cmcu.ui.common.MessageState
import com.ernestnguyen.cmcu.ui.common.resolve
import kotlinx.coroutines.launch
import java.time.Instant

private enum class SubjectTab(@param:StringRes val label: Int) {
    /** EduX's AI tutors and their slides. */
    Lessons(R.string.subject_tab_lessons),

    /** The E-Learning course's outline: its lectures, material and quizzes. Only shown for subjects on E-Learning. */
    Elearning(R.string.subject_tab_elearning),

    /** The LMS course's modules. */
    Material(R.string.subject_tab_material),

    /** The LMS course's assignments. */
    Assignments(R.string.subject_tab_assignments),
}

/** Loaded, and nothing in it: the tab has nothing to show. A failed load stays open so the error and retry show. */
private val Loadable<*>?.hasNothing: Boolean get() = this == null || (!loading && error == null && items.isEmpty())

/**
 * One subject, its EduX lessons, E-Learning course and LMS material and assignments a tab each. A
 * tab the subject has nothing in (not on that site at all, or nothing there yet) is greyed out;
 * E-Learning's only shows for subjects on it, since few are.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubjectScreen(
    app: AppContainer,
    route: SubjectRoute,
    onBack: () -> Unit,
    onOpenTutor: (TutorModel) -> Unit,
    onNavigate: (LmsLink, String) -> Unit,
    onOpenElearningItem: (CourseDetail, Lesson, LessonItem) -> Unit,
) {
    val eduxState by app.edux.session.state.collectAsStateWithLifecycle()
    val lmsState by app.lms.session.state.collectAsStateWithLifecycle()
    val elearningState by app.elearning.session.state.collectAsStateWithLifecycle()
    val eduxIds = route.eduxIds.takeIf { eduxState is EduxSession.State.SignedIn }.orEmpty()
    val lmsIds = route.lmsIds.takeIf { lmsState is LmsSession.State.SignedIn }.orEmpty()
    val elearningCodes = route.elearningCodes.takeIf { elearningState is ElearningSession.State.SignedIn }.orEmpty()

    // Every tab loads up front, so the ones with nothing in them can be greyed out straight away.
    val tutorsVm = if (eduxIds.isNotEmpty()) viewModel { TutorsViewModel(app.edux, eduxIds) } else null
    val outlineVm = if (elearningCodes.isNotEmpty()) viewModel { OutlineViewModel(app.elearning, elearningCodes) } else null
    val modulesVm = if (lmsIds.isNotEmpty()) viewModel { ModulesViewModel(app.lms, lmsIds) } else null
    val assignmentsVm = if (lmsIds.isNotEmpty()) viewModel { CourseAssignmentsViewModel(app.lms, lmsIds) } else null
    val tutors = tutorsVm?.state?.collectAsStateWithLifecycle()?.value
    val progress = tutorsVm?.progress?.collectAsStateWithLifecycle()?.value.orEmpty()
    val tests = tutorsVm?.tests?.collectAsStateWithLifecycle()?.value.orEmpty()
    val outline = outlineVm?.state?.collectAsStateWithLifecycle()?.value
    val modules = modulesVm?.state?.collectAsStateWithLifecycle()?.value
    val assignments = assignmentsVm?.state?.collectAsStateWithLifecycle()?.value
    val missing by app.lms.repository.missing.collectAsStateWithLifecycle()
    val missingHere = missing.orEmpty().count { it.courseId in lmsIds }
    // Slides passed, lectures watched and assignments turned in while away should show on coming back.
    LifecycleResumeEffect(tutorsVm, outlineVm, modulesVm, assignmentsVm) {
        tutorsVm?.refresh()
        outlineVm?.refresh()
        modulesVm?.refresh()
        assignmentsVm?.refresh()
        onPauseOrDispose { }
    }

    val tabs = SubjectTab.entries.filter { it != SubjectTab.Elearning || route.elearningCodes.isNotEmpty() }
    val open = mapOf(
        SubjectTab.Lessons to !tutors.hasNothing,
        SubjectTab.Elearning to !outline.hasNothing,
        SubjectTab.Material to !modules.hasNothing,
        SubjectTab.Assignments to !assignments.hasNothing,
    )
    var tab by rememberSaveable { mutableStateOf(tabs.firstOrNull { open[it] == true } ?: SubjectTab.Lessons) }
    // Off a tab that turned out empty, onto the first one with something in it.
    LaunchedEffect(open) {
        if (open[tab] != true) tabs.firstOrNull { open[it] == true }?.let { tab = it }
    }

    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val opener = rememberLmsOpener(app.lms, snackbar, onNavigate)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(subjectName(route.name), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back)) }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            val colors = MaterialTheme.colorScheme
            val tabRow: @Composable () -> Unit = {
                for (option in tabs) {
                    val enabled = open[option] == true
                    Tab(
                        selected = tab == option,
                        onClick = { tab = option },
                        enabled = enabled,
                        selectedContentColor = colors.primary,
                        unselectedContentColor = if (enabled) colors.onSurfaceVariant else colors.onSurface.copy(alpha = 0.38f),
                        text = {
                            if (option == SubjectTab.Assignments && missingHere > 0) {
                                BadgedBox(badge = { Badge { Text("$missingHere") } }) { Text(stringResource(option.label), maxLines = 1) }
                            } else {
                                Text(stringResource(option.label), maxLines = 1)
                            }
                        },
                    )
                }
            }
            // Four labels don't fit across a phone, so with E-Learning's tab the row scrolls instead.
            if (tabs.size > 3) {
                PrimaryScrollableTabRow(selectedTabIndex = tabs.indexOf(tab), edgePadding = 0.dp) { tabRow() }
            } else {
                PrimaryTabRow(selectedTabIndex = tabs.indexOf(tab)) { tabRow() }
            }
            val now = Instant.now()
            when {
                open.values.none { it } -> MessageState(stringResource(R.string.subject_nothing, subjectName(route.name)))
                tab == SubjectTab.Lessons && tutorsVm != null && tutors != null ->
                    ListBody(tutors, tutorsVm::load, Modifier.weight(1f), empty = stringResource(R.string.subject_no_tutors)) {
                        tutorRows(tutors.items, progress, tests, onOpenTutor)
                    }
                tab == SubjectTab.Elearning && outlineVm != null && outline != null ->
                    ListBody(outline, outlineVm::load, Modifier.weight(1f), empty = stringResource(R.string.subject_no_elearning)) {
                        outlineRows(
                            outline.items,
                            email = app.elearning.session.user?.email,
                            now = now,
                            onOpen = onOpenElearningItem,
                            onLocked = { reason -> scope.launch { snackbar.showSnackbar(reason.resolve(context)) } },
                        )
                    }
                tab == SubjectTab.Material && modulesVm != null && modules != null ->
                    ListBody(modules, modulesVm::load, Modifier.weight(1f), empty = stringResource(R.string.subject_no_material)) {
                        moduleRows(modules.items, now, opener)
                    }
                tab == SubjectTab.Assignments && assignmentsVm != null && assignments != null ->
                    ListBody(assignments, assignmentsVm::load, Modifier.weight(1f), empty = stringResource(R.string.subject_no_assignments)) {
                        assignmentRows(assignments.items, now) { onNavigate(LmsLink.Assignment(it.courseId, it.id), it.name.orEmpty()) }
                    }
            }
        }
    }
}
