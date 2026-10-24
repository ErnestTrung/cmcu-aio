package com.ernestnguyen.cmcu.edux.ui.common

private val FENCE = Regex("```")
private val DISPLAY_BRACKETS = Regex("""\\\[(.+?)\\]""", RegexOption.DOT_MATCHES_ALL)
private val INLINE_PARENS = Regex("""\\\((.+?)\\\)""", RegexOption.DOT_MATCHES_ALL)
private val SINGLE_DOLLARS = Regex("""(?<![\\$])\$(?!\$)([^\n$]+?)(?<![\\$])\$(?!\$)""")
private val DOUBLE_DOLLAR_BLOCK = Regex("""\$\$(.+?)\$\$""", RegexOption.DOT_MATCHES_ALL)

/**
 * Markwon's LaTeX plugin only reads `$$…$$`: on its own lines for display math, inline otherwise.
 * The tutor writes for KaTeX, so `\[…\]`, `\(…\)` and `$…$` are rewritten. Code blocks are left alone.
 */
fun normalizeMath(markdown: String): String =
    markdown.split(FENCE).mapIndexed { i, part -> if (i % 2 == 1) part else rewrite(part) }.joinToString("```")

private fun rewrite(text: String): String = text
    .replace(DISPLAY_BRACKETS) { "\n$$\n${it.groupValues[1].trim()}\n$$\n" }
    .replace(INLINE_PARENS) { "$$${it.groupValues[1].trim()}$$" }
    .replace(SINGLE_DOLLARS) { "$$${it.groupValues[1]}$$" }
    // A `$$…$$` that already spans lines is display math and needs its delimiters on their own lines.
    .replace(DOUBLE_DOLLAR_BLOCK) { m ->
        val body = m.groupValues[1]
        if ('\n' in body.trim()) "\n$$\n${body.trim()}\n$$\n" else m.value
    }
