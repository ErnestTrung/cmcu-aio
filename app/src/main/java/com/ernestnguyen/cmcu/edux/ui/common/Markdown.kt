package com.ernestnguyen.cmcu.edux.ui.common

import android.content.Context
import android.widget.TextView
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import io.noties.markwon.Markwon
import io.noties.markwon.ext.latex.JLatexMathPlugin
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.inlineparser.MarkwonInlineParserPlugin

/**
 * Tutor replies: Markdown with LaTeX and tables, the way the website renders them with KaTeX.
 * Not [selectable], it leaves taps to whatever it's inside.
 */
@Composable
fun Markdown(text: String, modifier: Modifier = Modifier, selectable: Boolean = true) {
    val context = LocalContext.current
    val color = LocalContentColor.current.toArgb()
    val style = MaterialTheme.typography.bodyLarge
    val textSizePx = with(LocalDensity.current) { style.fontSize.toPx() }
    val markwon = remember(context, color, textSizePx) { buildMarkwon(context, textSizePx, color) }
    AndroidView(
        modifier = modifier,
        factory = { TextView(it).apply { setTextIsSelectable(selectable) } },
        update = { view ->
            view.setTextColor(color)
            view.textSize = style.fontSize.value
            markwon.setMarkdown(view, normalizeMath(text))
            // Markwon sets one to open links, which makes the view take every tap.
            if (!selectable) view.movementMethod = null
        },
    )
}

private fun buildMarkwon(context: Context, textSizePx: Float, color: Int): Markwon = Markwon.builder(context)
    .usePlugin(MarkwonInlineParserPlugin.create())
    .usePlugin(JLatexMathPlugin.create(textSizePx) { builder ->
        builder.inlinesEnabled(true)
        builder.theme().textColor(color)
    })
    .usePlugin(TablePlugin.create(context))
    .build()
