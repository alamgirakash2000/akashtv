package com.akashtv.core.epg

import com.akashtv.core.text.Text

/** Short keys for matching live channel names against guide channel names. */
object ChannelKeys {
    private val brackets = Regex("\\(.*?\\)|\\[.*?]")
    private val junk = Regex("\\b(hd|fhd|uhd|4k|sd|live|bdix|tv|channel|hevc|\\+1)\\b")
    private val country = Regex("\\b(uk|us|usa|in|ind|india|au|za|ie|pt|bd|pk|ca|nz|my)\\b")
    private val letterDigit = Regex("(?<=[a-z])(?=\\d)|(?<=\\d)(?=[a-z])")
    private val digits = Regex("\\d+")

    /**
     * "Sport TV 1 HD" and "SPORT TV1" both become "sport1". Letters and digits are split first so
     * "tv1" loses its "tv" like "tv 1" does. Quality marks, "tv", "channel" and country codes go.
     */
    fun key(name: String): String {
        var s = Text.norm(brackets.replace(name, " "))
        s = junk.replace(s, " ")
        s = letterDigit.replace(s, " ")
        s = junk.replace(s, " ")
        s = country.replace(s, " ")
        return s.replace(" ", "")
    }

    /** The numbers in a name, so "Sport TV 1" never takes the guide of "Sport TV 2" or plain "Sport TV". */
    fun numbers(name: String): List<String> =
        digits.findAll(letterDigit.replace(Text.norm(brackets.replace(name, " ")), " ")).map { it.value.trimStart('0') }.toList()

    fun sameNumbers(a: String, b: String) = numbers(a) == numbers(b)
}
