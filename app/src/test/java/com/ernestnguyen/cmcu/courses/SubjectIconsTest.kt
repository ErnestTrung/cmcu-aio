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
}
