package com.joselegend.udl

import java.util.WeakHashMap
import kotlin.math.max
import kotlin.math.roundToLong

enum class BetPool { MANAGER_WALLET, CLUB_BALANCE }
enum class BetOutcome { HOME_WIN, DRAW, AWAY_WIN }

enum class FixDirective(val label: String, val risk: Float) {
    NONE("Fair Play", 0f),
    FORCE_HOME("Tilt Home", 0.35f),
    FORCE_AWAY("Tilt Away", 0.35f),
    FORCE_DRAW("Lock Draw", 0.42f)
}

data class MatchBetSlip(
    val id: String,
    val matchKey: String,
    val pool: BetPool,
    val pick: BetOutcome,
    val stake: Long,
    val odds: Double,
    var settled: Boolean = false,
    var won: Boolean = false,
    var payout: Long = 0L
)

data class ClubStake(
    val clubName: String,
    var ownershipPct: Int, // 0..100
    var investedTotal: Long,
    var dividendPool: Long = 0L
)

data class BoardOpsState(
    var managerWallet: Long = 2_500_000L,
    val slips: MutableList<MatchBetSlip> = mutableListOf(),
    val stakes: MutableMap<String, ClubStake> = linkedMapOf(),
    val matchFixes: MutableMap<String, FixDirective> = linkedMapOf(),
    var heatLevel: Int = 0 // 0..100 disciplinary/board scrutiny
)

object ManagerBoardOps {
    private val states = WeakHashMap<MasterLeagueState, BoardOpsState>()
    private var seq = 1L

    fun stateFor(ml: MasterLeagueState): BoardOpsState =
        states.getOrPut(ml) { BoardOpsState() }

    // -------- Dual Betting (Manager Wallet vs Club Balance) --------

    fun placeBet(
        ml: MasterLeagueState,
        matchKey: String,
        pool: BetPool,
        pick: BetOutcome,
        stake: Long,
        homeOverall: Int,
        awayOverall: Int
    ): Result<MatchBetSlip> {
        if (stake <= 0L) return Result.failure(IllegalArgumentException("Stake must be positive"))
        val st = stateFor(ml)

        when (pool) {
            BetPool.MANAGER_WALLET -> {
                if (st.managerWallet < stake) return Result.failure(IllegalStateException("Insufficient manager wallet"))
                st.managerWallet -= stake
            }
            BetPool.CLUB_BALANCE -> {
                val budgetLong = ml.budget.toLong()
                if (budgetLong < stake) return Result.failure(IllegalStateException("Insufficient club budget"))
                ml.budget = (budgetLong - stake).coerceAtLeast(0L).toInt()
            }
        }

        val slip = MatchBetSlip(
            id = "BET-${seq++}",
            matchKey = matchKey,
            pool = pool,
            pick = pick,
            stake = stake,
            odds = estimateOdds(pick, homeOverall, awayOverall)
        )
        st.slips.add(slip)
        return Result.success(slip)
    }

    fun settleMatchBets(ml: MasterLeagueState, matchKey: String, actual: BetOutcome): List<MatchBetSlip> {
        val st = stateFor(ml)
        val settledNow = mutableListOf<MatchBetSlip>()
        for (slip in st.slips) {
            if (slip.settled || slip.matchKey != matchKey) continue
            slip.settled = true
            slip.won = slip.pick == actual
            slip.payout = if (slip.won) (slip.stake * slip.odds).roundToLong() else 0L
            if (slip.payout > 0L) {
                when (slip.pool) {
                    BetPool.MANAGER_WALLET -> st.managerWallet += slip.payout
                    BetPool.CLUB_BALANCE -> ml.budget = (ml.budget.toLong() + slip.payout)
                        .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                }
            }
            settledNow.add(slip)
        }
        return settledNow
    }

    fun estimateOdds(pick: BetOutcome, homeOverall: Int, awayOverall: Int): Double {
        val diff = (homeOverall - awayOverall).coerceIn(-25, 25)
        val homeProb = (0.46 + diff * 0.014).coerceIn(0.18, 0.78)
        val drawProb = 0.24
        val awayProb = (1.0 - homeProb - drawProb).coerceAtLeast(0.10)
        val p = when (pick) {
            BetOutcome.HOME_WIN -> homeProb
            BetOutcome.DRAW -> drawProb
            BetOutcome.AWAY_WIN -> awayProb
        }
        return ((0.92 / p) * 100.0).roundToLong() / 100.0
    }

    // -------- Buying / Investing in Clubs --------

    fun clubValuation(team: Team): Long {
        val ovr = team.overall.coerceIn(55, 99)
        val base = MasterLeagueEconomy.calculatePlayerValue(rating = ovr, age = 25, countryPrestige = 1.05f)
        return max(50_000_000L, base * 4L)
    }

