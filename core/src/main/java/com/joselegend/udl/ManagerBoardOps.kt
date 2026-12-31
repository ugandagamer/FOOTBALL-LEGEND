package com.joselegend.udl

import java.util.WeakHashMap
import kotlin.math.max
import kotlin.math.roundToLong
import kotlin.random.Random

enum class BetPool { MANAGER_WALLET, CLUB_BALANCE }
enum class BetOutcome { HOME_WIN, DRAW, AWAY_WIN }

enum class FixDirective(val label: String, val risk: Float) {
    NONE("Fair Play", 0f),
    FORCE_HOME("Tilt Home", 0.35f),
    FORCE_AWAY("Tilt Away", 0.35f),
    FORCE_DRAW("Lock Draw", 0.42f)
}

enum class HeatTier(val minHeat: Int, val label: String, val fineMultiplier: Double) {
    CLEAR(0, "Clear", 0.0),
    WATCH(25, "Board Watch", 0.5),
    FINED(50, "Disciplinary Fine", 1.0),
    SCRUTINY(75, "Heavy Scrutiny", 1.75),
    INVESTIGATION(100, "Probe / Ban Risk", 2.5)
}

data class FixResolution(
    val score: Pair<Int, Int>,
    val directive: FixDirective,
    val backfired: Boolean,
    val finePaid: Long,
    val heatDelta: Int,
    val note: String
)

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
    var heatLevel: Int = 0, // 0..100 disciplinary/board scrutiny
    val fineHistory: MutableList<String> = mutableListOf()
)

object ManagerBoardOps {
    private val states = WeakHashMap<MasterLeagueState, BoardOpsState>()
    private var seq = 1L

    fun stateFor(ml: MasterLeagueState): BoardOpsState =
        states.getOrPut(ml) { BoardOpsState() }

    fun heatTier(heatLevel: Int): HeatTier {
        val h = heatLevel.coerceIn(0, 100)
        return when {
            h >= 100 -> HeatTier.INVESTIGATION
            h >= 75 -> HeatTier.SCRUTINY
            h >= 50 -> HeatTier.FINED
            h >= 25 -> HeatTier.WATCH
            else -> HeatTier.CLEAR
        }
    }

    fun decayHeat(ml: MasterLeagueState, amount: Int = 4) {
        val st = stateFor(ml)
        st.heatLevel = (st.heatLevel - amount.coerceAtLeast(0)).coerceIn(0, 100)
    }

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
            BetPool.let { BetOutcome.HOME_WIN } -> homeProb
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

    // -------- Match Fixing, Backfire & Board Fines --------

    fun setMatchFix(ml: MasterLeagueState, matchKey: String, directive: FixDirective) {
        val st = stateFor(ml)
        if (directive == FixDirective.NONE) {
            st.matchFixes.remove(matchKey)
        } else {
            st.matchFixes[matchKey] = directive
            val addHeat = when (heatTier(st.heatLevel)) {
                HeatTier.CLEAR -> 10
                HeatTier.WATCH -> 12
                HeatTier.FINED -> 15
                HeatTier.SCRUTINY -> 18
                HeatTier.INVESTIGATION -> 10
            }
            st.heatLevel = (st.heatLevel + addHeat).coerceIn(0, 100)
        }
    }

    fun assessBoardFine(
        ml: MasterLeagueState,
        reason: String,
        baseFine: Long,
        useClubBudget: Boolean = false
    ): Long {
        val st = stateFor(ml)
        val tier = heatTier(st.heatLevel)
        val mult = if (tier.fineMultiplier <= 0.0) 0.5 else tier.fineMultiplier
        val fine = (baseFine.coerceAtLeast(0L) * mult).roundToLong()
        if (fine <= 0L) return 0L

        val paid: Long = if (!useClubBudget && st.managerWallet >= fine) {
            st.managerWallet -= fine
            fine
        } else {
            val budgetLong = ml.budget.toLong()
            val actualPaid = minOf(budgetLong, fine)
            ml.budget = (budgetLong - actualPaid).coerceAtLeast(0L).toInt()
            actualPaid
        }

        st.fineHistory.add("$reason: -$${"%,d".format(paid)} (${tier.label})")
        return paid
    }

    fun applyMatchFixWithReport(
        ml: MasterLeagueState,
        matchKey: String,
        homeGoals: Int,
        awayGoals: Int,
        rng: Random = Random.Default
    ): FixResolution {
        val st = stateFor(ml)
        val directive = st.matchFixes.remove(matchKey) ?: FixDirective.NONE
        if (directive == FixDirective.NONE) {
            return FixResolution(homeGoals to awayGoals, directive, false, 0L, 0, "Fair play")
        }

        val backfireChance = (directive.risk + (st.heatLevel / 100f) * 0.45f).coerceIn(0.05f, 0.92f)
        val backfired = rng.nextFloat() < backfireChance

        if (!backfired) {
            val fixedScore = when (directive) {
                FixDirective.NONE -> homeGoals to awayGoals
                FixDirective.FORCE_HOME -> max(homeGoals, awayGoals + 1) to awayGoals
                FixDirective.FORCE_AWAY -> homeGoals to max(awayGoals, homeGoals + 1)
                FixDirective.FORCE_DRAW -> max(homeGoals, awayGoals).let { it to it }
            }
            val fine = if (st.heatLevel >= 50) assessBoardFine(ml, "Leak fine ($matchKey)", 400_000L) else 0L
            return FixResolution(
                score = fixedScore,
                directive = directive,
                backfired = false,
                finePaid = fine,
                heatDelta = 0,
                note = "${directive.label} held" + if (fine > 0L) " · Fine $${"%,d".format(fine)}" else ""
            )
        }

        // Backfire: flip intended result and spike heat + fine
        val flippedScore = when (directive) {
            FixDirective.FORCE_HOME -> awayGoals to max(awayGoals + 1, homeGoals + 1)
            FixDirective.FORCE_AWAY -> max(homeGoals + 1, awayGoals + 1) to homeGoals
            FixDirective.FORCE_DRAW -> max(homeGoals, awayGoals) to (max(homeGoals, awayGoals) + 1)
            FixDirective.NONE -> homeGoals to awayGoals
        }
        val prevHeat = st.heatLevel
        st.heatLevel = (st.heatLevel + 22).coerceIn(0, 100)
        val fine = assessBoardFine(ml, "Match-fix backfire ($matchKey)", 1_250_000L)
        return FixResolution(
            score = flippedScore,
            directive = directive,
            backfired = true,
            finePaid = fine,
            heatDelta = st.heatLevel - prevHeat,
            note = "BACKFIRED! Fine $${"%,d".format(fine)}"
        )
    }

    fun applyMatchFix(
        ml: MasterLeagueState,
        matchKey: String,
        homeGoals: Int,
        awayGoals: Int
    ): Pair<Int, Int> = applyMatchFixWithReport(ml, matchKey, homeGoals, awayGoals).score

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
