package com.joselegend.udl

data class MatchFullTimeReport(
    val settledSlips: List<MatchBetSlip>,
    val dividendsPaid: Long,
    val fixResolution: FixResolution? = null
) {
    val fixNote: String?
        get() = fixResolution?.note
}

object MasterLeagueLoopHooks {
    fun onSessionLoaded(ml: MasterLeagueState) {
        BoardOpsPersistence.loadInto(ml)
    }

    fun onSaveAll(ml: MasterLeagueState) {
        ml.saveToFile()
        BoardOpsPersistence.save(ml)
    }

    fun onMatchFullTime(
        ml: MasterLeagueState,
        matchKey: String,
        homeTeamName: String,
        awayTeamName: String,
        rawHomeGoals: Int,
        rawAwayGoals: Int,
        matchRevenue: Long = 12_000_000L
    ): MatchFullTimeReport {
        val boardState = ManagerBoardOps.stateFor(ml)
        val hadActiveFix = boardState.matchFixes.containsKey(matchKey)

        val fixResolution: FixResolution?
        val finalHome: Int
        val finalAway: Int

        if (hadActiveFix) {
            val resolution = ManagerBoardOps.applyMatchFixWithReport(
                ml = ml,
                matchKey = matchKey,
                homeGoals = rawHomeGoals,
                awayGoals = rawAwayGoals
            )
            fixResolution = resolution
            finalHome = resolution.score.first
            finalAway = resolution.score.second
        } else {
            ManagerBoardOps.decayHeat(ml, 4)
            fixResolution = null
            finalHome = rawHomeGoals
            finalAway = rawAwayGoals
        }

        val outcome = when {
            finalHome > finalAway -> BetOutcome.HOME_WIN
            finalHome < finalAway -> BetOutcome.AWAY_WIN
            else -> BetOutcome.DRAW
        }

        val settled = ManagerBoardOps.settleMatchBets(ml, matchKey, outcome)

        var dividends = 0L
        if (boardState.stakes.containsKey(homeTeamName)) {
            dividends += ManagerBoardOps.distributeDividends(ml, homeTeamName, matchRevenue)
        }
        if (boardState.stakes.containsKey(awayTeamName)) {
            dividends += ManagerBoardOps.distributeDividends(ml, awayTeamName, matchRevenue / 2L)
        }

        onSaveAll(ml)
        return MatchFullTimeReport(
            settledSlips = settled,
            dividendsPaid = dividends,
            fixResolution = fixResolution
        )
    }
}
