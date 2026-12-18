package com.akashtv.core.epg

import java.io.Reader
import java.util.Calendar
import java.util.TimeZone

/** Receives guide data as the file streams past. Return false from [wantChannel] to skip a channel's programmes. */
interface XmltvSink {
    fun channel(id: String, names: List<String>, icon: String?) {}
    fun wantProgrammes(channelId: String): Boolean = true
    fun programme(channelId: String, startMs: Long, stopMs: Long, title: String, description: String?, category: String?)
}

/**
 * A small streaming XMLTV reader. Android has no StAX and guide files can be tens of
 * megabytes, so this walks the text once and keeps only the element being read.
 */
class XmltvParser(private val reader: Reader) {
    private val buf = CharArray(64 * 1024)
    private var len = 0
    private var pos = 0

    private fun read(): Int {
        if (pos >= len) {
            len = reader.read(buf)
            pos = 0
            if (len <= 0) return -1
        }
        return buf[pos++].code
    }

    fun parse(sink: XmltvSink) {
        var chId: String? = null
        val chNames = ArrayList<String>()
        var chIcon: String? = null
        var pChannel: String? = null
        var pStart = 0L
        var pStop = 0L
        var pTitle: String? = null
        var pDesc: String? = null
        var pCat: String? = null
        var skipProgramme = false
        var textTarget: String? = null
        val text = StringBuilder()

        while (true) {
            val c = read()
            if (c == -1) break
            if (c != '<'.code) {
                if (textTarget != null) text.append(c.toChar())
                continue
            }
            val tag = readTag() ?: continue
            when {
                tag.closing -> {
                    when (tag.name) {
                        "display-name" -> if (chId != null) decode(text).trim().takeIf { it.isNotEmpty() }?.let(chNames::add)
                        "title" -> if (pChannel != null && pTitle == null) pTitle = decode(text).trim()
                        "desc" -> if (pChannel != null && pDesc == null) pDesc = decode(text).trim().ifEmpty { null }
                        "category" -> if (pChannel != null && pCat == null) pCat = decode(text).trim().ifEmpty { null }
                        "channel" -> {
                            chId?.let { sink.channel(it, chNames.toList(), chIcon) }
                            chId = null; chNames.clear(); chIcon = null
                        }
                        "programme" -> {
                            val ch = pChannel
                            if (ch != null && !skipProgramme && pStart > 0 && pStop > pStart) {
                                sink.programme(ch, pStart, pStop, pTitle ?: "", pDesc, pCat)
                            }
                            pChannel = null; pTitle = null; pDesc = null; pCat = null; skipProgramme = false
                        }
                    }
                    textTarget = null
                    text.setLength(0)
                }
                else -> {
                    when (tag.name) {
                        "channel" -> { chId = tag.attrs["id"]; chNames.clear(); chIcon = null }
                        "icon" -> if (chId != null) chIcon = tag.attrs["src"]
                        "programme" -> {
                            pChannel = tag.attrs["channel"]
                            skipProgramme = pChannel == null || !sink.wantProgrammes(pChannel!!)
                            pStart = tag.attrs["start"]?.let(::parseTime) ?: 0
                            pStop = tag.attrs["stop"]?.let(::parseTime) ?: 0
                            if (tag.selfClosing) pChannel = null
                        }
                    }
                    if (!tag.selfClosing && tag.name in textTags && !skipProgramme) {
                        textTarget = tag.name
                        text.setLength(0)
                    }
                }
            }
        }
    }

    private val textTags = setOf("display-name", "title", "desc", "category")

    private class Tag(val name: String, val closing: Boolean, val selfClosing: Boolean, val attrs: Map<String, String>)

