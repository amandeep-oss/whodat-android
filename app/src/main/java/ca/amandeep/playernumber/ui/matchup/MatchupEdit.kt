package ca.amandeep.playernumber.ui.matchup

import ca.amandeep.playernumber.data.AnyTeam
import ca.amandeep.playernumber.data.Matchup
import ca.amandeep.playernumber.data.canPlayAgainst

internal enum class TeamSlot {
    Away,
    Home,
}

// A league switch lives only in the selector until both sides can be committed together.
internal data class MatchupEdit(
    val slot: TeamSlot,
    val pendingOpponent: AnyTeam? = null,
) {
    fun complete(
        current: Matchup,
        team: AnyTeam,
    ): Matchup? {
        val opponent = pendingOpponent ?: if (slot == TeamSlot.Away) current.home else current.away
        return when {
            team.canPlayAgainst(opponent) -> {
                if (slot == TeamSlot.Away) Matchup(team, opponent) else Matchup(opponent, team)
            }

            pendingOpponent == null && team.league == opponent.league -> {
                Matchup(current.home, current.away)
            }

            else -> {
                null
            }
        }
    }

    fun switchLeague(team: AnyTeam): MatchupEdit = MatchupEdit(if (slot == TeamSlot.Away) TeamSlot.Home else TeamSlot.Away, team)
}
