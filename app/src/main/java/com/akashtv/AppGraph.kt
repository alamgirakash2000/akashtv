package com.akashtv

import android.app.Application
import com.akashtv.core.tmdb.RateLimiter
import com.akashtv.core.tmdb.TmdbCache
import com.akashtv.core.tmdb.TmdbClient
import com.akashtv.data.LibraryRepository
import com.akashtv.data.PlaybackRepositoryImpl
import com.akashtv.data.RecRepository
import com.akashtv.data.Session
import com.akashtv.data.Settings
import com.akashtv.data.UpdateCheck
import com.akashtv.data.UserRepository
import com.akashtv.data.db.AppDatabase
import com.akashtv.data.db.HttpCacheEntity
import com.akashtv.data.enrich.EnrichmentQueue
import com.akashtv.data.enrich.Enricher
import com.akashtv.data.search.SearchRepository
import com.akashtv.data.sync.CatalogSync
import com.akashtv.data.sync.GuideSync
import com.akashtv.data.sync.MetaSync
import com.akashtv.data.sync.SyncManager
import com.akashtv.player.PlaybackRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors

/** Small manual dependency graph. One instance per process. */
class AppGraph(val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * Background work that can wait: enrichment and the search index. The threads run at the
     * lowest priority so they never take time from scrolling or the player.
     */
    private fun lowPriority(threads: Int, name: String): CoroutineDispatcher =
        Executors.newFixedThreadPool(threads) { r ->
            Thread(r, name).apply { priority = Thread.MIN_PRIORITY; isDaemon = true }
        }.asCoroutineDispatcher()
    private val enrichThreads = lowPriority(2, "akash-enrich")
    private val indexThread = lowPriority(1, "akash-index")
    val db: AppDatabase = AppDatabase.build(app)
    val settings = Settings(app)
    val session = Session(app, settings)

    /** Only small TMDB answers are cached raw: searches, seasons, person credits and trending. Details are stored parsed. */
    private val tmdbCache = object : TmdbCache {
        private fun cacheable(key: String) =
            key.startsWith("search/") || key.contains("/season/") || key.startsWith("trending/") || key.startsWith("person/")
        override fun get(key: String, maxAgeMs: Long): String? {
            if (!cacheable(key)) return null
            val e = db.cache().get(key) ?: return null
            val age = System.currentTimeMillis() - e.at
            return if (age <= minOf(maxAgeMs, 7L * 86_400_000)) e.body else null
        }
        override fun put(key: String, body: String) {
            if (cacheable(key)) db.cache().put(HttpCacheEntity(key, body, System.currentTimeMillis()))
        }
    }

    val tmdb = TmdbClient(BuildConfig.TMDB_API_KEY, session.http, RateLimiter(20), tmdbCache)
    val users = UserRepository(db, settings)
    val enricher = Enricher(db, tmdb) { session.xtream() }
    val enrichQueue = EnrichmentQueue(CoroutineScope(SupervisorJob() + enrichThreads), enricher)
    val recs = RecRepository(db, users, scope, settings)
    val library = LibraryRepository(db, users, recs, settings, scope)
    val search = SearchRepository(db, scope, indexThread)
    val catalogSync = CatalogSync(db)
    val guideSync = GuideSync(db, session.http, settings)
    val meta = MetaSync(db, session.http, tmdb)
    val updates = UpdateCheck(settings, session.http)
    val sync = SyncManager(this)

    private val realPlayback: PlaybackRepository =
        PlaybackRepositoryImpl(db, session, users, settings) { _ -> recs.refresh() }

    /** Debug tools can swap in a fake repository for player tests. */
    @Volatile var playbackOverride: PlaybackRepository? = null

    val playback: PlaybackRepository get() = playbackOverride ?: realPlayback
}
