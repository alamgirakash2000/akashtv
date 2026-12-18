package com.akashtv.core.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class BanglaTest {
    @Test fun transliterates() {
        assertEquals("bhalobasa", Text.norm("ভালোবাসা"))
        assertEquals("akash", Text.norm("আকাশ"))
    }

    @Test fun nuktaLettersAreSingleCharacters() {
        // Decomposed nukta letters must still map, since text comes in both forms.
        assertEquals(Text.norm("ড়"), Text.norm("ড়"))
    }

    @Test fun spellingsShareASoundKey() {
        val k = Bangla.soundKeyWord("bhalobasa")
        assertEquals(k, Bangla.soundKeyWord("valobasha"))
        assertEquals(k, Bangla.soundKeyWord("bhalobasha"))
        assertEquals(Bangla.soundKey("ভালোবাসা"), Bangla.soundKey("Valobasa"))
        assertEquals(Bangla.soundKeyWord("chhoa"), Bangla.soundKeyWord("choa"))
    }

    @Test fun differentWordsStayApart() {
        assertNotEquals(Bangla.soundKeyWord("amar"), Bangla.soundKeyWord("tumar"))
        assertNotEquals(Bangla.soundKeyWord("dune"), Bangla.soundKeyWord("done"))
    }
}
