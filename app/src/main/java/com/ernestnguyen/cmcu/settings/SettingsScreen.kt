package com.ernestnguyen.cmcu.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.lms.ui.SectionHeader

private val ThemeMode.label: Int
    @StringRes get() = when (this) {
        ThemeMode.System -> R.string.settings_theme_system
        ThemeMode.Light -> R.string.settings_theme_light
        ThemeMode.Dark -> R.string.settings_theme_dark
    }

private val AppLanguage.label: Int
    @StringRes get() = when (this) {
        AppLanguage.System -> R.string.settings_language_system
        AppLanguage.English -> R.string.settings_language_english
        AppLanguage.Vietnamese -> R.string.settings_language_vietnamese
    }

/** The app's theme, language and assistant, its notifications, and signing out of every site. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(settings: AppSettings, onBack: () -> Unit, onSignOut: () -> Unit) {
    val context = LocalContext.current
    val theme by settings.theme.collectAsStateWithLifecycle()
    val assistant by settings.assistant.collectAsStateWithLifecycle()
    // Changing it recreates the activity, so reading it once per screen is enough.
    val language = remember { settings.language }
    var confirmingSignOut by rememberSaveable { mutableStateOf(false) }

    if (confirmingSignOut) {
        AlertDialog(
            onDismissRequest = { confirmingSignOut = false },
            title = { Text(stringResource(R.string.settings_sign_out_title)) },
            text = { Text(stringResource(R.string.settings_sign_out_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingSignOut = false
                    onSignOut()
                }) { Text(stringResource(R.string.settings_sign_out)) }
            },
            dismissButton = { TextButton(onClick = { confirmingSignOut = false }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
            SectionHeader(stringResource(R.string.settings_theme))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                for ((index, mode) in ThemeMode.entries.withIndex()) {
                    SegmentedButton(
                        selected = mode == theme,
                        onClick = { if (mode != theme) settings.setTheme(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                    ) { Text(stringResource(mode.label)) }
                }
            }

            SectionHeader(stringResource(R.string.settings_language))
            Column(Modifier.selectableGroup()) {
                for (option in AppLanguage.entries) {
                    RadioRow(stringResource(option.label), option == language) { if (option != language) settings.setLanguage(option) }
                }
            }

            SectionHeader(stringResource(R.string.settings_assistant))
            Column(Modifier.selectableGroup()) {
                val appNames = remember { Assistant.entries.associateWith { it.packageName?.let(context::appName) } }
                // Without the chosen app on the phone, the share sheet is what opens.
                val effective = assistant.takeIf { appNames[it] != null } ?: Assistant.Choose
                for ((option, name) in appNames) {
                    if (name != null || option == Assistant.Choose) {
                        RadioRow(name ?: stringResource(R.string.settings_assistant_choose), option == effective) { settings.setAssistant(option) }
                    }
                }
            }
            val tutorPrompt = stringResource(R.string.settings_tutor_prompt_text)
            OutlinedTextField(
                value = tutorPrompt,
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.settings_tutor_prompt)) },
                trailingIcon = {
                    IconButton(onClick = {
                        context.getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText(context.getString(R.string.settings_tutor_prompt), tutorPrompt))
                        Toast.makeText(context, R.string.settings_tutor_prompt_copied, Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.settings_tutor_prompt_copy))
                    }
                },
                maxLines = 6,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )

            SectionHeader(stringResource(R.string.settings_notifications))
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_notifications_choose)) },
                leadingContent = { Icon(Icons.Filled.Notifications, contentDescription = null) },
                modifier = Modifier.clickable {
                    // Each kind of reminder is a channel, so the system's page is where they're switched.
                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                },
            )

            SectionHeader(stringResource(R.string.settings_account))
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_sign_out)) },
                supportingContent = { Text(stringResource(R.string.settings_sign_out_summary)) },
                leadingContent = { Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null) },
                colors = ListItemDefaults.colors(
                    headlineColor = MaterialTheme.colorScheme.error,
                    leadingIconColor = MaterialTheme.colorScheme.error,
                ),
                modifier = Modifier.clickable { confirmingSignOut = true },
            )
        }
    }
}

@Composable
internal fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { RadioButton(selected, onClick = null) },
        modifier = Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick),
    )
}

/** The app's own name, or null when it isn't on the phone. */
internal fun Context.appName(packageName: String): String? = try {
    packageManager.getApplicationInfo(packageName, 0).loadLabel(packageManager).toString()
} catch (_: PackageManager.NameNotFoundException) {
    null
}
