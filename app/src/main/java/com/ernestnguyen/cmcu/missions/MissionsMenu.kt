package com.ernestnguyen.cmcu.missions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemColors
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ernestnguyen.cmcu.R
import kotlinx.coroutines.launch

/** The navigation bar's missions item: not a tab, it opens today's missions over the current one. */
@Composable
fun RowScope.MissionsItem(missions: DailyMissions, colors: NavigationBarItemColors) {
    val state by missions.state.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val left = state.day.left
    NavigationBarItem(
        selected = expanded,
        onClick = {
            expanded = true
            if (!state.checking) scope.launch { missions.check() }
        },
        icon = {
            Box {
                if (left > 0) {
                    BadgedBox(badge = { Badge { Text("$left") } }) {
                        Icon(Icons.Outlined.LocalFireDepartment, contentDescription = pluralStringResource(R.plurals.missions_left, left, left))
                    }
                } else {
                    Icon(Icons.Outlined.LocalFireDepartment, contentDescription = null)
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) { MissionList(state) }
            }
        },
        label = { Text(stringResource(R.string.tab_missions), fontWeight = if (expanded) FontWeight.Bold else null) },
        colors = colors,
    )
}

@Composable
private fun MissionList(state: MissionsState) {
    val day = state.day
    val colors = MaterialTheme.colorScheme
    Column(Modifier.width(272.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.missions_title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Icon(Icons.Filled.LocalFireDepartment, contentDescription = null, tint = if (state.streak > 0) StreakOrange else colors.outline, modifier = Modifier.size(20.dp))
            Text(pluralStringResource(R.plurals.missions_streak, state.streak, state.streak), style = MaterialTheme.typography.labelLarge)
        }
        if (state.checking) LinearProgressIndicator(Modifier.fillMaxWidth())
        MissionRow(stringResource(R.string.missions_open_app), day.opened)
        day.slideGoal?.takeIf { it > 0 }?.let { goal ->
            MissionRow(pluralStringResource(R.plurals.missions_slides, goal, goal), day.slidesDone >= goal, progress = "${minOf(day.slidesDone, goal)}/$goal")
        }
        if (day.test == true) MissionRow(stringResource(R.string.missions_test), day.testDone)
        if (day.elearning == true) MissionRow(stringResource(R.string.missions_elearning), day.elearningDone)
        if (!state.checking && day.undecided) {
            Text(stringResource(R.string.missions_unchecked), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun MissionRow(text: String, done: Boolean, progress: String? = null) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(
            if (done) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = if (done) stringResource(R.string.missions_done) else null,
            tint = if (done) colors.primary else colors.outline,
        )
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        progress?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant) }
    }
}

private val StreakOrange = Color(0xFFF57C00)
