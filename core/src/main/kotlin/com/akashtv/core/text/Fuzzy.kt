package com.akashtv.core.text

import kotlin.math.max
import kotlin.math.min

/** String similarity in 0..100, the same definitions as rapidfuzz so the Python prototype ports 1:1. */
object Fuzzy {
    /** Indel based ratio: 100 * (1 - indel distance / total length). */
    fun ratio(a: String, b: String): Double {
        if (a.isEmpty() && b.isEmpty()) return 100.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val lcs = lcs(a, b)
        return 200.0 * lcs / (a.length + b.length)
    }

    private fun lcs(a: String, b: String): Int {
        val m = b.length
        var prev = IntArray(m + 1)
        var cur = IntArray(m + 1)
        for (i in 1..a.length) {
            for (j in 1..m) {
                cur[j] = if (a[i - 1] == b[j - 1]) prev[j - 1] + 1 else max(prev[j], cur[j - 1])
            }
            val t = prev; prev = cur; cur = t
            cur.fill(0)
        }
        return prev[m]
    }

    fun tokenSortRatio(a: String, b: String): Double =
        ratio(a.split(' ').filter { it.isNotEmpty() }.sorted().joinToString(" "), b.split(' ').filter { it.isNotEmpty() }.sorted().joinToString(" "))

    fun tokenSetRatio(a: String, b: String): Double {
        val ta = a.split(' ').filter { it.isNotEmpty() }.toSortedSet()
        val tb = b.split(' ').filter { it.isNotEmpty() }.toSortedSet()
        if (ta.isEmpty() || tb.isEmpty()) return 0.0
        val inter = ta.intersect(tb).sorted().joinToString(" ")
        val da = (ta - tb).sorted().joinToString(" ")
        val db = (tb - ta).sorted().joinToString(" ")
        if (inter.isNotEmpty() && (da.isEmpty() || db.isEmpty())) return 100.0
        val ca = listOf(inter, da).filter { it.isNotEmpty() }.joinToString(" ")
        val cb = listOf(inter, db).filter { it.isNotEmpty() }.joinToString(" ")
        return maxOf(ratio(inter, ca), ratio(inter, cb), ratio(ca, cb))
    }

    /** Best ratio of the shorter string against any same-length window of the longer one. */
    fun partialRatio(a: String, b: String): Double {
        val (s, l) = if (a.length <= b.length) a to b else b to a
        if (s.isEmpty()) return 0.0
        if (s.length == l.length) return ratio(s, l)
        var best = 0.0
        for (i in 0..(l.length - s.length)) {
            best = max(best, ratio(s, l.substring(i, min(l.length, i + s.length))))
            if (best >= 100.0) break
        }
        return best
    }
}
