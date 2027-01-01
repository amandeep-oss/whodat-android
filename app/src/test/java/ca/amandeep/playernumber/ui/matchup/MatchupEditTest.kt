package ca.amandeep.playernumber.ui.matchup

import ca.amandeep.playernumber.data.LeagueCatalog
import ca.amandeep.playernumber.data.Matchup
import ca.amandeep.playernumber.data.MlbTeamRefs
import ca.amandeep.playernumber.data.NbaTeamRefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MatchupEditTest {
    private val current = Matchup(NbaTeamRefs.LAL, NbaTeamRefs.BOS)

    @Test
    fun sameLeagueChangesOnlyTheSelectedSlot() {
        assertEquals(Matchup(NbaTeamRefs.CHI, current.home), MatchupEdit(TeamSlot.Away).complete(current, NbaTeamRefs.CHI))
        assertEquals(Matchup(current.away, NbaTeamRefs.CHI), MatchupEdit(TeamSlot.Home).complete(current, NbaTeamRefs.CHI))
        assertEquals(current, MatchupEdit(TeamSlot.Home).complete(current, current.home))
    }

    @Test
    fun choosingTheOpponentSwapsBothTeams() {
        val swapped = Matchup(current.home, current.away)
        assertEquals(swapped, MatchupEdit(TeamSlot.Away).complete(current, current.home))
        assertEquals(swapped, MatchupEdit(TeamSlot.Home).complete(current, current.away))
    }

    @Test
    fun switchingAwayTeamRequiresADistinctOpponentInTheNewLeague() {
        val edit = MatchupEdit(TeamSlot.Away)
        assertNull(edit.complete(current, MlbTeamRefs.NYY))
        val pending = edit.switchLeague(MlbTeamRefs.NYY)
        assertEquals(TeamSlot.Home, pending.slot)
        assertNull(pending.complete(current, MlbTeamRefs.NYY))
        assertNull(pending.complete(current, current.home))
        assertEquals(Matchup(MlbTeamRefs.NYY, MlbTeamRefs.NYM), pending.complete(current, MlbTeamRefs.NYM))
    }

    @Test
    fun switchingHomeTeamKeepsItAtHomeAcrossAllLeagues() {
        for (league in LeagueCatalog.filter { it.id != current.home.league.name }) {
            val (first, second) = league.teams
            val pending = MatchupEdit(TeamSlot.Home).switchLeague(first)
            assertEquals(TeamSlot.Away, pending.slot)
            assertEquals(Matchup(second, first), pending.complete(current, second))
        }
    }

    @Test
    fun invalidLegacyPairsFallBackToTheDefault() {
        val default = Matchup(MlbTeamRefs.LAA, MlbTeamRefs.TOR)
        assertEquals(default, Matchup.restore(null, current.home))
        assertEquals(default, Matchup.restore(current.home, current.home))
        assertEquals(default, Matchup.restore(current.home, MlbTeamRefs.NYY))
        assertEquals(current, Matchup.restore(current.away, current.home))
    }
}
