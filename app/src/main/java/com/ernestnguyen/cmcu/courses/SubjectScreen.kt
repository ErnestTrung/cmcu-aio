package com.ernestnguyen.cmcu.courses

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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ernestnguyen.cmcu.AppContainer
import com.ernestnguyen.cmcu.edux.data.Session as EduxSession
import com.ernestnguyen.cmcu.edux.data.net.TutorModel
import com.ernestnguyen.cmcu.edux.ui.tutors.TutorsViewModel
import com.ernestnguyen.cmcu.edux.ui.tutors.tutorRows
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
import java.time.Instant

private enum class SubjectTab(val label: String) {
    /** EduX's AI tutors and their slides. */
    Lessons("Lessons"),

    /** The LMS course's modules. */
    Material("Material"),

    /** The LMS course's assignments. */
    Assignments("Assignments"),
}

/** Loaded, and nothing in it: the tab has nothing to show. A failed load stays open so the error and retry show. */
private val Loadable<*>?.hasNothing: Boolean get() = this == null || (!loading && error == null && items.isEmpty())

/**
 * One subject, its EduX lessons and LMS material and assignments a tab each. A tab the subject has
 * nothing in (not on that site at all, or nothing there yet) is greyed out.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubjectScreen(
    app: AppContainer,
    route: SubjectRoute,
    onBack: () -> Unit,
    onOpenTutor: (TutorModel) -> Unit,
    onNavigate: (LmsLink, String) -> Unit,
) {
    val eduxState by app.edux.session.state.collectAsStateWithLifecycle()
    val lmsState by app.lms.session.state.collectAsStateWithLifecycle()
    val eduxIds = route.eduxIds.takeIf { eduxState is EduxSession.State.SignedIn }.orEmpty()
    val lmsIds = route.lmsIds.takeIf { lmsState is LmsSession.State.SignedIn }.orEmpty()

    // Every tab loads up front, so the ones with nothing in them can be greyed out straight away.
    val tutorsVm = if (eduxIds.isNotEmpty()) viewModel { TutorsViewModel(app.edux, eduxIds) } else null
    val modulesVm = if (lmsIds.isNotEmpty()) viewModel { ModulesViewModel(app.lms, lmsIds) } else null
    val assignmentsVm = if (lmsIds.isNotEmpty()) viewModel { CourseAssignmentsViewModel(app.lms, lmsIds) } else null
    val tutors = tutorsVm?.state?.collectAsStateWithLifecycle()?.value
    val progress = tutorsVm?.progress?.collectAsStateWithLifecycle()?.value.orEmpty()
    val modules = modulesVm?.state?.collectAsStateWithLifecycle()?.value
    val assignments = assignmentsVm?.state?.collectAsStateWithLifecycle()?.value
    val missing by app.lms.repository.missing.collectAsStateWithLifecycle()
    val missingHere = missing.orEmpty().count { it.courseId in lmsIds }
    // Slides passed and assignments turned in while away should show on coming back.
    LifecycleResumeEffect(tutorsVm, modulesVm, assignmentsVm) {
        tutorsVm?.refresh()
        modulesVm?.refresh()
        assignmentsVm?.refresh()
        onPauseOrDispose { }
    }

    val open = mapOf(
        SubjectTab.Lessons to !tutors.hasNothing,
        SubjectTab.Material to !modules.hasNothing,
        SubjectTab.Assignments to !assignments.hasNothing,
    )
    var tab by rememberSaveable { mutableStateOf(SubjectTab.entries.firstOrNull { open[it] == true } ?: SubjectTab.Lessons) }
    // Off a tab that turned out empty, onto the first one with something in it.
    LaunchedEffect(open) {
        if (open[tab] != true) SubjectTab.entries.firstOrNull { open[it] == true }?.let { tab = it }
    }

    val snackbar = remember { SnackbarHostState() }
    val opener = rememberLmsOpener(app.lms, snackbar, onNavigate)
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
            val colors = MaterialTheme.colorScheme
            PrimaryTabRow(selectedTabIndex = tab.ordinal) {
                for (option in SubjectTab.entries) {
                    val enabled = open[option] == true
                    Tab(
                        selected = tab == option,
                        onClick = { tab = option },
                        enabled = enabled,
                        selectedContentColor = colors.primary,
                        unselectedContentColor = if (enabled) colors.onSurfaceVariant else colors.onSurface.copy(alpha = 0.38f),
                        text = {
                            if (option == SubjectTab.Assignments && missingHere > 0) {
                                BadgedBox(badge = { Badge { Text("$missingHere") } }) { Text(option.label, maxLines = 1) }
                            } else {
                                Text(option.label, maxLines = 1)
                            }
                        },
                    )
                }
            }
            val now = Instant.now()
            when {
                open.values.none { it } -> MessageState("${route.name} has nothing on EduX or the LMS yet.")
                tab == SubjectTab.Lessons && tutorsVm != null && tutors != null ->
                    ListBody(tutors, tutorsVm::load, Modifier.weight(1f), empty = "No AI tutors on EduX yet.") {
                        tutorRows(tutors.items, progress, onOpenTutor)
                    }
                tab == SubjectTab.Material && modulesVm != null && modules != null ->
                    ListBody(modules, modulesVm::load, Modifier.weight(1f), empty = "No material on the LMS yet.") {
                        moduleRows(modules.items, now, opener)
                    }
                tab == SubjectTab.Assignments && assignmentsVm != null && assignments != null ->
                    ListBody(assignments, assignmentsVm::load, Modifier.weight(1f), empty = "No assignments on the LMS yet.") {
                        assignmentRows(assignments.items, now) { onNavigate(LmsLink.Assignment(it.courseId, it.id), it.name.orEmpty()) }
                    }
            }
        }
    }
}
