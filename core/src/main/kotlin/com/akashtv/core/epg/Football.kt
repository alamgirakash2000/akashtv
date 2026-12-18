package com.akashtv.core.epg

/** Football helpers for the "Football Live" row. */
object Football {
    /**
     * The competitions the row is about. top marks Champions League and Premier League, which
     * go before the others when several matches are on.
     */
    enum class League(val label: String, val top: Boolean, private val patterns: List<Regex>) {
        CHAMPIONS_LEAGUE("Champions League", true, listOf(Regex("(?i)champions league"), Regex("(?i)\\bucl\\b"), Regex("(?i)liga dos campe"), Regex("(?i)liga de campeones"))),
        PREMIER_LEAGUE("Premier League", true, listOf(Regex("(?i)(?<!indian |bangladesh |caribbean |lanka |women's |womens )premier league(?! 2)"), Regex("(?i)\\bepl\\b"), Regex("^PL\\b[^A-Za-z]"))),
        EUROPA_LEAGUE("Europa League", false, listOf(Regex("(?i)europa league"), Regex("(?i)liga europa"), Regex("(?i)\\buel\\b"))),
        LA_LIGA("La Liga", false, listOf(Regex("(?i)\\bla ?liga\\b"))),
        BUNDESLIGA("Bundesliga", false, listOf(Regex("(?i)(?<!2\\. )bundesliga"))),
        SERIE_A("Serie A", false, listOf(Regex("(?i)serie a\\b"))),
        LIGUE_1("Ligue 1", false, listOf(Regex("(?i)ligue 1\\b"))),
        DOMESTIC_CUP("Cup", false, listOf(
            Regex("(?i)\\bfa cup\\b"), Regex("(?i)carabao"), Regex("(?i)\\befl cup\\b"), Regex("(?i)copa del rey"),
            Regex("(?i)dfb.?pokal"), Regex("(?i)coppa italia"), Regex("(?i)coupe de france"), Regex("(?i)community shield"),
        ));

        fun matches(text: String) = patterns.any { it.containsMatchIn(text) }
    }

    data class Match(val home: String, val away: String, val league: League?, val live: Boolean) {
        val label: String get() = "$home vs $away"
    }

    private val notLive = Regex(
        "(?i)\\b(HL|highlights?|resumo|rescaldo|best of|review|classics?|reload|preview|magazine|weekly|show|mini|replay|rewind|greatest|goals of)\\b",
    )
    private val liveMark = Regex("(?i)(^live\\b|\\blive:|\\(direto\\)|\\bdireto\\b|en vivo|\\(l\\)|\\blive\\b)")
    private val vs = Regex("\\s+(?:vs\\.?|v\\.?|x|-)\\s+", RegexOption.IGNORE_CASE)
    private val sideJunk = Regex("(?i)\\s*(\\(.*?\\)|\\[.*?]|;.*$|,.*$|\\|.*$)")
    private val prefixSplit = Regex("\\s*(?::|\\s-\\s)\\s*")
    private val footballWords = Regex("(?i)(football|soccer|futebol|f[uú]tbol|\\bfc\\b|united|city|real|athletic|sporting|inter\\b|milan|juventus|bayern|barcelona|arsenal|chelsea|liverpool|tottenham|benfica|porto|ajax|psg)")

    private fun cleanSide(s: String): String =
        sideJunk.replace(s, "").replace(Regex("(?i)^(live|direto)\\b\\s*:?\\s*"), "").trim().trim('-', ':', ' ')

    /**
     * Finds "Team A vs Team B" in a guide title. Guide formats seen: "Arsenal vs. Chelsea",
     * "Live: Arsenal v Chelsea", "UEFA Conference League 26/27 - Ajax x Getafe (Direto)",
     * "Manchester City vs. Sunderland; Premier League".
     */
    fun parseMatch(title: String, description: String? = null, category: String? = null): Match? {
        if (title.isBlank()) return null
        // Work on the part after the last prefix that still holds the two sides.
        var body = title
        val parts = title.split(prefixSplit)
        if (parts.size > 1) {
            val withVs = parts.indexOfLast { vs.containsMatchIn(" $it ") && it.length > 4 }
            if (withVs >= 0) body = parts[withVs]
        }
        val m = Regex("^(.{2,48}?)\\s+(?:vs\\.?|v\\.?|x)\\s+(.{2,48})$", RegexOption.IGNORE_CASE).find(cleanSide(body).let { it.ifEmpty { body } })
            ?: Regex("(.{2,48}?)\\s+(?:vs\\.?|v\\.?)\\s+(.{2,48})", RegexOption.IGNORE_CASE).find(body)
            ?: return null
        val home = cleanSide(m.groupValues[1])
        val away = cleanSide(m.groupValues[2])
        if (home.length < 2 || away.length < 2) return null
        if (home.any { it.isDigit() } && home.length <= 3) return null
        val all = listOfNotNull(title, description, category).joinToString(" ")
        // Cricket, tennis and fights use "v" too. Keep only football or unknown sport with a league hint.
        val sportHint = Regex("(?i)(cricket|odi|t20|test\\b|ufc|boxing|rugby|tennis|nba|nfl|nhl|darts|snooker|euroleague|basket|hockey|wwe|f1|golf)")
        if (sportHint.containsMatchIn(all)) return null
        val league = League.entries.firstOrNull { it.matches(all) } ?: if (otherCompetition.containsMatchIn(all)) null else clubLeague(home, away)
        val live = !notLive.containsMatchIn(title) && (liveMark.containsMatchIn(title) || league != null || footballWords.containsMatchIn(all))
        return Match(home, away, league, live && !notLive.containsMatchIn(all.take(200)))
    }