    fun buyClubStake(
        ml: MasterLeagueState,
        team: Team,
        percent: Int,
        useClubBudget: Boolean = false
    ): Result<ClubStake> {
        val pct = percent.coerceIn(5, 100)
        val st = stateFor(ml)
        val existing = st.stakes[team.name]
        val currentPct = existing?.ownershipPct ?: 0
        val maxAdd = 100 - currentPct
        if (maxAdd <= 0) return Result.failure(IllegalStateException("Already own 100% of ${team.name}"))

        val actualPct = pct.coerceAtMost(maxAdd)
        val cost = (clubValuation(team) * actualPct) / 100L

        if (useClubBudget) {
            if (ml.budget.toLong() < cost) return Result.failure(IllegalStateException("Insufficient club budget"))
            ml.budget = (ml.budget.toLong() - cost).coerceAtLeast(0L).toInt()
        } else {
            if (st.managerWallet < cost) return Result.failure(IllegalStateException("Insufficient manager wallet"))
            st.managerWallet -= cost
        }

        val stake = (existing ?: ClubStake(team.name, 0, 0L)).apply {
            ownershipPct += actualPct
            investedTotal += cost
        }
        st.stakes[team.name] = stake
        return Result.success(stake)
    }

    fun distributeDividends(ml: MasterLeagueState, teamName: String, matchRevenue: Long): Long {
        val stake = stateFor(ml).stakes[teamName] ?: return 0L
        if (stake.ownershipPct <= 0 || matchRevenue <= 0L) return 0L
        val share = (matchRevenue * stake.ownershipPct) / 100L
        stake.dividendPool += share
        stateFor(ml).managerWallet += share
        return share
    }

    // -------- Match Fixing Toggles --------

    fun setMatchFix(ml: MasterLeagueState, matchKey: String, directive: FixDirective) {
        val st = stateFor(ml)
        if (directive == FixDirective.NONE) {
            st.matchFixes.remove(matchKey)
        } else {
            st.matchFixes[matchKey] = directive
            st.heatLevel = (st.heatLevel + 8).coerceAtMost(100)
        }
    }

    fun applyMatchFix(
        ml: MasterLeagueState,
        matchKey: String,
        homeGoals: Int,
        awayGoals: Int
    ): Pair<Int, Int> {
        val directive = stateFor(ml).matchFixes[matchKey] ?: return homeGoals to awayGoals
        return when (directive) {
            FixDirective.NONE -> homeGoals to awayGoals
            FixDirective.FORCE_HOME -> {
                val h = max(homeGoals, awayGoals + 1)
                h to awayGoals
            }
            FixDirective.FORCE_AWAY -> {
                val a = max(awayGoals, homeGoals + 1)
                homeGoals to a
            }
            FixDirective.FORCE_DRAW -> {
                val g = max(homeGoals, awayGoals)
                g to g
            }
        }
    }

    // -------- Best 11 Auto-Pick --------

    fun autoPickBestEleven(players: List<Player>, formation: String = "4-3-3"): List<Player> {
        if (players.size <= 11) return players.sortedByDescending { it.effectiveRating }

        val slots = slotsForFormation(formation)
        val remaining = players.sortedByDescending { it.effectiveRating }.toMutableList()
        val selected = mutableListOf<Player>()

        for (slot in slots) {
            val best = remaining.maxByOrNull { scoreForSlot(it, slot) } ?: break
            selected.add(best)
            remaining.remove(best)
        }
        return selected
    }

    private fun slotsForFormation(formation: String): List<String> = when (formation) {
        "4-4-2" -> listOf("GK", "LB", "CB", "CB", "RB", "LM", "CM", "CM", "RM", "ST", "ST")
        "3-5-2" -> listOf("GK", "CB", "CB", "CB", "CDM", "CM", "CAM", "LM", "RM", "ST", "ST")
        "4-2-3-1" -> listOf("GK", "LB", "CB", "CB", "RB", "CDM", "CDM", "LW", "CAM", "RW", "ST")
        else -> listOf("GK", "LB", "CB", "CB", "RB", "CM", "CM", "CAM", "LW", "RW", "ST") // 4-3-3
    }

    private fun scoreForSlot(player: Player, slot: String): Double {
        val p = player.position.uppercase()
        val fitBonus = when {
            p == slot -> 18.0
            slot == "GK" && p == "GK" -> 30.0
            slot in setOf("CB", "LB", "RB") && p in setOf("CB", "LB", "RB", "LWB", "RWB") -> 10.0
            slot in setOf("CDM", "CM", "CAM", "LM", "RM") && p in setOf("CDM", "CM", "CAM", "LM", "RM") -> 10.0
            slot in setOf("ST", "CF", "LW", "RW") && p in setOf("ST", "CF", "LW", "RW") -> 10.0
            p == "GK" -> -40.0
            else -> -8.0
        }
        return player.effectiveRating + fitBonus
    }
}
