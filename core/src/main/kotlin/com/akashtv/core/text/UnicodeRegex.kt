package com.akashtv.core.text

/**
 * A regex where \s, \d, \w and \b follow Unicode, as they do in Python. On the JVM that needs the
 * (?U) flag. Android uses ICU, which rejects (?U) but already treats these classes as Unicode,
 * so there the pattern is compiled without it.
 */
fun unicodeRegex(pattern: String): Regex =
    runCatching { Regex("(?U)$pattern") }.getOrElse { Regex(pattern) }
