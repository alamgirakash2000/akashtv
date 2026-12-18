package com.akashtv.core.search

import com.akashtv.core.TestFiles
import com.akashtv.core.text.TitleCleaner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test

class SearchIndexTest {
    companion object {
        lateinit var index: SearchIndex
        lateinit var docs: List<SearchDoc>

        /** The real catalog names, cleaned the same way sync cleans them. */
        @BeforeClass @JvmStatic fun build() {
            val out = ArrayList<SearchDoc>()
            val seen = HashSet<String>()
            var id = 1L
            fun add(raw: String, type: Int, extra: List<SearchField> = emptyList()) {
                val c = TitleCleaner.clean(raw)
                if (!seen.add("$type|${c.title.lowercase()}|${c.year}")) return
                out += SearchDoc(id++, type, c.title, listOf(SearchField(FieldKind.TITLE, c.title)) + extra)
            }
            TestFiles.lines("names/vod_names.txt").forEach { add(it, 0) }
            TestFiles.lines("names/series_names.txt").forEach { add(it, 1) }
            // A few people and a Bangla script title the way TMDB would add them.
            out += SearchDoc(id++, 0, "Inception", listOf(SearchField(FieldKind.TITLE, "Inception"), SearchField(FieldKind.PERSON, "Christopher Nolan|Leonardo DiCaprio")), popularity = 0.9)
            out += SearchDoc(id++, 0, "Akash Chhoa Bhalobasa", listOf(SearchField(FieldKind.TITLE, "Akash Chhoa Bhalobasa"), SearchField(FieldKind.ORIGINAL, "আকাশ ছোঁয়া ভালোবাসা")))
            docs = out
            index = SearchIndex(out)
        }
    }

    private fun top(q: String, n: Int = 5) = index.search(q, limit = n).hits.map { it.title }

    @Test fun exactAndPrefix() {
        assertEquals("Interstellar", top("interstellar").first())
        assertTrue(top("inters").contains("Interstellar"))
        assertTrue(top("dune part").first().startsWith("Dune"))
    }

    @Test fun typosStillFind() {
        assertEquals("Interstellar", top("intersteller").first())
        assertTrue(top("avangers").any { it.contains("Avengers") })
        assertTrue(top("godfathr").any { it.contains("Godfather", ignoreCase = true) })
        assertTrue(top("breking bad").contains("Breaking Bad"))
    }

    @Test fun didYouMeanOnlyWhenTheTopScoreIsWeak() {
        assertEquals(null, index.search("intersteller").didYouMean)
        assertEquals("avengers endgame", index.search("avngrs endgme").didYouMean)
        val r = index.search("mony hiest")
        assertEquals("Money Heist", r.hits.first().title)
        assertNotNull(r.didYouMean)
        assertEquals("money heist", r.didYouMean)
    }

    @Test fun romanizedBanglaSpellingsMeet() {
        // "Valobasa" and "Bhalobasha" are the same word.
        assertTrue(top("akash choa valobasha").contains("Akash Chhoa Bhalobasa"))
        assertTrue(top("priyotoma").any { it.startsWith("Priyotoma") })
    }

    @Test fun banglaScriptFindsLatinTitle() {
        assertTrue(top("ভালোবাসা", 20).contains("Akash Chhoa Bhalobasa"))
    }

    @Test fun wordsSpreadOverFieldsStillMatch() {
        val idx = SearchIndex(listOf(
            SearchDoc(1, 0, "Abby Sen", listOf(SearchField(FieldKind.TITLE, "Abby Sen"), SearchField(FieldKind.LANGUAGE, "bangla bengali"), SearchField(FieldKind.GENRE, "Comedy|Drama"))),
            SearchDoc(2, 0, "Monpura", listOf(SearchField(FieldKind.TITLE, "Monpura"), SearchField(FieldKind.LANGUAGE, "bangla bengali"), SearchField(FieldKind.GENRE, "Romance|Drama"))),
            SearchDoc(3, 0, "The Hangover", listOf(SearchField(FieldKind.TITLE, "The Hangover"), SearchField(FieldKind.LANGUAGE, "english hollywood"), SearchField(FieldKind.GENRE, "Comedy"))),
        ))
        assertEquals(listOf("Abby Sen"), idx.search("bangla comedy").hits.map { it.title })
    }

    @Test fun peopleAreSearchable() {
        assertEquals("Inception", top("nolan").first())
        assertEquals("Inception", top("dicaprio").first())
    }

    @Test fun hyphenatedNamesMatchWithoutTheHyphen() {
        val idx = SearchIndex(listOf(
            SearchDoc(1, 0, "Spider-Man: No Way Home", listOf(
                SearchField(FieldKind.TITLE, "Spider-Man: No Way Home"),
                SearchField(FieldKind.ALT, "স্পাইডার-ম্যান: নো ওয়ে হোম"),
            )),
            SearchDoc(2, 0, "Spider Island", listOf(SearchField(FieldKind.TITLE, "Spider Island"))),
        ))
        for (q in listOf("spiderman", "spider man", "spider-man", "স্পাইডারম্যান")) {
            assertEquals("query $q", 1L, idx.search(q).hits.firstOrNull()?.id)
        }
    }

    @Test fun fastOnTheWholeCatalog() {
        assertTrue("index has ${docs.size} docs", docs.size > 3500)
        val queries = listOf("i", "in", "int", "inte", "interstellar", "avangers", "bhalobasa", "the", "money heist", "dune", "kgf", "pathan", "ধন্যবাদ", "spider man", "x")
        repeat(3) { queries.forEach { index.search(it) } } // warm up the JIT
        val times = queries.flatMap { q -> List(5) { val t = System.nanoTime(); index.search(q); (System.nanoTime() - t) / 1_000_000.0 } }.sorted()
        val p95 = times[(times.size * 0.95).toInt().coerceAtMost(times.lastIndex)]
        println("search p95 ${"%.1f".format(p95)} ms over ${docs.size} docs")
        // The stick is several times slower than a laptop, so the bar here is well under the 150 ms target.
        assertTrue("p95 $p95 ms", p95 < 30.0)
    }
}
