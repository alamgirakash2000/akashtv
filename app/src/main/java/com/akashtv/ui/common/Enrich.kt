package com.akashtv.ui.common

import com.akashtv.AppGraph
import com.akashtv.data.db.EnrichState
import com.akashtv.data.db.TitleEntity
import com.akashtv.data.enrich.EnrichmentQueue
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.launch

/**
 * Cards call [see] when they are composed. Ids are collected for a short moment and then
 * sent to the enrichment queue at the top priority, so what is on screen gets art first.
 */
class VisibleEnqueuer(private val graph: AppGraph) {
    private val pending = LinkedHashSet<Long>()
    private val sent = HashSet<Long>()
    private var flush: Job? = null

    fun see(t: TitleEntity) {
        if (t.enrichState != EnrichState.PENDING) return
        synchronized(this) {
            if (t.id in sent) return
            pending += t.id
            if (flush?.isActive == true) return
            flush = graph.scope.launch {
                delay(250)
                val ids = synchronized(this@VisibleEnqueuer) {
                    val list = pending.toList()
                    pending.clear()
                    sent += list
                    list
                }
                graph.enrichQueue.enqueue(ids, EnrichmentQueue.Priority.VISIBLE)
            }
        }
    }

    /** A title that comes back pending later (for example after a fix) can be asked for again. */
    fun forget(id: Long) = synchronized(this) { sent.remove(id) }
}

/**
 * Keeps a one-shot list of titles fresh: when enrichment finishes for a title in the list,
 * the new row is read back from the database. Titles merged away are dropped.
 */
fun refreshTitlesOnEnrich(
    graph: AppGraph,
    scope: kotlinx.coroutines.CoroutineScope,
    target: MutableStateFlow<List<TitleEntity>>,
): Job = scope.launch {
    graph.enrichQueue.done.buffer(256).chunkedByTime(800).collect { ids ->
        val current = target.value
        if (current.isEmpty()) return@collect
        val wanted = ids.toHashSet()
        val hit = current.filter { it.id in wanted }.map { it.id }
        if (hit.isEmpty()) return@collect
        val fresh = graph.db.titles().getAll(hit).associateBy { it.id }
        target.value = target.value.mapNotNull { t -> if (t.id in wanted) fresh[t.id] else t }
    }
}

/** Groups a stream of ids into lists, one list per time window. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
fun Flow<Long>.chunkedByTime(windowMs: Long): Flow<List<Long>> = kotlinx.coroutines.flow.channelFlow {
    val buf = ArrayList<Long>()
    var timer: Job? = null
    collect { id ->
        synchronized(buf) { buf += id }
        if (timer?.isActive != true) {
            timer = launch {
                delay(windowMs)
                val out = synchronized(buf) { buf.toList().also { buf.clear() } }
                if (out.isNotEmpty()) send(out)
            }
        }
    }
}
