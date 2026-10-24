package com.ernestnguyen.cmcu

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ernestnguyen.cmcu.iu.widget.CheckInWidget
import com.ernestnguyen.cmcu.ui.CmcuNavHost
import com.ernestnguyen.cmcu.ui.theme.CmcuTheme

class MainActivity : ComponentActivity() {
    /** Set when the home-screen widget opens the app to check in; cleared once the schedule screen acts on it. */
    private var checkInRequested by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            CmcuTheme {
                CmcuNavHost(container, checkInRequested, onCheckInRequestHandled = { checkInRequested = false })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == CheckInWidget.ACTION_CHECK_IN_NOW) checkInRequested = true
    }
}
