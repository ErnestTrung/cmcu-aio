package com.ernestnguyen.cmcu.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.settings.RadioRow
import com.ernestnguyen.cmcu.ui.theme.CmcuTheme

/** Asks for a widget's background when it's placed, and again when the launcher offers to change it. */
class WidgetStyleActivity : AppCompatActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        // Leaving without a choice tells the launcher not to add the widget.
        setResult(RESULT_CANCELED, result)
        // Exported for the launcher, so only this app's own widgets.
        if (AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.provider?.packageName != packageName) {
            finish()
            return
        }
        val prefs = WidgetPrefs(this)
        val current = prefs.style(id)
        enableEdgeToEdge()
        setContent {
            CmcuTheme {
                Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.widget_style_title)) }) }) { padding ->
                    Column(Modifier.padding(padding).selectableGroup()) {
                        for (style in WidgetStyle.entries) {
                            RadioRow(stringResource(style.label), style == current) {
                                prefs.setStyle(id, style)
                                CmcuWidget.refreshAll(this@WidgetStyleActivity)
                                setResult(RESULT_OK, result)
                                finish()
                            }
                        }
                    }
                }
            }
        }
    }
}
