package com.ernestnguyen.cmcu.edux

import com.ernestnguyen.cmcu.edux.ui.common.normalizeMath
import org.junit.Assert.assertEquals
import org.junit.Test

class MathTextTest {
    @Test
    fun inlineDelimitersBecomeDoubleDollars() {
        assertEquals("Area is $\$\\pi r^2$$.", normalizeMath("Area is \\(\\pi r^2\\)."))
        assertEquals("Let $\$x = 2$$ and $\$y$$.", normalizeMath("Let \$x = 2\$ and \$y\$."))
    }

    @Test
    fun displayMathGoesOnItsOwnLines() {
        assertEquals("Solve:\n$$\nx^2 = 4\n$$\ndone", normalizeMath("Solve:\\[ x^2 = 4 \\]done"))
    }

    @Test
    fun existingDoubleDollarsAreKept() {
        assertEquals("Inline $\$a+b$$ stays", normalizeMath("Inline $\$a+b$$ stays"))
    }

    @Test
    fun multiLineDoubleDollarsGetBlockDelimiters() {
        assertEquals("\n$$\na\\\\\nb\n$$\n", normalizeMath("$$ a\\\\\nb $$"))
    }

    @Test
    fun codeBlocksAreUntouched() {
        val md = "Price \$5\$ here\n```\necho \$HOME \$PATH\n```\n"
        assertEquals("Price $\$5$$ here\n```\necho \$HOME \$PATH\n```\n", normalizeMath(md))
    }
}
