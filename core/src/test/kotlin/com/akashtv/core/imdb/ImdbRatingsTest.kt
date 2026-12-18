package com.akashtv.core.imdb

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class ImdbRatingsTest {
    private fun gz(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(text.toByteArray()) }
        return out.toByteArray()
    }

    @Test fun keepsOnlyWantedRows() {
        val file = "tconst\taverageRating\tnumVotes\ntt0816692\t8.7\t2400000\ntt0000001\t5.7\t2100\ntt4154796\t8.4\t1400000\nbad line\ntt9999999\tx\t1\n"
        val rows = ArrayList<ImdbRating>()
        val n = ImdbRatings.read(gz(file).inputStream(), setOf("tt0816692", "tt4154796", "tt9999999")) { rows += it }
        assertEquals(2, n)
        assertEquals(ImdbRating("tt0816692", 8.7, 2_400_000), rows[0])
        assertEquals("tt4154796", rows[1].imdbId)
    }

    @Test fun shortVotes() {
        assertEquals("2.4M", ImdbRatings.votesShort(2_400_000))
        assertEquals("1M", ImdbRatings.votesShort(1_000_000))
        assertEquals("34K", ImdbRatings.votesShort(34_500))
        assertEquals("812", ImdbRatings.votesShort(812))
    }
}
