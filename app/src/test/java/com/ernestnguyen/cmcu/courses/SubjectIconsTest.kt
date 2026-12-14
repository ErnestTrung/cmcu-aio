package com.ernestnguyen.cmcu.courses

import org.junit.Assert.assertEquals
import org.junit.Test

class SubjectIconsTest {
    @Test
    fun lettersAreUppercased() = assertEquals("AI", iconText("ai"))

    @Test
    fun vietnameseLettersCount() = assertEquals("TOÁN", iconText("toán"))

    @Test
    fun punctuationAndSpacesAreDropped() = assertEquals("C1", iconText("c 1!-"))

    @Test
    fun atMostFour() = assertEquals("ABCD", iconText("abcdef"))

    @Test
    fun anEmojiMadeOfSeveralCodePointsIsOneCharacter() {
        val family = "👨‍👩‍👧"
        val thumb = "👍🏽"
        assertEquals("$family${thumb}AB", iconText("$family${thumb}abc"))
        assertEquals(listOf(family, thumb, "A"), graphemes("$family${thumb}A"))
    }

    @Test
    fun abbreviationTakesInitialsAndWholeNumbers() {
        assertEquals("LTDĐ", abbreviate("Lập trình di động"))
        assertEquals("GT2", abbreviate("Giải tích  2"))
        assertEquals("TH", abbreviate("(Thực hành)"))
    }

    @Test
    fun namesFallBackToTheCourseName() {
        val name = "Lập trình di động"
        assertEquals(name, SubjectIcon().displayName(name))
        assertEquals("LTDĐ", SubjectIcon().badge(name))
        val nicknamed = SubjectIcon(nickname = " Mobile Dev ")
        assertEquals("Mobile Dev", nicknamed.displayName(name))
        assertEquals("MD", nicknamed.shortName(name))
        assertEquals("Mob", nicknamed.copy(shorthand = "Mob").shortName(name))
        assertEquals("AI", nicknamed.copy(text = "AI").badge(name))
    }

    @Test
    fun namesFromOtherSitesMatchIgnoringCaseAndSpacing() {
        val icons = mapOf(matchKey("Lập trình di động") to SubjectIcon(nickname = "Mobile"))
        assertEquals("Mobile", icons.displayName("LẬP TRÌNH  di động"))
        assertEquals("XSTK", icons.shortName("Xác suất thống kê"))
    }
}
