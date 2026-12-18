package com.akashtv.core.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The newest AkashTV release on GitHub. UPDATE_URL looks like
 * https://github.com/<user>/AkashTV/releases/latest/download/AkashTV.apk and the release tags
 * look like v1.2.0.
 */
object Releases {
    private val ownerIn = Regex("""^https://github\.com/([A-Za-z0-9-]+)/AkashTV/releases/""", RegexOption.IGNORE_CASE)
    private val json = Json { ignoreUnknownKeys = true }

    /** The GitHub user from the update link, or null when the link is empty or points elsewhere. */
    fun owner(updateUrl: String): String? = ownerIn.find(updateUrl.trim())?.groupValues?.get(1)

    fun latestApi(owner: String) = "https://api.github.com/repos/$owner/AkashTV/releases/latest"

    /** "v1.2.0" or "1.2.0" to [1, 2, 0]. Null when it is not a version. */
    fun version(tag: String): List<Int>? {
        val parts = tag.trim().removePrefix("v").removePrefix("V").split('.')
        if (parts.isEmpty() || parts.size > 4) return null
        return parts.map { it.toIntOrNull()?.takeIf { n -> n >= 0 } ?: return null }
    }

    /** True when [tag] is a higher version than [current]. Missing parts count as 0. */
    fun isNewer(tag: String, current: String): Boolean {
        val a = version(tag) ?: return false
        val b = version(current) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** tag_name from the GitHub API answer. */
    fun tagFrom(body: String): String? = runCatching {
        json.parseToJsonElement(body).jsonObject["tag_name"]?.jsonPrimitive?.content
    }.getOrNull()?.takeIf { version(it) != null }
}
