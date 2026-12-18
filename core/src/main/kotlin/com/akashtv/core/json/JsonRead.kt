package com.akashtv.core.json

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Lenient readers. Xtream panels send the same field as a string, a number, null,
 * an empty array or an object depending on the panel version.
 */
fun JsonObject.str(key: String): String? {
    val e = this[key] ?: return null
    if (e is JsonNull) return null
    if (e !is JsonPrimitive) return null
    val s = e.content.trim()
    return s.ifEmpty { null }
}

fun JsonObject.long(key: String): Long? {
    val s = str(key) ?: return null
    return s.toLongOrNull() ?: s.toDoubleOrNull()?.toLong()
}

fun JsonObject.int(key: String): Int? = long(key)?.toInt()

fun JsonObject.double(key: String): Double? = str(key)?.replace(',', '.')?.toDoubleOrNull()

fun JsonObject.bool(key: String): Boolean = when (str(key)?.lowercase()) {
    "1", "true", "yes" -> true
    else -> false
}

fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray

/** A list of strings from an array of strings, or from one string. */
fun JsonObject.strings(key: String): List<String> = when (val e = this[key]) {
    is JsonArray -> e.mapNotNull { (it as? JsonPrimitive)?.content?.trim()?.ifEmpty { null } }
    is JsonPrimitive -> listOfNotNull(e.content.trim().ifEmpty { null }).filter { it != "null" }
    else -> emptyList()
}

fun JsonElement?.asObject(): JsonObject? = this as? JsonObject
