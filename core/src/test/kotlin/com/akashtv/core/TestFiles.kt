package com.akashtv.core

import java.io.File

/** Test inputs. Names live in test resources. Bigger raw dumps live in data/ and are optional. */
object TestFiles {
    val root: File? = System.getProperty("akashtv.root")?.let(::File)
    val live: Boolean = System.getProperty("akashtv.live") == "true"

    fun lines(resource: String): List<String> =
        TestFiles::class.java.getResourceAsStream("/$resource")!!.bufferedReader(Charsets.UTF_8).readLines()

    /** A file under data/, or null when the dump is not on this machine. */
    fun data(path: String): File? = root?.resolve("data/$path")?.takeIf { it.exists() }
}
