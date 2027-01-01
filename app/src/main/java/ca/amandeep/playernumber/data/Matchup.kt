package ca.amandeep.playernumber.data

internal data class Matchup(
    val away: AnyTeam,
    val home: AnyTeam,
) {
    init {
        require(away.canPlayAgainst(home))
    }

    companion object {
        fun restore(
            away: AnyTeam?,
            home: AnyTeam?,
        ): Matchup =
            if (away != null && home != null && away.canPlayAgainst(home)) {
                Matchup(away, home)
            } else {
                Matchup(MlbTeamRefs.LAA, MlbTeamRefs.TOR)
            }
    }
}

internal fun AnyTeam.canPlayAgainst(other: AnyTeam): Boolean = league == other.league && abbreviation != other.abbreviation
