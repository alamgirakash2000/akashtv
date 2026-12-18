package com.akashtv.core.text

/**
 * Bengali to Latin transliteration and a loose sound key for romanized Bangla.
 *
 * Romanized Bangla has no fixed spelling: "Bhalobasha", "Valobasa" and "Bhalobasa" are the
 * same word. [soundKey] folds these spellings together so search and matching can compare them.
 */
object Bangla {
    private const val VIRAMA = '্'
    private const val NUKTA = '়'

    private val independentVowels = mapOf(
        'অ' to "o", 'আ' to "a", 'ই' to "i", 'ঈ' to "i", 'উ' to "u", 'ঊ' to "u",
        'ঋ' to "ri", 'এ' to "e", 'ঐ' to "oi", 'ও' to "o", 'ঔ' to "ou",
    )

    private val vowelSigns = mapOf(
        'া' to "a", 'ি' to "i", 'ী' to "i", 'ু' to "u", 'ূ' to "u", 'ৃ' to "ri",
        'ে' to "e", 'ৈ' to "oi", 'ো' to "o", 'ৌ' to "ou",
    )

    private val consonants = mapOf(
        'ক' to "k", 'খ' to "kh", 'গ' to "g", 'ঘ' to "gh", 'ঙ' to "ng",
        'চ' to "ch", 'ছ' to "chh", 'জ' to "j", 'ঝ' to "jh", 'ঞ' to "n",
        'ট' to "t", 'ঠ' to "th", 'ড' to "d", 'ঢ' to "dh", 'ণ' to "n",
        'ত' to "t", 'থ' to "th", 'দ' to "d", 'ধ' to "dh", 'ন' to "n",
        'প' to "p", 'ফ' to "ph", 'ব' to "b", 'ভ' to "bh", 'ম' to "m",
        'য' to "j", 'র' to "r", 'ল' to "l", 'শ' to "sh", 'ষ' to "sh",
        'স' to "s", 'হ' to "h", '\u09DC' to "r", '\u09DD' to "rh", '\u09DF' to "y",
    )

    private val signs = mapOf('ং' to "ng", 'ঃ' to "h", 'ঁ' to "", 'ৎ' to "t", '।' to ".")

    /** Transliterate Bengali script to plain Latin letters. Other characters pass through. */
    fun toLatin(input: String): String {
        val s = input
            .replace("\u09A1\u09BC", "\u09DC")
            .replace("\u09A2\u09BC", "\u09DD")
            .replace("\u09AF\u09BC", "\u09DF")
        val out = StringBuilder(s.length + 8)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            val cons = consonants[c]
            when {
                cons != null -> {
                    out.append(cons)
                    var j = i + 1
                    if (j < s.length && s[j] == NUKTA) j++
                    val next = s.getOrNull(j)
                    when {
                        next == VIRAMA -> j++
                        next != null && vowelSigns.containsKey(next) -> {
                            out.append(vowelSigns.getValue(next)); j++
                        }
                        // Inherent vowel. It is usually silent at the end of a word.
                        next != null && isBengaliLetter(next) -> out.append('o')
                        else -> Unit
                    }
                    i = j
                    continue
                }
                independentVowels.containsKey(c) -> out.append(independentVowels.getValue(c))
                vowelSigns.containsKey(c) -> out.append(vowelSigns.getValue(c))
                signs.containsKey(c) -> out.append(signs.getValue(c))
                c in '০'..'৯' -> out.append('0' + (c - '০'))
                c == VIRAMA || c == NUKTA || c == '‌' || c == '‍' -> Unit
                else -> out.append(c)
            }
            i++
        }
        return out.toString()
    }

    private fun isBengaliLetter(c: Char) =
        consonants.containsKey(c) || independentVowels.containsKey(c) || c == '\u0982' || c == '\u0983'

    private val digraphs = listOf(
        "chh" to "c", "ch" to "c", "sh" to "s", "ph" to "f", "bh" to "b", "v" to "b",
        "kh" to "k", "gh" to "g", "th" to "t", "dh" to "d", "jh" to "j", "rh" to "r",
        "z" to "j", "q" to "k", "x" to "ks", "w" to "o", "ee" to "i", "oo" to "u", "ou" to "u",
        "ck" to "k", "ph" to "f",
    )

    private val glide = Regex("(?<=[aeiou])y(?=[aeiou])")

    /**
     * A loose sound key for one word of romanized Bangla (or any Latin word).
     * Aspiration, vowel length and the o/a spelling of the inherent vowel are folded away.
     */
    fun soundKeyWord(word: String): String {
        var w = word.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }
        if (w.isEmpty()) return w
        for ((a, b) in digraphs) w = w.replace(a, b)
        // y between vowels is a glide: "haoya" sounds like "haoa".
        w = glide.replace(w, "")
        w = w.replace('o', 'a')
        // h after another letter is mostly aspiration.
        w = w.first() + w.drop(1).replace("h", "")
        val sb = StringBuilder()
        for (c in w) if (sb.isEmpty() || sb.last() != c) sb.append(c)
        return sb.toString()
    }

    /** Sound key of a whole title. Bengali script is transliterated first. */
    fun soundKey(text: String): String =
        Text.norm(text).split(' ').filter { it.isNotEmpty() }.joinToString(" ") { soundKeyWord(it) }
}
