package com.joselegend.udl

import java.util.WeakHashMap

object MasterLeagueLoopHooks {
    private val queues = WeakHashMap<MasterLeagueState, MutableList<MarketNegotiation>>()
    private val dates = WeakHashMap<MasterLeagueState, GameDate>()

    fun queue(ml: MasterLeagueState): MutableList<MarketNegotiation> =
        queues.getOrPut(ml) { mutableListOf() }

    fun date(ml: MasterLeagueState): GameDate =
        dates.getOrPut(ml) { GameDate(season = ml.seasonNumber, dayIndex = ml.currentWeek * 7) }

    fun onSessionLoaded(ml: MasterLeagueState) {
        BoardOpsPersistence.load(ml)
        val d = date(ml)
        d.season = ml.seasonNumber
        d.dayIndex = ml.currentWeek * 7
    }

    fun onAdvanceDay(ml: MasterLeagueState, days: Int = 1): List<MarketNegotiation> {
        val d = date(ml)
        val q = queue(ml)
        val resolved = mutableListOf<MarketNegotiation>()
        repeat(days.coerceAtLeast(1)) {
            d.dayIndex += 1
            resolved += processDailyNegotiations(q, d)
        }
        ml.saveToFile()
        BoardOpsPersistence.save(ml)
        return resolved
    }

    fun onMatchFullTime(
        ml: MasterLeagueState,
        matchKey: String,
        homeTeamName: String,
        awayTeamName: String,
        rawHomeGoals: Int,
        rawAwayGoals: Int,
        matchRevenue: Long = 0L
    ): Pair<Int, Int> {
        val (homeGoals, awayGoals) = ManagerBoardOps.applyMatchFix(ml, matchKey, rawHomeGoals, rawAwayGoals)
        val outcome = when {
            homeGoals > awayGoals -> BetOutcome.HOME_WIN
            awayGoals > homeGoals -> BetOutcome.AWAY_WIN
            else -> BetOutcome.DRAW
        }
        ManagerBoardOps.settleMatchBets(ml, matchKey, outcome)
        if (matchRevenue > 0L) {
            ManagerBoardOps.distributeDividends(ml, homeTeamName, matchRevenue / 2L)
            ManagerBoardOps.distributeDividends(ml, awayTeamName, matchRevenue / 2L)
        }
        BoardOpsPersistence.save(ml)
        return homeGoals to awayGoals
    }

    fun onSaveAll(ml: MasterLeagueState) {
        ml.saveToFile()
        BoardOpsPersistence.save(ml)
    }
}