    /** Reads after '<' up to the matching '>'. Returns null for declarations and comments. */
    private fun readTag(): Tag? {
        val sb = StringBuilder()
        var c = read()
        if (c == '!'.code) {
            // Comment, CDATA or DOCTYPE.
            val head = StringBuilder()
            repeat(2) { val x = read(); if (x != -1) head.append(x.toChar()) }
            if (head.toString() == "--") {
                var a = 0; var b = 0
                while (true) {
                    val x = read(); if (x == -1) return null
                    if (a == '-'.code && b == '-'.code && x == '>'.code) return null
                    a = b; b = x
                }
            }
            while (c != -1 && c != '>'.code) c = read()
            return null
        }
        if (c == '?'.code) {
            while (c != -1 && c != '>'.code) c = read()
            return null
        }
        var quote = 0
        while (c != -1) {
            if (quote != 0) {
                if (c == quote) quote = 0
            } else if (c == '"'.code || c == '\''.code) {
                quote = c
            } else if (c == '>'.code) break
            sb.append(c.toChar())
            c = read()
        }
        var s = sb.toString()
        val closing = s.startsWith("/")
        if (closing) s = s.substring(1)
        val selfClosing = s.endsWith("/")
        if (selfClosing) s = s.dropLast(1)
        val nameEnd = s.indexOfFirst { it.isWhitespace() }.let { if (it < 0) s.length else it }
        val name = s.substring(0, nameEnd)
        val attrs = HashMap<String, String>()
        var i = nameEnd
        while (i < s.length) {
            while (i < s.length && s[i].isWhitespace()) i++
            val eq = s.indexOf('=', i)
            if (eq < 0) break
            val key = s.substring(i, eq).trim()
            var j = eq + 1
            while (j < s.length && s[j].isWhitespace()) j++
            if (j >= s.length) break
            val q = s[j]
            if (q == '"' || q == '\'') {
                val end = s.indexOf(q, j + 1).let { if (it < 0) s.length else it }
                attrs[key] = decode(s.substring(j + 1, end))
                i = end + 1
            } else {
                val end = s.indexOfFirst(j) { it.isWhitespace() }
                attrs[key] = decode(s.substring(j, end))
                i = end
            }
        }
        return Tag(name, closing, selfClosing, attrs)
    }

    private inline fun String.indexOfFirst(from: Int, pred: (Char) -> Boolean): Int {
        for (k in from until length) if (pred(this[k])) return k
        return length
    }

    companion object {
        fun decode(s: CharSequence): String {
            if (s.indexOf('&') < 0) return s.toString()
            val out = StringBuilder(s.length)
            var i = 0
            while (i < s.length) {
                val ch = s[i]
                if (ch == '&') {
                    val semi = s.indexOf(';', i)
                    if (semi in (i + 2)..(i + 10)) {
                        val ent = s.substring(i + 1, semi)
                        val rep = when {
                            ent == "amp" -> "&"
                            ent == "lt" -> "<"
                            ent == "gt" -> ">"
                            ent == "quot" -> "\""
                            ent == "apos" -> "'"
                            ent.startsWith("#x") -> ent.drop(2).toIntOrNull(16)?.let { String(Character.toChars(it)) }
                            ent.startsWith("#") -> ent.drop(1).toIntOrNull()?.let { String(Character.toChars(it)) }
                            else -> null
                        }
                        if (rep != null) {
                            out.append(rep); i = semi + 1; continue
                        }
                    }
                }
                out.append(ch)
                i++
            }
            return out.toString()
        }

        private fun CharSequence.indexOf(c: Char, from: Int = 0): Int {
            for (k in from until length) if (this[k] == c) return k
            return -1
        }

        /** "20261209090000 +0600" to epoch ms. A missing offset means UTC. */
        fun parseTime(s: String): Long? {
            val t = s.trim()
            if (t.length < 12) return null
            val digits = t.takeWhile { it.isDigit() }
            if (digits.length < 12) return null
            val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
            cal.clear()
            cal.set(
                digits.substring(0, 4).toInt(), digits.substring(4, 6).toInt() - 1, digits.substring(6, 8).toInt(),
                digits.substring(8, 10).toInt(), digits.substring(10, 12).toInt(),
                if (digits.length >= 14) digits.substring(12, 14).toInt() else 0,
            )
            var ms = cal.timeInMillis
            val rest = t.substring(digits.length).trim()
            if (rest.length >= 5 && (rest[0] == '+' || rest[0] == '-')) {
                val h = rest.substring(1, 3).toIntOrNull() ?: 0
                val m = rest.substring(3, 5).toIntOrNull() ?: 0
                val off = (h * 60 + m) * 60_000L
                ms -= if (rest[0] == '+') off else -off
            }
            return ms
        }
    }
}
