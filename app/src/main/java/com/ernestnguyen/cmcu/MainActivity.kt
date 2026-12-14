package com.ernestnguyen.cmcu

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ernestnguyen.cmcu.courses.LocalSubjectIcons
import com.ernestnguyen.cmcu.iu.widget.CheckInWidget
import com.ernestnguyen.cmcu.notifications.ReminderJob
import com.ernestnguyen.cmcu.notifications.ReminderKind
import com.ernestnguyen.cmcu.ui.CmcuNavHost
import com.ernestnguyen.cmcu.ui.theme.CmcuTheme
import com.ernestnguyen.cmcu.widget.ACTION_OPEN_SUBJECT

/** An AppCompat activity so the language and theme chosen in Settings apply to it. */
class MainActivity : AppCompatActivity() {
    /** Set when the home-screen widget opens the app to check in; cleared once the schedule screen acts on it. */
    private var checkInRequested by mutableStateOf(false)

    /** Set when a tapped notification opens the app; cleared once its tab is showing. */
    private var openedReminder by mutableStateOf<ReminderKind?>(null)

    /** The key of a subject tapped in a home-screen widget; cleared once it's acted on. */
    private var openedSubject by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            CmcuTheme {
                // Nicknames show on every tab, not just Courses.
                CompositionLocalProvider(LocalSubjectIcons provides container.subjectIcons.icons.collectAsStateWithLifecycle().value) {
                    CmcuNavHost(
                        container,
                        checkInRequested,
                        onCheckInRequestHandled = { checkInRequested = false },
                        openedReminder = openedReminder,
                        onReminderHandled = { openedReminder = null },
                        openedSubject = openedSubject,
                        onSubjectHandled = { openedSubject = null },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == CheckInWidget.ACTION_CHECK_IN_NOW) checkInRequested = true
        ReminderJob.openedFrom(intent)?.let { openedReminder = it }
        if (intent?.action == ACTION_OPEN_SUBJECT) openedSubject = intent.data?.schemeSpecificPart
    }
}