    fun isHighlight(title: String) = notLive.containsMatchIn(title)

    /** Competitions outside the row. When the guide names one, club names do not make it a top league match. */
    private val otherCompetition = Regex(
        "(?i)(conference league|liga portugal|primeira liga|ta[cç]a|eredivisie|\\bmls\\b|championship|league one|league two|" +
            "scottish|premiership|saudi|serie b|2\\. bundesliga|segunda|ligue 2|super lig|\\bisl\\b|a-league|j\\.?league|k league|" +
            "libertadores|sudamericana|friendl|\\buwcl\\b|frauen|femenin|\\bu-?(17|19|21|23)\\b|youth|women|\\bwsl\\b|premier league 2|efl trophy|national league)",
    )

    /**
     * Clubs of the five big leagues, so a guide title like "Liverpool vs Brentford" counts as a
     * top league match even when it does not name the league.
     */
    private val clubs: Map<League, List<String>> = mapOf(
        League.PREMIER_LEAGUE to listOf(
            "arsenal", "aston villa", "bournemouth", "afc bournemouth", "brentford", "brighton", "brighton and hove albion",
            "burnley", "chelsea", "crystal palace", "everton", "fulham", "leeds", "leeds united", "liverpool",
            "manchester city", "man city", "manchester united", "man united", "man utd", "newcastle", "newcastle united",
            "nottingham forest", "nott m forest", "sunderland", "tottenham", "tottenham hotspur", "spurs", "west ham",
            "west ham united", "wolves", "wolverhampton", "wolverhampton wanderers", "leicester", "leicester city", "southampton", "ipswich", "ipswich town",
        ),
        League.LA_LIGA to listOf(
            "real madrid", "barcelona", "barca", "atletico madrid", "atletico de madrid", "athletic bilbao", "athletic club",
            "real sociedad", "real betis", "betis", "villarreal", "sevilla", "valencia", "girona", "celta vigo", "celta",
            "osasuna", "getafe", "rayo vallecano", "mallorca", "alaves", "espanyol", "elche", "levante", "real oviedo",
        ),
        League.BUNDESLIGA to listOf(
            "bayern", "bayern munich", "bayern munchen", "borussia dortmund", "dortmund", "bayer leverkusen", "leverkusen",
            "rb leipzig", "leipzig", "stuttgart", "vfb stuttgart", "eintracht frankfurt", "wolfsburg", "borussia monchengladbach",
            "monchengladbach", "gladbach", "freiburg", "hoffenheim", "werder bremen", "union berlin", "mainz", "augsburg",
            "heidenheim", "st pauli", "hamburg", "hamburger sv", "koln", "cologne",
        ),
        League.SERIE_A to listOf(
            "juventus", "inter", "inter milan", "internazionale", "ac milan", "milan", "napoli", "roma", "as roma", "lazio",
            "atalanta", "fiorentina", "bologna", "torino", "udinese", "genoa", "cagliari", "lecce", "sassuolo", "como",
            "parma", "verona", "hellas verona", "cremonese", "pisa",
        ),
        League.LIGUE_1 to listOf(
            "psg", "paris saint germain", "paris sg", "marseille", "olympique de marseille", "lyon", "olympique lyonnais",
            "monaco", "as monaco", "lille", "nice", "ogc nice", "lens", "rc lens", "rennes", "stade rennais", "strasbourg",
            "nantes", "toulouse", "brest", "auxerre", "angers", "le havre", "lorient", "metz", "paris fc",
        ),
    )
    /** Words that may sit around a club name without making it another club ("Liverpool FC"). */
    private val clubFiller = setOf("fc", "cf", "afc", "sc", "ac", "club", "cfc", "sv", "ssc", "as", "rc", "ogc", "the", "w", "women")
    private val clubIndex: Map<String, League> = clubs.flatMap { (l, names) -> names.map { it to l } }.toMap()

    /** League of a side's club, or null. "Inter Miami" is not Inter: every extra word must be filler. */
    fun clubLeagueOf(side: String): League? {
        val words = com.akashtv.core.text.Text.tokens(side)
        if (words.isEmpty()) return null
        for (n in words.size downTo 1) for (start in 0..words.size - n) {
            val name = words.subList(start, start + n).joinToString(" ")
            val league = clubIndex[name] ?: continue
            val rest = words.subList(0, start) + words.subList(start + n, words.size)
            if (rest.all { it in clubFiller }) return league
        }
        return null
    }

