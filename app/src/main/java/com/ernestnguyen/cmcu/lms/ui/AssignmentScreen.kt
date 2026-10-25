package com.ernestnguyen.cmcu.lms.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Grade
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.lms.LmsContainer
import com.ernestnguyen.cmcu.lms.data.LmsLink
import com.ernestnguyen.cmcu.lms.data.awaitingSubmission
import com.ernestnguyen.cmcu.lms.data.dateTimeLabel
import com.ernestnguyen.cmcu.lms.data.due
import com.ernestnguyen.cmcu.lms.data.instant
import com.ernestnguyen.cmcu.lms.data.net.Assignment
import com.ernestnguyen.cmcu.lms.data.plainText
import com.ernestnguyen.cmcu.lms.data.points
import com.ernestnguyen.cmcu.lms.data.status
import com.ernestnguyen.cmcu.lms.data.submissionTypeNames
import com.ernestnguyen.cmcu.ui.common.MessageState
import com.ernestnguyen.cmcu.ui.common.appLocale
import com.ernestnguyen.cmcu.ui.common.resolve
import java.time.Instant
import java.time.ZoneId

class AssignmentViewModel(app: LmsContainer, private val courseId: String, private val assignmentId: String) : ItemViewModel<Assignment>() {
    private val repo = app.repository

    override suspend fun fetch() = repo.assignment(courseId, assignmentId)
}

/** An assignment's details and description. Turning it in happens on the website, in the app's LMS browser. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LmsAssignmentScreen(app: LmsContainer, route: LmsAssignmentRoute, onBack: () -> Unit, onNavigate: (LmsLink, String) -> Unit) {
    val vm = viewModel { AssignmentViewModel(app, route.courseId, route.assignmentId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val opener = rememberLmsOpener(app, snackbar, onNavigate)
    // Coming back from submitting should show it submitted.
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    val title = state.item?.name ?: route.name
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back)) }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        ItemBody(state, vm::load, Modifier.padding(padding)) { assignment ->
            Column(Modifier.padding(padding).fillMaxSize()) {
                if (opener.downloading.isNotEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
                Details(assignment, onOpenOnLms = { url -> onNavigate(LmsLink.Web(url), title) })
                HorizontalDivider()
                val description = assignment.description?.takeIf(String::isNotBlank)
                if (description == null) {
                    MessageState(stringResource(R.string.lms_assignment_no_description), Modifier.weight(1f))
                } else {
                    HtmlContent(description, Modifier.weight(1f).fillMaxWidth(), onLink = { opener.open(LmsLink.parse(it)) })
                }
            }
        }
    }
}

@Composable
private fun Details(assignment: Assignment, onOpenOnLms: (url: String) -> Unit) {
    val now = Instant.now()
    val zone = ZoneId.systemDefault()
    val locale = appLocale()
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        assignment.status()?.let { StatusChip(it) }
        assignment.due?.let { Fact(Icons.Filled.Event, stringResource(R.string.lms_due, dateTimeLabel(it, now, zone, locale).resolve())) }
        assignment.pointsPossible?.let { Fact(Icons.Filled.Grade, stringResource(R.string.lms_points, it.points())) }
        submissionTypeNames(assignment.submissionTypes).takeIf { it.isNotEmpty() }?.let { names ->
            Fact(Icons.Filled.FileUpload, names.map { stringResource(it) }.joinToString(stringResource(R.string.common_list_separator)))
        }
        instant(assignment.submission?.submittedAt)?.let {
            Fact(Icons.Filled.CheckCircle, stringResource(R.string.lms_turned_in, dateTimeLabel(it, now, zone, locale).resolve()))
        }
        if (assignment.lockedForUser) {
            Fact(Icons.Filled.Lock, assignment.lockExplanation?.let(::plainText)?.ifEmpty { null } ?: stringResource(R.string.lms_assignment_locked))
        }
        assignment.htmlUrl?.let { url ->
            if (assignment.awaitingSubmission) {
                Button(onClick = { onOpenOnLms(url) }, Modifier.fillMaxWidth()) { OpenOnLmsLabel(stringResource(R.string.lms_submit_on_lms)) }
            } else {
                OutlinedButton(onClick = { onOpenOnLms(url) }, Modifier.fillMaxWidth()) { OpenOnLmsLabel(stringResource(R.string.lms_open_on_lms)) }
            }
        }
    }
}

@Composable
private fun Fact(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun OpenOnLmsLabel(text: String) {
    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, Modifier.size(18.dp))
    Text(text, Modifier.padding(start = 8.dp))
}
