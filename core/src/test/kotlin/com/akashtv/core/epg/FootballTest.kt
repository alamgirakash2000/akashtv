package com.akashtv.core.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FootballTest {
    @Test fun commonFormats() {
        val a = Football.parseMatch("Arsenal vs. Chelsea")!!
        assertEquals("Arsenal", a.home); assertEquals("Chelsea", a.away)

        val b = Football.parseMatch("Live: Arsenal v Chelsea")!!
        assertEquals("Arsenal vs Chelsea", b.label); assertTrue(b.live)
        // "Live" at the start of a club name is part of the name.
        assertEquals("Liverpool vs Leeds United", Football.parseMatch("Liverpool vs Leeds United")!!.label)
        assertEquals("Liverpool vs Leeds United", Football.parseMatch("Live: Liverpool vs Leeds United")!!.label)

        val c = Football.parseMatch("UEFA Conference League 26/27 - Ajax x Getafe (Direto)")!!
        assertEquals("Ajax", c.home); assertEquals("Getafe", c.away); assertTrue(c.live)

        val d = Football.parseMatch("Manchester City vs. Sunderland; Premier League")!!
        assertEquals("Manchester City", d.home); assertEquals("Sunderland", d.away)
        assertEquals(Football.League.PREMIER_LEAGUE, d.league); assertTrue(d.live)
    }

    @Test fun leaguesFromDescription() {
        val m = Football.parseMatch("Real Madrid v Barcelona", description = "LaLiga matchday 17 live from the Bernabeu")!!
        assertEquals(Football.League.LA_LIGA, m.league)
        val u = Football.parseMatch("Bayern v PSG", category = "UEFA Champions League")!!
        assertEquals(Football.League.CHAMPIONS_LEAGUE, u.league)
    }

    @Test fun highlightsAreNotLive() {
        val h = Football.parseMatch("Premier League Highlights: Arsenal v Chelsea")
        if (h != null) assertFalse(h.live)
        assertTrue(Football.isHighlight("Match of the Day Highlights"))
    }

    @Test fun otherSportsAreSkipped() {
        assertNull(Football.parseMatch("India v Australia", description = "3rd ODI"))
        assertNull(Football.parseMatch("Live NBA: Lakers vs Celtics"))
        assertNull(Football.parseMatch("Sky Sports News"))
    }

    @Test fun clubNamesGiveTheLeague() {
        val lfc = Football.parseMatch("Liverpool vs Brentford")!!
        assertEquals(Football.League.PREMIER_LEAGUE, lfc.league); assertTrue(lfc.live)
        assertEquals(Football.League.SERIE_A, Football.clubLeagueOf("Inter"))
        assertNull(Football.clubLeagueOf("Inter Miami"))
        assertEquals(Football.League.PREMIER_LEAGUE, Football.clubLeagueOf("Liverpool FC"))
        assertEquals(Football.League.CHAMPIONS_LEAGUE, Football.parseMatch("Real Madrid vs Bayern Munich")!!.league)
        assertNull(Football.parseMatch("Liga Portugal: Moreirense vs Arouca (Direto)")!!.league)
    }

    private val h = 3_600_000L
    private val t0 = 1_800_000_000_000L
    private fun prog(title: String, startH: Double, lenH: Double = 2.0, desc: String? = null) =
        Football.Prog(title, desc, null, t0 + (startH * h).toLong(), t0 + ((startH + lenH) * h).toLong())

    @Test fun aLiverpoolMatchBeatsAPortugueseLeagueMatch() {
        // As the guides show them: Star Sports Select names only the teams, Sport TV names the league.
        val liverpool = Football.slot(listOf(prog("Liverpool vs Brentford", -0.5, desc = "Live coverage of the match.")), t0)
        val portugal = Football.slot(listOf(prog("Liga Portugal Betclic: Benfica x Porto (Direto)", -0.5)), t0)
        assertEquals(0, liverpool.tier)
        assertEquals(3, portugal.tier)
        assertNull(Football.parseMatch("UEFA Conference League 26/27 - Ajax x Getafe (Direto)")!!.league)
    }

    @Test fun rowOrderChangesThroughTheDay() {
        val ucl = Football.slot(listOf(prog("UEFA Champions League: Real Madrid v Bayern", -1.0)), t0)
        val laLiga = Football.slot(listOf(prog("Sevilla vs Valencia", -1.0, desc = "LaLiga")), t0)
        val soon = Football.slot(listOf(prog("Studio show", -1.0), prog("Arsenal v Chelsea", 2.5)), t0)
        val later = Football.slot(listOf(prog("Studio show", -1.0), prog("Arsenal v Chelsea", 5.0)), t0)
        val highlights = Football.slot(listOf(prog("Premier League Highlights: Arsenal v Chelsea", -0.5)), t0)
        val cup = Football.slot(listOf(prog("Carabao 26/27 QF4: Fleetwood v Everton", -0.5)), t0)
        assertEquals(0, ucl.tier)
        assertEquals(1, laLiga.tier)
        assertEquals(1, cup.tier)
        assertEquals(2, soon.tier); assertEquals(t0 + (2.5 * h).toLong(), soon.at)
        assertEquals("Arsenal vs Chelsea", soon.next!!.label)
        assertEquals(4, later.tier); assertEquals("Arsenal vs Chelsea", later.next!!.label)
        assertEquals(4, highlights.tier)
        // Three hours later the Arsenal match is live and takes the top.
        assertEquals(0, Football.slot(listOf(prog("Arsenal v Chelsea", 2.5)), t0 + 3 * h).tier)
    }

    @Test fun onlyClubFootballChannelsJoinTheRow() {
        val known = listOf(
            "LIVE MATCH 1", "LIVE MATCH 2", "Premier League (Nz)", "La Liga TV", "Serie A (Live)", "Ligue 1", "Sky PremierLeague",
            "Sky Sports Football", "Sky MainEvent", "TNT Sport 1 HD", "TNT Sport 4 HD", "beIN SPORTS", "Premier Sports 2", "DAZN",
            "Star Sports Select 1 HD", "Star Sports Select 2 HD", "Sport TV 1", "Sport TV 4", "Super Sports",
        )
        for (n in known) assertTrue(n, Football.inRow(n, guideSeen = false))
        val never = listOf(
            "Star Sports 1 Hindi", "Star Sports Tamil", "Star Sports 1 HD", "Star Sports FHD", "Sony Six HD", "Sony Ten 1 HD",
            "Ten Cricket", "DD Sports", "Willow Cricket", "Willow Xtra", "TSports", "TSports (bdix)", "A Sports HD", "PTV Sports",
            "Geo Super", "Sky Sports Cricket", "Sky Sports F1", "WWE Network", "NFL Network", "Moto Sports HD", "SuperSports Cricket",
            "Fox Cricket AU", "Astro CricBuzz", "Ten Sports", "Nagorik TV",
        )
        // Even a guide with football does not bring these in.
        for (n in never) assertFalse(n, Football.inRow(n, guideSeen = true))
        // Others need a guide that showed a listed match in the last or next 7 days.
        assertFalse(Football.inRow("ESPN", guideSeen = false))
        assertTrue(Football.inRow("ESPN", guideSeen = true))
        assertTrue(Football.listedMatch("Liverpool vs. Manchester City", "Premier League") != null)
        assertNull(Football.listedMatch("Liverpool vs. Manchester City; Premier League Highlights"))
        assertNull(Football.listedMatch("Live: Benfica v Tondela", "Liga Portugal"))
        // Seen on ESPN Africa: club names of two leagues, but the women's Champions League.
        assertNull(Football.listedMatch("UWCL: Bayern Munchen vs Barcelona"))
        assertEquals(Football.League.LA_LIGA, Football.parseMatch("Leganes v Albacete", "LaLiga EA Sports")!!.league)
        assertEquals(Football.League.EUROPA_LEAGUE, Football.parseMatch("Braga v Rangers", "UEFA Europa League")!!.league)
        assertNull(Football.listedMatch("2nd ODI: India v Sri Lanka", "One-Day International Cricket"))
        assertNull(Football.parseMatch("Mumbai Indians vs Chennai Super Kings", "Indian Premier League")?.league)
    }
}
