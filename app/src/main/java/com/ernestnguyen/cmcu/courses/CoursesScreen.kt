package com.ernestnguyen.cmcu.courses

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.ernestnguyen.cmcu.ui.common.ListBody
import com.ernestnguyen.cmcu.ui.common.Loadable
import com.ernestnguyen.cmcu.ui.common.SectionTitle
import com.ernestnguyen.cmcu.ui.common.TabHeader
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.appLocale
import com.ernestnguyen.cmcu.ui.common.resolve
import com.ernestnguyen.cmcu.ui.common.unreachable
import com.ernestnguyen.cmcu.ui.common.userText
import com.ernestnguyen.cmcu.ui.theme.SubjectTintCount
import com.ernestnguyen.cmcu.ui.theme.subjectTint
import com.ernestnguyen.cmcu.widget.CmcuWidget
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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

    val icons: StateFlow<Map<String, SubjectIcon>> = app.subjectIcons.icons

    fun setIcon(subject: CourseSubject, icon: SubjectIcon) = app.subjectIcons.set(subject, icon)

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
    val icons by vm.icons.collectAsStateWithLifecycle()
    // Also reloads when a site signs in: its subjects join the list.
    LifecycleResumeEffect(eduxSignedIn, lmsSignedIn, elearningSignedIn) {
        vm.refresh()
        onPauseOrDispose { }
    }
    // Choosing mode lists every subject, hidden ones too, with a box to tick for the ones to show.
    var choosing by rememberSaveable { mutableStateOf(false) }
    BackHandler(choosing) { choosing = false }
    // The subject whose icon is being changed, by key.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }

    val subjects = state.subjects
    // Colours follow the subject rather than its row, so hiding one doesn't recolour the rest.
    val tints = remember(subjects) { subjects.map { it.key }.sorted().withIndex().associate { it.value to it.index } }
    // Kept for the home-screen widgets, which can't load the sites themselves.
    val context = LocalContext.current
    LaunchedEffect(subjects, hiddenIds, icons, state.loading) {
        if (state.loading) return@LaunchedEffect
        app.savedSubjects.save(
            subjects.filterNot { vm.isHidden(it, hiddenIds) }.map { subject ->
                val icon = icons[subject.key] ?: SubjectIcon()
                SavedSubject(subject.route, icon.badge(subject.name), icon.tint ?: tints[subject.key] ?: 0)
            },
        )
        CmcuWidget.refreshAll(context.applicationContext)
    }
    val hiddenCount = subjects.count { vm.isHidden(it, hiddenIds) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        topBar = {
            TabHeader(
                title = stringResource(if (choosing) R.string.courses_choose_title else R.string.courses_title),
                subtitle = null,
                actions = {
                    if (choosing) {
                        TextButton(onClick = { choosing = false }) { Text(stringResource(R.string.common_done)) }
                    } else {
                        if (subjects.isNotEmpty()) {
                            FilledTonalIconButton(onClick = { choosing = true }) {
                                Icon(Icons.Outlined.VisibilityOff, contentDescription = stringResource(R.string.courses_hide))
                            }
                        }
                        FilledTonalIconButton(onClick = onOpenSettings) {
                            Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings_title))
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
                item(key = "missing") { MissingCard(missing.orEmpty(), onOpenAssignment) }
                item(key = "subjects-header") {
                    SectionTitle(stringResource(R.string.courses_subjects), Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp))
                }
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
                val icon = icons[subject.key] ?: SubjectIcon()
                SubjectCard(
                    subject,
                    icon = icon.badge(subject.name),
                    tint = subjectTint(icon.tint ?: tints[subject.key] ?: 0),
                    choosing = choosing,
                    hidden = hidden,
                    onClick = { if (choosing) vm.setHidden(subject, !hidden) else onOpenSubject(subject) },
                    onEditIcon = { editing = subject.key },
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
    subjects.firstOrNull { it.key == editing }?.let { subject ->
        IconSheet(
            subject,
            icon = icons[subject.key] ?: SubjectIcon(),
            defaultTint = tints[subject.key] ?: 0,
            onChange = { vm.setIcon(subject, it) },
            onDismiss = { editing = null },
        )
    }
}

/** What's past due on the LMS, or a tick when nothing is. */
@Composable
private fun MissingCard(missing: List<Assignment>, onOpen: (Assignment) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    val now = Instant.now()
    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).shadow(3.dp, shape),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val (icon, container, content) = if (missing.isEmpty()) {
                Triple(Icons.Filled.Check, colors.tertiaryContainer, colors.onTertiaryContainer)
            } else {
                Triple(Icons.AutoMirrored.Outlined.Assignment, colors.errorContainer, colors.error)
            }
            Box(Modifier.size(40.dp).clip(CircleShape).background(container), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = content)
            }
            Column {
                Text(
                    stringResource(R.string.courses_missing).uppercase(appLocale()),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    color = colors.primary,
                )
                Text(
                    if (missing.isEmpty()) stringResource(R.string.courses_nothing_missing)
                    else pluralStringResource(R.plurals.tab_missing, missing.size, missing.size),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        missing.forEach { assignment -> MissingRow(assignment, now, onClick = { onOpen(assignment) }) }
    }
}

@Composable
private fun SubjectCard(
    subject: CourseSubject,
    icon: String,
    tint: Pair<Color, Color>,
    choosing: Boolean,
    hidden: Boolean,
    onClick: () -> Unit,
    onEditIcon: () -> Unit,
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).alpha(if (choosing && hidden) 0.5f else 1f),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 14.dp, end = 8.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            // Takes its own tap, so the card's doesn't fire. Left off while choosing: even disabled, it would swallow the card's tap.
            val changeIcon = stringResource(R.string.courses_change_icon)
            SubjectBadge(
                icon,
                tint,
                44.dp,
                if (choosing) Modifier else Modifier
                    .clickable(onClickLabel = changeIcon, role = Role.Button, onClick = onEditIcon)
                    .semantics { contentDescription = changeIcon },
            )
            Column(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(subjectName(subject.name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SiteLogo(R.drawable.logo_edux, R.drawable.logo_edux_unavailable, R.string.site_edux, subject.onEdux)
                    SiteLogo(R.drawable.logo_elearning, R.drawable.logo_elearning_unavailable, R.string.site_elearning, subject.onElearning)
                    SiteLogo(R.drawable.logo_lms, R.drawable.logo_lms_unavailable, R.string.site_lms, subject.onLms)
                }
            }
            // The card takes the tap, so the box only shows the state.
            if (choosing) {
                Checkbox(checked = !hidden, onCheckedChange = null)
            } else {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
            }
        }
    }
}

