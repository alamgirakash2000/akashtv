package com.akashtv.core.epg

import com.akashtv.core.text.Fuzzy
import com.akashtv.core.text.Text

/**
 * Decides which guide channel each live channel gets.
 *
 * The provider's epg_channel_id is unreliable: "IONPlus" sits on Sport TV 1, beIN SPORTS,
 * WWE Network and four more, "ts246" on Star Sports Select 1 and three others. So an id only
 * counts when no unrelated channel shares it and the guide channel's name fits ours. Everything
 * else is matched by the cleaned channel name. In the end one guide channel serves one channel,
 * or several copies of the same channel ("Jamuna TV" and "Jamuna TV (bkup)"), never two
 * different channels.
 */
object GuideMatch {
    data class Channel(val id: Long, val name: String, val epgId: String?) {
        val key: String = ChannelKeys.key(name)
    }

    /** guideKey is "source|id". */
    data class Candidate(val channelId: Long, val guideKey: String, val score: Int)

    const val ID_SCORE = 100
    const val SAME_KEY_SCORE = 98
    const val MIN_FUZZY = 88

    /** Provider ids used by channels with different names. They tell nothing about a channel. */
    fun sharedIds(channels: List<Channel>): Set<String> =
        channels.filter { !it.epgId.isNullOrBlank() }
            .groupBy { it.epgId!!.trim().lowercase() }
            .filterValues { list -> list.map { it.key }.distinct().size > 1 }
            .keys

    /** The guide channel's own name fits our channel: close names and the same numbers. */
    fun nameFits(ours: String, theirs: String): Boolean {
        if (!ChannelKeys.sameNumbers(ours, theirs)) return false
        val a = ChannelKeys.key(ours)
        val b = ChannelKeys.key(theirs)
        if (a.isEmpty() || b.isEmpty()) return false
        return a == b || Fuzzy.ratio(a, b) >= 75 || Fuzzy.ratio(Text.norm(ours), Text.norm(theirs)) >= 70
    }

    /**
     * Candidates from one guide channel. byKey maps a channel key to our channels with that key.
     */
    fun candidates(
        guideKey: String,
        guideId: String,
        names: List<String>,
        channels: List<Channel>,
        byKey: Map<String, List<Channel>>,
        shared: Set<String>,
    ): List<Candidate> {
        val out = ArrayList<Candidate>()
        val id = guideId.trim().lowercase()
        if (id !in shared) {
            for (ch in channels) {
                if (ch.epgId != null && ch.epgId.trim().equals(id, true) && names.any { nameFits(ch.name, it) }) {
                    out += Candidate(ch.id, guideKey, ID_SCORE)
                }
            }
        }
        for (theirName in names.distinctBy { ChannelKeys.key(it) }) {
            val tk = ChannelKeys.key(theirName)
            if (tk.length < 2) continue
            byKey[tk]?.forEach { ch -> if (ChannelKeys.sameNumbers(ch.name, theirName)) out += Candidate(ch.id, guideKey, SAME_KEY_SCORE) }
            for (ch in channels) {
                val ok = ch.key
                if (ok.length < 2 || ok == tk || ok[0] != tk[0] || kotlin.math.abs(ok.length - tk.length) > 3) continue
                // Numbered channels must carry the same number: "Sport TV 1" is not "Sport TV+".
                if (!ChannelKeys.sameNumbers(ch.name, theirName)) continue
                val r = Fuzzy.ratio(ok, tk).toInt()
                if (r >= MIN_FUZZY) out += Candidate(ch.id, guideKey, r)
            }
        }
        return out
    }

    /**
     * One guide per channel. Best scores are placed first. A guide channel already taken stays
     * with its channel and the copies of it, so another channel moves on to its next choice.
     * Guides without programmes are skipped. Ties go to the guide with more programmes.
     */
    fun choose(channels: List<Channel>, candidates: List<Candidate>, programmes: (String) -> Int): Map<Long, String> {
        val keyOf = channels.associate { it.id to it.key }
        val ordered = candidates
            .filter { programmes(it.guideKey) > 0 }
            .groupBy { it.channelId to it.guideKey }
            .map { (_, l) -> l.maxBy { it.score } }
            .sortedWith(compareByDescending<Candidate> { it.score }.thenByDescending { programmes(it.guideKey) }.thenBy { it.channelId })
        val chosen = HashMap<Long, String>()
        val owner = HashMap<String, String>()
        for (c in ordered) {
            if (c.channelId in chosen) continue
            val key = keyOf[c.channelId] ?: continue
            val taken = owner[c.guideKey]
            if (taken != null && taken != key) continue
            chosen[c.channelId] = c.guideKey
            owner[c.guideKey] = key
        }
        return chosen
    }
}