    /** A match between big league clubs counts as that league. Two leagues means a European night. */
    private fun clubLeague(home: String, away: String): League? {
        val a = clubLeagueOf(home)
        val b = clubLeagueOf(away)
        return when {
            a != null && b != null && a != b -> League.CHAMPIONS_LEAGUE
            else -> a ?: b
        }
    }

    /** Channel looks like football or general sport by its name or category. */
    fun isSportsChannel(name: String, category: String?): Boolean {
        val t = "$name ${category ?: ""}".lowercase()
        return listOf("sport", "football", "soccer", "premier", "liga", "bein", "espn", "dazn", "tnt sport", "sky sp", "serie a", "ligue", "bundesliga", "match", "ten ")
            .any { it in t }
    }

    // ------------------------------------------------------------------
    // Which channels belong in the row
    // ------------------------------------------------------------------

    /** Never in the row: other sports, and the general Indian, Pakistani and Bangladeshi sports channels. */
    private val excluded = listOf(
        Regex("cricket|cricbuzz|willow|\\bf1\\b|formula|motor|\\bmoto\\b|racing|wwe|wrestling|\\bnfl\\b|\\bnba\\b|golf|tennis|\\bufc\\b"),
        Regex("^star sports(?! select)"),
        Regex("^sony (six|ten|sports)"),
        Regex("^(ten sports|ten cricket|dd sports|t ?sports|a sports|ptv sports|geo super|nagorik|gazi)\\b"),
    )

    /** Channels that show club football from the row's competitions, guide or not. */
    private val known = listOf(
        Regex("^live match \\d"),
        Regex("premier league"),
        Regex("sky ?premier ?league"),
        Regex("\\bla ?liga\\b"),
        Regex("^serie a\\b"),
        Regex("^ligue 1\\b"),
        Regex("^sky sports? football"),
        Regex("^sky (sports )?main ?event"),
        Regex("^tnt sports? [1-4]\\b"),
        Regex("^bein sports?\\b"),
        Regex("^premier sports?\\b"),
        Regex("^dazn\\b"),
        Regex("^star sports select [12]\\b"),
        Regex("^sport ?tv ?[1-4]\\b"),
        Regex("^super ?sports?\\b"),
    )

    enum class ChannelKind { EXCLUDED, KNOWN, OTHER }

    fun channelKind(name: String): ChannelKind {
        val n = com.akashtv.core.text.Text.norm(name)
        return when {
            excluded.any { it.containsMatchIn(n) } -> ChannelKind.EXCLUDED
            known.any { it.containsMatchIn(n) } -> ChannelKind.KNOWN
            else -> ChannelKind.OTHER
        }
    }

    /**
     * A channel is in Football Live when it is a known club football channel, or when its guide
     * listed a match from the row's competitions in the last or next 7 days (guideSeen).
     */
    fun inRow(name: String, guideSeen: Boolean): Boolean = when (channelKind(name)) {
        ChannelKind.EXCLUDED -> false
        ChannelKind.KNOWN -> true
        ChannelKind.OTHER -> guideSeen
    }

    /** A guide programme that is a match from the row's competitions, not highlights or a replay show. */
    fun listedMatch(title: String, description: String? = null, category: String? = null): Match? =
        parseMatch(title, description, category)?.takeIf { it.league != null && !isHighlight(title) }

    // ------------------------------------------------------------------
    // Order of the row
    // ------------------------------------------------------------------

    /** One guide programme. */
    data class Prog(val title: String, val description: String?, val category: String?, val start: Long, val stop: Long)

    /**
     * Where a channel goes in the row. tier 0: a live Champions League or Premier League match.
     * 1: a live match from the other competitions. 2: such a match starts within 3 hours (at is
     * its start, soonest first). 3: some other live football. 4: the rest.
     * live is the match on now, next the next listed match.
     */
    data class Slot(val tier: Int, val at: Long, val live: Match?, val next: Match?, val nextAt: Long?)

    const val SOON_MS = 3 * 3_600_000L

    fun slot(progs: List<Prog>, now: Long): Slot {
        val sorted = progs.sortedBy { it.start }
        val cur = sorted.firstOrNull { it.start <= now && it.stop > now }
        val live = cur?.let { parseMatch(it.title, it.description, it.category) }?.takeIf { it.live }
        val upcoming = sorted.filter { it.start > now }
            .firstNotNullOfOrNull { p -> listedMatch(p.title, p.description, p.category)?.let { it to p.start } }
        val league = live?.league
        return when {
            league != null && league.top -> Slot(0, 0, live, upcoming?.first, upcoming?.second)
            league != null -> Slot(1, 0, live, upcoming?.first, upcoming?.second)
            upcoming != null && upcoming.second - now <= SOON_MS -> Slot(2, upcoming.second, live, upcoming.first, upcoming.second)
            live != null -> Slot(3, 0, live, upcoming?.first, upcoming?.second)
            else -> Slot(4, 0, null, upcoming?.first, upcoming?.second)
        }
    }
}