/** A subject's icon on its tint: what the student chose, or a book. Four characters sit two by two. */
@Composable
private fun SubjectBadge(text: String, tint: Pair<Color, Color>, size: Dp, modifier: Modifier = Modifier) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.27f)).then(modifier).background(tint.first), contentAlignment = Alignment.Center) {
        val chars = graphemes(text)
        if (chars.isEmpty()) {
            Icon(Icons.Outlined.Book, contentDescription = null, tint = tint.second, modifier = Modifier.size(size * 0.55f))
        } else {
            // From the box's size rather than the font scale, so the characters always fit.
            val fontSize = with(LocalDensity.current) { (size * BadgeFontScale[chars.size - 1]).toSp() }
            Text(
                badgeText(chars),
                color = tint.second,
                fontSize = fontSize,
                lineHeight = fontSize * 1.1f,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                softWrap = false,
            )
        }
    }
}

/** Changes a subject's nickname, short name, icon and colour, saving as it goes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IconSheet(subject: CourseSubject, icon: SubjectIcon, defaultTint: Int, onChange: (SubjectIcon) -> Unit, onDismiss: () -> Unit) {
    // Local, so typing isn't a frame behind the stored value.
    var draft by remember { mutableStateOf(icon) }
    fun update(next: SubjectIcon) {
        draft = next
        onChange(next)
    }
    val selected = draft.tint ?: defaultTint
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            // Scrolls so the fields stay reachable with the keyboard up.
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                SubjectBadge(draft.badge(subject.name), subjectTint(selected), 72.dp)
                Text(subject.name, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            }
            // Placeholders show what applies when a field is left empty.
            OutlinedTextField(
                value = draft.nickname,
                onValueChange = { update(draft.copy(nickname = it)) },
                label = { Text(stringResource(R.string.courses_nickname)) },
                placeholder = { Text(subject.name) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = draft.shorthand,
                onValueChange = { update(draft.copy(shorthand = it)) },
                label = { Text(stringResource(R.string.courses_shorthand)) },
                placeholder = { Text(abbreviate(draft.displayName(subject.name))) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = draft.text,
                onValueChange = { update(draft.copy(text = iconText(it))) },
                label = { Text(stringResource(R.string.courses_icon)) },
                placeholder = { Text(draft.copy(text = "").badge(subject.name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(SubjectTintCount) { index ->
                    val (background, content) = subjectTint(index)
                    val name = stringResource(R.string.courses_colour, index + 1)
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .selectable(selected = index == selected, role = Role.RadioButton) { update(draft.copy(tint = index)) }
                            .semantics { contentDescription = name }
                            .background(background),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (index == selected) Icon(Icons.Filled.Check, contentDescription = null, tint = content)
                    }
                }
            }
            TextButton(onClick = { update(SubjectIcon()) }, Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.courses_reset_icon))
            }
        }
    }
}

/** A site's logo, in colour when the subject is on it and greyed out when it isn't. */
@Composable
private fun SiteLogo(@DrawableRes on: Int, @DrawableRes off: Int, @StringRes site: Int, available: Boolean) {
    val name = stringResource(site)
    Image(
        painterResource(if (available) on else off),
        contentDescription = if (available) name else stringResource(R.string.courses_not_on_site, name),
        modifier = Modifier.height(36.dp),
    )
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
