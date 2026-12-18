package com.akashtv.core.epg

import com.akashtv.core.TestFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import java.io.File
import java.util.zip.GZIPInputStream

class XmltvTest {
    private class Collect : XmltvSink {
        val channels = HashMap<String, List<String>>()
        var programmes = 0
        var bad = 0
        val titles = ArrayList<String>()
        override fun channel(id: String, names: List<String>, icon: String?) { channels[id] = names }
        override fun programme(channelId: String, startMs: Long, stopMs: Long, title: String, description: String?, category: String?) {
            programmes++
            if (stopMs <= startMs || title.isBlank()) bad++
            if (titles.size < 50_000) titles += title
        }
    }

    private fun parse(f: File): Collect {
        val c = Collect()
        val input = if (f.name.endsWith(".gz")) GZIPInputStream(f.inputStream(), 1 shl 16) else f.inputStream()
        input.bufferedReader(Charsets.UTF_8).use { XmltvParser(it).parse(c) }
        return c
    }

    @Test fun parsesSmallDocument() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
            <tv><channel id="a.uk"><display-name>Sky Sports Main Event</display-name><display-name lang="en">SS Main</display-name><icon src="http://x/logo.png"/></channel>
            <programme start="20261217190000 +0000" stop="20261217211500 +0000" channel="a.uk"><title lang="en">Live: Arsenal v Chelsea &amp; more</title><desc>Premier League</desc><category>Football</category></programme>
            <programme start="20261217211500 +0100" stop="20261217220000 +0100" channel="a.uk"><title>Goals &#39;n&#39; Glory</title></programme>
            </tv>"""
        val c = Collect()
        XmltvParser(xml.reader()).parse(c)
        assertEquals(listOf("Sky Sports Main Event", "SS Main"), c.channels["a.uk"])
        assertEquals(2, c.programmes)
        assertEquals(0, c.bad)
        assertEquals("Live: Arsenal v Chelsea & more", c.titles[0])
        assertEquals("Goals 'n' Glory", c.titles[1])
    }

    @Test fun timeOffsets() {
        assertEquals(XmltvParser.parseTime("20261217140000 +0000"), XmltvParser.parseTime("20261217150000 +0100"))
        assertEquals(XmltvParser.parseTime("20261217140000"), XmltvParser.parseTime("20261217083000 -0530"))
        assertEquals(null, XmltvParser.parseTime("2026"))
    }

    @Test fun providerGuideFile() {
        val f = TestFiles.data("raw/xmltv.xml")
        assumeNotNull(f)
        val c = parse(f!!)
        assertTrue(c.channels.isNotEmpty())
        assertEquals(0, c.bad)
        println("provider xmltv: ${c.channels.size} channels, ${c.programmes} programmes")
    }

    @Test fun publicGuideFiles() {
        val dir = TestFiles.data("raw/epg")
        assumeNotNull(dir)
        val files = dir!!.listFiles { x -> x.name.endsWith(".xml.gz") }!!.sortedBy { it.name }
        var football = 0
        for (f in files) {
            // Some feeds answered with an HTML error page when the dump was made.
            val magic = f.inputStream().use { byteArrayOf(it.read().toByte(), it.read().toByte()) }
            if (magic[0] != 0x1f.toByte() || magic[1] != 0x8b.toByte()) { println("${f.name}: not a gzip file, skipped"); continue }
            val t0 = System.currentTimeMillis()
            val c = parse(f)
            val ms = System.currentTimeMillis() - t0
            val matches = c.titles.count { Football.parseMatch(it) != null }
            football += matches
            println("${f.name}: ${c.channels.size} channels, ${c.programmes} programmes, $matches football titles, $ms ms")
            assertTrue(f.name, c.bad * 100 <= c.programmes)
        }
        assertTrue("football titles found $football", football > 20)
    }
}
