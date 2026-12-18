package com.akashtv.live

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import com.akashtv.core.xtream.XtreamClient
import com.akashtv.core.xtream.XtreamCredentials
import com.akashtv.data.db.AppDatabase
import com.akashtv.data.db.Migrations
import okhttp3.OkHttpClient
import java.io.File
import java.util.Properties
import java.util.concurrent.TimeUnit

/**
 * Tests against the real account. They run only with -Plive=true and read the account from
 * secrets/akashtv.env. Nothing from that file is ever printed.
 */
object LiveEnv {
    val root = File(System.getProperty("akashtv.root") ?: ".")
    val enabled = System.getProperty("akashtv.live") == "true" && File(root, "secrets/akashtv.env").exists()
    val out = File(root, "app/build/live").apply { mkdirs() }

    private val props by lazy {
        Properties().apply { File(root, "secrets/akashtv.env").reader(Charsets.UTF_8).use { load(it) } }
    }

    private fun prop(key: String) = props.getProperty(key)?.trim()?.trim('"').orEmpty()

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .build()
    }

    fun xtream() = XtreamClient(XtreamCredentials(prop("XTREAM_SERVER"), prop("XTREAM_USERNAME"), prop("XTREAM_PASSWORD")), http)

    fun tmdbKey() = prop("TMDB_API_KEY")

    fun openDb(context: Context, file: File): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, file.absolutePath)
            .addMigrations(*Migrations.ALL)
            .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
            .build()

    fun deleteDb(file: File) {
        listOf("", "-wal", "-shm", "-journal").forEach { File(file.path + it).delete() }
    }
}
