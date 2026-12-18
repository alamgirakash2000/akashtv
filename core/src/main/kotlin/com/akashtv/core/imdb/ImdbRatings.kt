package com.akashtv.core.imdb

import java.io.InputStream
import java.util.zip.GZIPInputStream

data class ImdbRating(val imdbId: String, val rating: Double, val votes: Int)

/**
 * Reads IMDb's title.ratings.tsv.gz once, line by line, and keeps only the ids that are in the
 * library. The file has about 1.5 million rows, so nothing else is held in memory.
 */
object ImdbRatings {
    const val URL = "https://datasets.imdbws.com/title.ratings.tsv.gz"

    fun read(gz: InputStream, wanted: Set<String>, onRow: (ImdbRating) -> Unit): Int {
        var kept = 0
        GZIPInputStream(gz, 1 shl 16).bufferedReader(Charsets.UTF_8).useLines { lines ->
            for (line in lines) {
                if (!line.startsWith("tt")) continue
                val t1 = line.indexOf('\t')
                if (t1 < 0) continue
                val id = line.substring(0, t1)
                if (id !in wanted) continue
                val t2 = line.indexOf('\t', t1 + 1)
                if (t2 < 0) continue
                val rating = line.substring(t1 + 1, t2).toDoubleOrNull() ?: continue
                val votes = line.substring(t2 + 1).trim().toIntOrNull() ?: continue
                onRow(ImdbRating(id, rating, votes))
                kept++
            }
        }
        return kept
    }

    /** "IMDb 7.8" style text plus a short vote count like "1.2M" or "34K". */
    fun votesShort(votes: Int): String = when {
        votes >= 1_000_000 -> String.format("%.1fM", votes / 1_000_000.0).replace(".0M", "M")
        votes >= 1_000 -> "${votes / 1000}K"
        else -> votes.toString()
    }
}
