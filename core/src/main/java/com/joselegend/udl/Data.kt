package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.utils.JsonReader
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.WeakHashMap
import java.util.zip.GZIPInputStream
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

data class Player(
    val name: String, val position: String, val rating: Int, val number: Int,
    var form: Int = 0,
    var age: Int = 25
) {
    val price: Int get() = rating * 100_000
    val effectiveRating: Int get() = (rating + form).coerceIn(40, 99)
}

data class Team(
    val league: String, val country: String, val name: String, val short: String,
    val primary: Color, val secondary: Color,
    val overall: Int, val attack: Int, val midfield: Int, val defense: Int,
    var players: MutableList<Player> = mutableListOf(),
    val manager: String = "",
    val stadium: String = ""
)

data class FormPos(val x: Float, val y: Float, val role: String)
data class Formation(val name: String, val positions: List<FormPos>)

enum class MatchContext { QUICK, LEAGUE, TOURNAMENT, MASTER_LEAGUE }
data class GoalEvent(val scorer: String, val team: Int, val minute: Int)

data class MatchResult(
    val homeTeam: Team, val awayTeam: Team,
    val homeScore: Int, val awayScore: Int,
    val goals: List<GoalEvent>,
    val homeShots: Int, val awayShots: Int,
    val homePossession: Float
) {
    fun scoreForTeam(team: Team): Int = when {
        homeTeam == team -> homeScore
        awayTeam == team -> awayScore
        else -> 0
    }
    val playerScore: Int get() = homeScore
    val oppScore: Int get() = awayScore
}

data class StandingsRow(
    val teamIdx: Int, val team: Team,
    var played: Int = 0, var won: Int = 0, var drawn: Int = 0, var lost: Int = 0,
    var gf: Int = 0, var ga: Int = 0
) {
    val points: Int get() = won * 3 + drawn
    val gd: Int get() = gf - ga
}

class LeagueState(
    val name: String,
    val teams: List<Team>,
    val standings: MutableList<StandingsRow>,
    val fixtures: MutableList<List<Pair<Int, Int>>>,
    var currentRound: Int,
    val playerTeamIdx: Int
) {
    fun playerFixture(): Pair<Int, Int>? {
        if (currentRound >= fixtures.size) return null
        return fixtures[currentRound].firstOrNull { it.first == playerTeamIdx || it.second == playerTeamIdx }
    }
    fun isComplete(): Boolean = currentRound >= fixtures.size
}

data class NewsItem(
    val week: Int,
    val season: Int,
    val category: String,
    val headline: String,
    val body: String
)

data class TransferRecord(
    val week: Int,
    val season: Int,
    val playerName: String,
    val fromTeam: String,
    val toTeam: String,
    val fee: Int
)

object MatchSimulator {
    fun simulate(home: Team, away: Team, rng: Random = Random.Default): MatchResult {
        val homeAtk = home.attack * 0.6f + home.overall * 0.4f + 3f
        val awayAtk = away.attack * 0.6f + away.overall * 0.4f
        val homeDef = home.defense * 0.6f + home.overall * 0.4f
        val awayDef = away.defense * 0.6f + away.overall * 0.4f

        val homeChance = (homeAtk - awayDef + 30f).coerceAtLeast(5f)
        val awayChance = (awayAtk - homeDef + 30f).coerceAtLeast(5f)
        val total = homeChance + awayChance
        val homePoss = (homeChance / total).coerceIn(0.35f, 0.65f)

        val homeExp = (homeAtk / 100f) * 2.6f * (homePoss * 2f)
        val awayExp = (awayAtk / 100f) * 2.6f * ((1f - homePoss) * 2f)
        val homeScore = poisson(homeExp, rng)
        val awayScore = poisson(awayExp, rng)
        val homeShots = (homeExp * 3f + 4f).toInt().coerceIn(4, 26)
        val awayShots = (awayExp * 3f + 4f).toInt().coerceIn(4, 26)

        val goals = mutableListOf<GoalEvent>()
        val homeScorers = home.players
            .filter { it.position in setOf("ST", "CF", "LW", "RW", "CAM") }
            .ifEmpty { home.players }
            .sortedByDescending { it.rating }
        val awayScorers = away.players
            .filter { it.position in setOf("ST", "CF", "LW", "RW", "CAM") }
            .ifEmpty { away.players }
            .sortedByDescending { it.rating }

        repeat(homeScore) {
            val pool = homeScorers.take(minOf(3, homeScorers.size))
            if (pool.isNotEmpty()) {
                val s = pool[rng.nextInt(pool.size)]
                goals.add(GoalEvent(s.name, 0, rng.nextInt(1, 91)))
            }
        }
        repeat(awayScore) {
            val pool = awayScorers.take(minOf(3, awayScorers.size))
            if (pool.isNotEmpty()) {
                val s = pool[rng.nextInt(pool.size)]
                goals.add(GoalEvent(s.name, 1, rng.nextInt(1, 91)))
            }
        }
        goals.sortBy { it.minute }
        return MatchResult(home, away, homeScore, awayScore, goals, homeShots, awayShots, homePoss)
    }

    private fun poisson(lambda: Float, rng: Random): Int {
        val l = kotlin.math.exp(-lambda.toDouble())
        var k = 0
        var p = 1.0
        do { k++; p *= rng.nextDouble() } while (p > l)
        return (k - 1).coerceIn(0, 7)
    }
}

enum class TransferWindow(val label: String) {
    CLOSED("Closed"),
    SUMMER("Summer Window"),
    WINTER("Winter Window")
}

enum class NegotiationStatus(val label: String) {
    PENDING("Pending"),
    CLUB_COUNTER("Club Counter-Offer"),
    CLUB_REJECTED("Club Rejected"),
    PLAYER_STAGE("Negotiate Contract"),
    PLAYER_COUNTER("Player Wants More"),
    PLAYER_REJECTED("Player Rejected"),
    READY_TO_SIGN("Ready to Sign"),
    COMPLETED("Completed"),
    CANCELLED("Cancelled"),
    WINDOW_CLOSED("Window Closed")
}

enum class TransferType { PERMANENT, LOAN }

class TransferOffer(
    val id: Int,
    val player: Player,
    val fromTeam: Team,
    val toTeam: Team,
    var fee: Int = 0,
    var wage: Int = 0,
    var years: Int = 0,
    var status: NegotiationStatus = NegotiationStatus.PENDING,
    var counterFee: Int = 0,
    var demandedWage: Int = 0,
    var message: String = "",
    var weekCreated: Int = 0,
    var type: TransferType = TransferType.PERMANENT,
    var loanSeasons: Int = 1
)

class IncomingOffer(
    val id: Int,
    val player: Player,
    val fromTeam: Team,
    val toTeam: Team,
    var fee: Int,
    var status: NegotiationStatus = NegotiationStatus.PENDING,
    var message: String = "",
    var weekCreated: Int = 0
)

class MasterLeagueState(
    var league: LeagueState,
    var budget: Int,
    val playerTeam: Team,
    var seasonNumber: Int = 1,
    val allLeagues: LinkedHashMap<String, LeagueState> = LinkedHashMap(),
    val allResults: LinkedHashMap<String, MutableList<List<MatchResult>>> = LinkedHashMap(),
    val news: MutableList<NewsItem> = mutableListOf(),
    var currentWeek: Int = 0,
    val competitions: MutableList<TournamentState> = mutableListOf(),
    val transferLog: MutableList<TransferRecord> = mutableListOf(),
    val topScorers: LinkedHashMap<String, MutableMap<String, Int>> = LinkedHashMap(),
    var wageBudget: Int = 4_000_000,
    val activeNegotiations: MutableList<TransferOffer> = mutableListOf(),
    val contractYears: MutableMap<String, Int> = LinkedHashMap(),
    val playerWages: MutableMap<String, Int> = LinkedHashMap(),
    val releaseClauses: MutableMap<String, Int> = LinkedHashMap(),
    val incomingOffers: MutableList<IncomingOffer> = mutableListOf(),
    val loanOrigin: MutableMap<String, Team> = LinkedHashMap(),
    val loanEndSeason: MutableMap<String, Int> = LinkedHashMap()
) {
    private var nextOfferId: Int = 1
    private var nextIncomingId: Int = 1

    init {
        if (allLeagues.isEmpty()) allLeagues[league.name] = league
        if (!allResults.containsKey(league.name)) allResults[league.name] = mutableListOf()
        if (!topScorers.containsKey(league.name)) topScorers[league.name] = LinkedHashMap()
        initContracts()
    }

    private fun initContracts() {
        val rnd = Random(42)
        for (p in playerTeam.players) {
            if (!contractYears.containsKey(p.name)) {
                contractYears[p.name] = 2 + rnd.nextInt(3)
            }
        }
    }

    val userLeagueName: String get() = league.name

    val currentWindow: TransferWindow
        get() = when {
            currentWeek < 6 -> TransferWindow.SUMMER
            currentWeek in 18..21 -> TransferWindow.WINTER
            else -> TransferWindow.CLOSED
        }

    fun userFixture(): Pair<Team, Team>? {
        val ls = allLeagues[userLeagueName] ?: return null
        if (ls.currentRound >= ls.fixtures.size) return null
        val round = ls.fixtures[ls.currentRound]
        val pIdx = ls.playerTeamIdx
        if (pIdx < 0) return null
        val pair = round.firstOrNull { it.first == pIdx || it.second == pIdx } ?: return null
        return ls.teams[pair.first] to ls.teams[pair.second]
    }

    fun advanceWeek(userResult: MatchResult? = null) {
        for ((leagueName, ls) in allLeagues) {
            if (ls.currentRound >= ls.fixtures.size) continue
            val round = ls.fixtures[ls.currentRound]
            val roundResults = mutableListOf<MatchResult>()
            val scorers = topScorers.getOrPut(leagueName) { LinkedHashMap() }

            for ((homeIdx, awayIdx) in round) {
                val home = ls.teams[homeIdx]
                val away = ls.teams[awayIdx]
                val isUserMatch = leagueName == userLeagueName &&
                    (homeIdx == ls.playerTeamIdx || awayIdx == ls.playerTeamIdx)

                val result = when {
                    isUserMatch && userResult != null &&
                        userResult.homeTeam.name == home.name &&
                        userResult.awayTeam.name == away.name -> userResult
                    isUserMatch && userResult != null &&
                        userResult.awayTeam.name == home.name &&
                        userResult.homeTeam.name == away.name -> MatchResult(
                        home, away,
                        userResult.awayScore, userResult.homeScore,
                        userResult.goals.map { GoalEvent(it.scorer, 1 - it.team, it.minute) },
                        userResult.awayShots, userResult.homeShots,
                        1f - userResult.homePossession
                    )
                    else -> MatchSimulator.simulate(home, away)
                }

                roundResults.add(result)
                updateStandings(ls, homeIdx, awayIdx, result)
                for (g in result.goals) {
                    scorers[g.scorer] = (scorers[g.scorer] ?: 0) + 1
                }
            }
            allResults.getOrPut(leagueName) { mutableListOf() }.add(roundResults)
            ls.currentRound++
        }
        currentWeek++
        generateNews(userResult)
        maybeGenerateIncomingOffer()
    }

    private fun updateStandings(ls: LeagueState, homeIdx: Int, awayIdx: Int, r: MatchResult) {
        val h = ls.standings[homeIdx]
        val a = ls.standings[awayIdx]
        h.played++; a.played++
        h.gf += r.homeScore; h.ga += r.awayScore
        a.gf += r.awayScore; a.ga += r.homeScore
        when {
            r.homeScore > r.awayScore -> { h.won++; a.lost++ }
            r.homeScore < r.awayScore -> { a.won++; h.lost++ }
            else -> { h.drawn++; a.drawn++ }
        }
    }

    private val lastLeaders = LinkedHashMap<String, String>()

    private fun generateNews(userResult: MatchResult?) {
        if (userResult != null) {
            val hs = userResult.homeScore
            val as_ = userResult.awayScore
            val headline = when {
                abs(hs - as_) >= 3 ->
                    "${userResult.homeTeam.name} ${hs}-${as_} ${userResult.awayTeam.name} — THRASHING!"
                hs > as_ -> "${userResult.homeTeam.name} beat ${userResult.awayTeam.name} ${hs}-${as_}"
                as_ > hs -> "${userResult.awayTeam.name} win at ${userResult.homeTeam.name} ${as_}-${hs}"
                else -> "${userResult.homeTeam.name} ${hs}-${as_} ${userResult.awayTeam.name} — share the spoils"
            }
            news.add(NewsItem(currentWeek, seasonNumber, "result", headline,
                "Week $currentWeek • Master League"))
        }

        for ((leagueName, ls) in allLeagues) {
            val sorted = ls.standings.sortedWith(
                compareByDescending<StandingsRow> { it.points }
                    .thenByDescending { it.gd }
                    .thenByDescending { it.gf }
            )
            if (sorted.isNotEmpty() && sorted[0].played > 0) {
                val top = sorted[0]
                val leaderName = top.team.name
                if (lastLeaders[leagueName] != leaderName) {
                    lastLeaders[leagueName] = leaderName
                    news.add(NewsItem(currentWeek, seasonNumber, "title",
                        "$leaderName top $leagueName with ${top.points} pts",
                        "League update"))
                }
            }
        }

        for ((leagueName, scorers) in topScorers) {
            val best = scorers.maxByOrNull { it.value } ?: continue
            if (best.value >= 5 && currentWeek % 5 == 0) {
                news.add(NewsItem(currentWeek, seasonNumber, "top",
                    "${best.key} leads $leagueName with ${best.value} goals",
                    "Golden Boot race"))
            }
        }

        if (news.size > 200) {
            val trim = news.size - 200
            news.removeAll(news.take(trim))
        }
    }

    fun standingsSorted(leagueName: String): List<StandingsRow> {
        val ls = allLeagues[leagueName] ?: return emptyList()
        return ls.standings.sortedWith(
            compareByDescending<StandingsRow> { it.points }
                .thenByDescending { it.gd }
                .thenByDescending { it.gf }
        )
    }

    fun latestResults(leagueName: String): List<MatchResult> =
        allResults[leagueName]?.lastOrNull() ?: emptyList()

    fun isSeasonComplete(): Boolean = allLeagues.values.all { it.isComplete() }

    // ============ AI INCOMING OFFERS ============

    private fun maybeGenerateIncomingOffer() {
        if (currentWindow == TransferWindow.CLOSED) return
        if (currentWeek % 4 != 0) return
        val rng = Random(currentWeek * 31 + seasonNumber * 17)
        if (rng.nextFloat() > 0.55f) return

        val candidates = playerTeam.players.filter {
            it.rating >= 78 &&
                incomingOffers.none { o -> o.player.name == it.name && o.status == NegotiationStatus.PENDING }
        }
        if (candidates.isEmpty()) return
        val target = candidates[rng.nextInt(candidates.size)]

        val buyers = allLeagues.values.flatMap { it.teams }
            .filter { it.name != playerTeam.name && it.overall >= target.rating - 8 }
        if (buyers.isEmpty()) return
        val buyer = buyers[rng.nextInt(buyers.size)]

        val baseValue = playerValue(target, playerTeam)
        val mult = 0.85f + rng.nextFloat() * 0.55f
        val fee = (baseValue * mult).toInt()

        val offer = IncomingOffer(
            id = nextIncomingId++,
            player = target,
            fromTeam = buyer,
            toTeam = playerTeam,
            fee = fee,
            weekCreated = currentWeek
        )
        incomingOffers.add(offer)
        news.add(NewsItem(currentWeek, seasonNumber, "transfer",
            "${buyer.name} bid $${"%,d".format(fee)} for ${target.name}",
            "Incoming transfer offer"))
    }

    fun acceptIncomingOffer(offer: IncomingOffer): Boolean {
        if (offer.status != NegotiationStatus.PENDING) return false
        if (!playerTeam.players.removeAll { it.name == offer.player.name }) return false

        var num = offer.player.number
        if (offer.fromTeam.players.any { it.number == num }) {
            num = (1..99).firstOrNull { n -> offer.fromTeam.players.none { it.number == n } } ?: 99
        }
        offer.fromTeam.players.add(offer.player.copy(number = num))
        budget += offer.fee
        contractYears.remove(offer.player.name)
        releaseClauses.remove(offer.player.name)
        playerWages.remove(offer.player.name)
        transferLog.add(TransferRecord(currentWeek, seasonNumber, offer.player.name,
            playerTeam.name, offer.fromTeam.name, offer.fee))
        offer.status = NegotiationStatus.COMPLETED
        offer.message = "Sold to ${offer.fromTeam.name}"
        news.add(NewsItem(currentWeek, seasonNumber, "transfer",
            "${offer.fromTeam.name} sign ${offer.player.name} from ${playerTeam.name}",
            "Fee: $${"%,d".format(offer.fee)}"))
        return true
    }

    fun rejectIncomingOffer(offer: IncomingOffer) {
        if (offer.status != NegotiationStatus.PENDING) return
        offer.status = NegotiationStatus.CLUB_REJECTED
        offer.message = "Rejected"
    }

    fun pendingIncomingOffers(): List<IncomingOffer> =
        incomingOffers.filter { it.status == NegotiationStatus.PENDING }

    // ============ CONTRACT RENEWAL ============

    fun renewContract(player: Player, years: Int, wage: Int): Boolean {
        if (!playerTeam.players.any { it.name == player.name }) return false
        if (years !in 1..6) return false
        val demanded = playerDemandedWage(player, playerTeam, playerTeam)
        if (wage < demanded) return false

        val currentWage = playerWage(player)
        val newBill = weeklyWageBill() - currentWage + wage
        if (newBill > wageBudget) return false

        contractYears[player.name] = years
        playerWages[player.name] = wage
        news.add(NewsItem(currentWeek, seasonNumber, "transfer",
            "${player.name} renews with ${playerTeam.name}",
            "$years year(s) · $${"%,d".format(wage)}/wk"))
        return true
    }

    fun expiringContracts(): List<Player> =
        playerTeam.players.filter { (contractYears[it.name] ?: 99) <= 1 }

    // ============ TRANSFER NEGOTIATION ============

    fun playerWage(player: Player): Int = playerWages[player.name] ?: (player.rating * 1000)

    fun weeklyWageBill(): Int = playerTeam.players.sumOf { playerWage(it) }

    fun wageBudgetRemaining(): Int = wageBudget - weeklyWageBill()

    fun playerValue(player: Player, team: Team): Int {
        val base = player.price
        val top11 = team.players.sortedByDescending { it.rating }.take(11)
        val idx = top11.indexOfFirst { it.name == player.name }
        val mult = when {
            idx in 0..2 -> 1.5f
            idx in 3..6 -> 1.25f
            idx in 7..10 -> 1.1f
            else -> 0.9f
        }
        return (base * mult).toInt()
    }

    fun ageAskingMod(player: Player): Float = when {
        player.age <= 20 -> 1.2f
        player.age <= 27 -> 1.0f
        player.age <= 30 -> 0.9f
        player.age <= 33 -> 0.7f
        else -> 0.5f
    }

    fun ageWageMod(player: Player): Float = when {
        player.age <= 20 -> 0.85f
        player.age <= 27 -> 1.0f
        player.age <= 31 -> 1.1f
        player.age <= 34 -> 1.2f
        else -> 1.3f
    }

    fun formMod(player: Player, factor: Float): Float =
        1f + (player.form * factor)

    fun playerAskingPrice(player: Player, team: Team): Int {
        val base = playerValue(player, team)
        val ask = 1.35f * ageAskingMod(player) * formMod(player, 0.05f)
        return (base * ask).toInt()
    }

    fun playerReservePrice(player: Player, team: Team): Int =
        playerValue(player, team)

    fun releaseClauseFor(player: Player, team: Team): Int {
        releaseClauses[player.name]?.let { return it }
        val rnd = Random(player.name.hashCode())
        val base = playerValue(player, team)
        val mult = 2.5f + rnd.nextFloat() * 1.5f
        val clause = (base * mult).toInt()
        releaseClauses[player.name] = clause
        return clause
    }

    fun playerDemandedWage(player: Player, toTeam: Team, fromTeam: Team): Int {
        val base = playerWage(player)
        val repDiff = toTeam.overall - fromTeam.overall
        val repMult = when {
            repDiff >= 10 -> 1.05f
            repDiff >= 0 -> 1.15f
            repDiff >= -10 -> 1.4f
            else -> 1.7f
        }
        return (base * repMult * ageWageMod(player) * formMod(player, 0.03f)).toInt()
    }

    fun startNegotiation(player: Player, fromTeam: Team, type: TransferType = TransferType.PERMANENT): TransferOffer? {
        if (currentWindow == TransferWindow.CLOSED) return null
        if (fromTeam.name == playerTeam.name) return null

        activeNegotiations.firstOrNull {
            it.player.name == player.name &&
                it.type == type &&
                it.status !in setOf(
                    NegotiationStatus.COMPLETED,
                    NegotiationStatus.CANCELLED,
                    NegotiationStatus.CLUB_REJECTED,
                    NegotiationStatus.PLAYER_REJECTED
                )
        }?.let { return it }

        val offer = TransferOffer(
            id = nextOfferId++,
            player = player,
            fromTeam = fromTeam,
            toTeam = playerTeam,
            fee = 0,
            status = NegotiationStatus.PENDING,
            weekCreated = currentWeek,
            type = type,
            loanSeasons = 1
        )
        activeNegotiations.add(offer)
        return offer
    }

    fun placeBid(offer: TransferOffer, fee: Int): TransferOffer {
        if (currentWindow == TransferWindow.CLOSED) {
            offer.status = NegotiationStatus.WINDOW_CLOSED
            offer.message = "Transfer window is closed"
            return offer
        }
        if (offer.type == TransferType.LOAN) {
            return placeLoanRequest(offer)
        }
        offer.fee = fee
        val clause = releaseClauseFor(offer.player, offer.fromTeam)
        if (fee >= clause) {
            offer.status = NegotiationStatus.PLAYER_STAGE
            offer.demandedWage = playerDemandedWage(offer.player, offer.toTeam, offer.fromTeam)
            offer.message = "Release clause triggered! Negotiate with player."
            return offer
        }

        val asking = playerAskingPrice(offer.player, offer.fromTeam)
        val reserve = playerReservePrice(offer.player, offer.fromTeam)
        when {
            fee >= reserve -> {
                offer.status = NegotiationStatus.PLAYER_STAGE
                offer.demandedWage = playerDemandedWage(offer.player, offer.toTeam, offer.fromTeam)
                offer.message = "Club accepted! Negotiate contract with player."
            }
            fee >= (reserve * 0.7f).toInt() -> {
                val counter = ((asking + reserve) / 2).coerceAtMost(asking)
                offer.status = NegotiationStatus.CLUB_COUNTER
                offer.counterFee = counter
                offer.message = "Club wants $${"%,d".format(counter)}"
            }
            else -> {
                offer.status = NegotiationStatus.CLUB_REJECTED
                offer.message = "Bid too low. Club rejected."
            }
        }
        return offer
    }

    fun placeLoanRequest(offer: TransferOffer): TransferOffer {
        if (currentWindow == TransferWindow.CLOSED) {
            offer.status = NegotiationStatus.WINDOW_CLOSED
            offer.message = "Transfer window is closed"
            return offer
        }
        val top11 = offer.fromTeam.players.sortedByDescending { it.rating }.take(11)
        val inTop11 = top11.any { it.name == offer.player.name }
        if (inTop11 && offer.player.rating >= 80) {
            offer.status = NegotiationStatus.CLUB_REJECTED
            offer.message = "${offer.fromTeam.name} refuses to loan key player"
            return offer
        }
        offer.fee = 0
        offer.status = NegotiationStatus.PLAYER_STAGE
        offer.demandedWage = playerDemandedWage(offer.player, offer.toTeam, offer.fromTeam)
        offer.message = "Loan agreed! Negotiate player wages."
        return offer
    }

    fun acceptCounter(offer: TransferOffer): TransferOffer {
        if (offer.status != NegotiationStatus.CLUB_COUNTER) return offer
        return placeBid(offer, offer.counterFee)
    }

    fun placeContractOffer(offer: TransferOffer, wage: Int, years: Int): TransferOffer {
        if (offer.status != NegotiationStatus.PLAYER_STAGE &&
            offer.status != NegotiationStatus.PLAYER_COUNTER &&
            offer.status != NegotiationStatus.PLAYER_REJECTED) return offer
        offer.wage = wage
        offer.years = years
        val demanded = playerDemandedWage(offer.player, offer.toTeam, offer.fromTeam)
        offer.demandedWage = demanded.coerceAtLeast(offer.demandedWage)
        when {
            years < 1 || years > 6 -> {
                offer.status = NegotiationStatus.PLAYER_COUNTER
                offer.message = "Contract must be 1-6 years"
            }
            wage < (demanded * 0.85f).toInt() -> {
                offer.status = NegotiationStatus.PLAYER_REJECTED
                offer.message = "Player insulted. Demands $${"%,d".format(demanded)}/wk."
            }
            wage < demanded -> {
                offer.status = NegotiationStatus.PLAYER_COUNTER
                offer.demandedWage = (demanded * 1.1f).toInt()
                offer.message = "Player wants $${"%,d".format(offer.demandedWage)}/wk"
            }
            else -> {
                offer.status = NegotiationStatus.READY_TO_SIGN
                offer.message = "Contract agreed! Finalize the transfer."
            }
        }
        return offer
    }

    fun finalizeTransfer(offer: TransferOffer): Boolean {
        if (offer.status != NegotiationStatus.READY_TO_SIGN) return false

        if (offer.type == TransferType.PERMANENT && budget < offer.fee) {
            offer.status = NegotiationStatus.CANCELLED
            offer.message = "Insufficient transfer budget"
            return false
        }

        val currentWage = if (offer.type == TransferType.LOAN) 0 else playerWage(offer.player)
        val newWageBill = weeklyWageBill() - (if (playerTeam.players.any { it.name == offer.player.name }) currentWage else 0) + offer.wage
        if (newWageBill > wageBudget) {
            offer.status = NegotiationStatus.CANCELLED
            offer.message = "Wage budget exceeded ($${"%,d".format(newWageBill)} / $${"%,d".format(wageBudget)})"
            return false
        }
        if (!offer.fromTeam.players.removeAll { it.name == offer.player.name }) {
            offer.status = NegotiationStatus.CANCELLED
            offer.message = "Player no longer available"
            return false
        }

        if (offer.type == TransferType.PERMANENT) {
            budget -= offer.fee
            contractYears[offer.player.name] = offer.years
        } else {
            loanOrigin[offer.player.name] = offer.fromTeam
            loanEndSeason[offer.player.name] = seasonNumber + offer.loanSeasons
            contractYears[offer.player.name] = offer.loanSeasons
        }
        playerWages[offer.player.name] = offer.wage

        var num = offer.player.number
        if (playerTeam.players.any { it.number == num }) {
            num = (1..99).firstOrNull { n -> playerTeam.players.none { it.number == n } } ?: 99
        }
        playerTeam.players.add(offer.player.copy(number = num))

        transferLog.add(TransferRecord(currentWeek, seasonNumber, offer.player.name,
            offer.fromTeam.name, playerTeam.name, offer.fee))

        val desc = if (offer.type == TransferType.LOAN) "loan" else "sign"
        val detail = if (offer.type == TransferType.LOAN) {
            "Loan for ${offer.loanSeasons} season(s) · $${"%,d".format(offer.wage)}/wk"
        } else {
            "Fee: $${"%,d".format(offer.fee)} · ${offer.years}yr · $${"%,d".format(offer.wage)}/wk"
        }
        news.add(NewsItem(currentWeek, seasonNumber, "transfer",
            "${playerTeam.name} $desc ${offer.player.name} from ${offer.fromTeam.name}",
            detail))

        offer.status = NegotiationStatus.COMPLETED
        offer.message = "Transfer completed!"
        return true
    }

    fun cancelOffer(offer: TransferOffer) {
        offer.status = NegotiationStatus.CANCELLED
        offer.message = "Cancelled"
    }

    fun activeOffers(): List<TransferOffer> =
        activeNegotiations.filter {
            it.status !in setOf(
                NegotiationStatus.COMPLETED,
                NegotiationStatus.CANCELLED
            )
        }

    fun completedOffers(): List<TransferOffer> =
        activeNegotiations.filter { it.status == NegotiationStatus.COMPLETED }

    // ============ SEASON ROLLOVER ============

    fun processSeasonRollover() {
        val expiring = mutableListOf<String>()
        for ((name, years) in contractYears.toList()) {
            if (years <= 1 && playerTeam.players.any { it.name == name }) {
                news.add(NewsItem(currentWeek, seasonNumber, "transfer",
                    "$name's contract expires",
                    "Renew now or leave on a free transfer"))
            }
            val newYears = years - 1
            if (newYears <= 0) expiring.add(name)
            else contractYears[name] = newYears
        }

        val loanReturns = mutableListOf<String>()
        for ((name, endSeason) in loanEndSeason.toList()) {
            if (seasonNumber >= endSeason) loanReturns.add(name)
        }
        for (name in loanReturns) {
            val origin = loanOrigin[name] ?: continue
            val player = playerTeam.players.firstOrNull { it.name == name } ?: continue
            playerTeam.players.removeAll { it.name == name }
            var num = player.number
            if (origin.players.any { it.number == num }) {
                num = (1..99).firstOrNull { n -> origin.players.none { it.number == n } } ?: 99
            }
            origin.players.add(player.copy(number = num))
            loanOrigin.remove(name)
            loanEndSeason.remove(name)
            contractYears.remove(name)
            playerWages.remove(name)
            news.add(NewsItem(currentWeek, seasonNumber, "transfer",
                "$name returns to ${origin.name} after loan",
                "Loan expired"))
        }

        for (name in expiring) {
            if (playerTeam.players.any { it.name == name }) {
                playerTeam.players.removeAll { it.name == name }
                playerWages.remove(name)
                releaseClauses.remove(name)
                transferLog.add(TransferRecord(currentWeek, seasonNumber, name,
                    playerTeam.name, "Free", 0))
                news.add(NewsItem(currentWeek, seasonNumber, "transfer",
                    "$name leaves ${playerTeam.name} on a free transfer",
                    "Contract expired"))
            }
            contractYears.remove(name)
        }
    }

    fun rolloverSeason(): MasterLeagueState? {
        val newAllLeagues = LinkedHashMap<String, LeagueState>()
        for ((leagueName, ls) in allLeagues) {
            val teams = ls.teams
            val playerIdx = if (leagueName == userLeagueName) ls.playerTeamIdx else -1
            newAllLeagues[leagueName] = Db.generateDoubleLeague(leagueName, teams, playerIdx)
        }
        val newUserLeague = newAllLeagues[userLeagueName] ?: return null
        val newPlayerTeam = if (newUserLeague.playerTeamIdx >= 0)
            newUserLeague.teams[newUserLeague.playerTeamIdx] else playerTeam

        val newWorld = MasterLeagueState(
            league = newUserLeague,
            budget = budget,
            playerTeam = newPlayerTeam,
            seasonNumber = seasonNumber + 1,
            allLeagues = newAllLeagues,
            allResults = LinkedHashMap(),
            news = mutableListOf(),
            currentWeek = 0,
            competitions = mutableListOf(),
            transferLog = transferLog.toMutableList(),
            topScorers = LinkedHashMap(),
            wageBudget = wageBudget,
            activeNegotiations = mutableListOf(),
            contractYears = contractYears.toMutableMap(),
            playerWages = playerWages.toMutableMap(),
            releaseClauses = releaseClauses.toMutableMap(),
            incomingOffers = mutableListOf(),
            loanOrigin = loanOrigin.toMutableMap(),
            loanEndSeason = loanEndSeason.toMutableMap()
        )
        newWorld.news.addAll(news.takeLast(80))
        newWorld.processSeasonRollover()
        return newWorld
    }
}

data class CareerStats(
    var matches: Int = 0,
    var wins: Int = 0, var draws: Int = 0, var losses: Int = 0,
    var goalsFor: Int = 0, var goalsAgainst: Int = 0,
    var leagueTitles: Int = 0, var cupTitles: Int = 0, var tournamentTitles: Int = 0
) {
    fun recordMatch(playerScore: Int, oppScore: Int) {
        matches++
        goalsFor += playerScore
        goalsAgainst += oppScore
        when {
            playerScore > oppScore -> wins++
            playerScore < oppScore -> losses++
            else -> draws++
        }
    }
}

data class MatchScorer(val minute: Int, val playerName: String)

class BracketMatch(
    var home: Team, var away: Team,
    var homeScore: Int = -1, var awayScore: Int = -1,
    var played: Boolean = false,
    val homeScorers: MutableList<MatchScorer> = mutableListOf(),
    val awayScorers: MutableList<MatchScorer> = mutableListOf()
) {
    val winner: Team? get() = when {
        !played -> null
        homeScore > awayScore -> home
        awayScore > homeScore -> away
        else -> home
    }
}

enum class TournamentStage { GROUP, KNOCKOUT, FINISHED }
enum class TournamentFormat { KNOCKOUT, GROUP_KNOCKOUT }

data class GroupEntry(val team: Team) {
    var played: Int = 0
    var won: Int = 0
    var drawn: Int = 0
    var lost: Int = 0
    var gf: Int = 0
    var ga: Int = 0
    val points: Int get() = won * 3 + drawn
    val gd: Int get() = gf - ga
}

class TournamentState(
    val name: String,
    val playerTeam: Team,
    val bracket: MutableList<MutableList<BracketMatch>> = mutableListOf(),
    var currentRound: Int = 0,
    var playerMatchIndex: Int = -1,
    var finished: Boolean = false,
    var playerWon: Boolean = false,
    var needsAdvance: Boolean = false,
    val format: TournamentFormat = TournamentFormat.KNOCKOUT,
    var stage: TournamentStage = TournamentStage.KNOCKOUT,
    val groupA: MutableList<Team>? = null,
    val groupB: MutableList<Team>? = null,
    val groupMatches: MutableList<BracketMatch>? = null,
    val playerMatchIndices: MutableList<Int>? = null,
    var currentGroupRound: Int = 0
)

data class TournamentDef(
    val name: String,
    val teamCount: Int,
    val pool: List<Team>,
    val hasGroupStage: Boolean = false
)

object Db {
    var datasetStatus: String = "not loaded"
        private set

    private fun hexToColor(hex: String): Color {
        val h = hex.trim().removePrefix("#")
        val padded = when (h.length) { 6 -> "${h}FF"; 8 -> h; else -> "FFFFFFFF" }
        return Color.valueOf(padded).cpy()
    }

    private const val RAW_TEAMS = """
Premier League|England|Manchester City|MCI|#6CABDD|#FFFFFF|91|90|90|88
Premier League|England|Arsenal|ARS|#EF0107|#FFFFFF|88|88|87|87
Premier League|England|Liverpool|LIV|#C8102E|#FFFFFF|87|88|85|86
Premier League|England|Manchester United|MUN|#DA291C|#FBE122|84|85|83|83
Premier League|England|Chelsea|CHE|#034694|#FFFFFF|84|84|84|83
Premier League|England|Tottenham Hotspur|TOT|#132257|#FFFFFF|83|84|82|82
Premier League|England|Newcastle United|NEW|#241F20|#FFFFFF|82|82|80|82
Premier League|England|Aston Villa|AVL|#670E36|#95BFE5|81|82|80|80
Premier League|England|Brighton|BHA|#0057B8|#FFFFFF|79|79|80|77
Premier League|England|West Ham United|WHU|#7A263A|#1BB1E7|78|77|78|79
Premier League|England|Everton|EVE|#003399|#FFFFFF|76|74|75|77
Premier League|England|Wolverhampton|WOL|#FDB913|#231F20|75|75|75|75
Premier League|England|Crystal Palace|CRY|#1B458F|#C4122E|75|76|74|75
Premier League|England|Bournemouth|BOU|#DA291C|#000000|78|78|78|77
Premier League|England|Brentford|BRE|#E30613|#FFFFFF|76|77|75|76
Premier League|England|Fulham|FUL|#FFFFFF|#000000|77|77|77|77
Premier League|England|Nottingham Forest|NFO|#DD0000|#FFFFFF|79|80|78|79
Premier League|England|Leeds United|LEE|#FFFFFF|#1D428A|75|76|74|75
Premier League|England|Burnley|BUR|#6C1D45|#99D6EA|73|72|73|74
Premier League|England|Sunderland|SUN|#EB172B|#FFFFFF|74|74|73|75
La Liga|Spain|Real Madrid|RMA|#FEBE10|#FFFFFF|92|91|90|89
La Liga|Spain|Barcelona|BAR|#A50044|#004D98|89|90|88|87
La Liga|Spain|Atletico Madrid|ATM|#CB3524|#FFFFFF|86|85|86|87
La Liga|Spain|Sevilla|SEV|#D40024|#FFFFFF|80|79|80|81
La Liga|Spain|Real Sociedad|RSO|#0067B1|#FFFFFF|80|80|81|79
La Liga|Spain|Villarreal|VIL|#FFE667|#005187|78|79|79|76
La Liga|Spain|Valencia|VAL|#F18E00|#000000|76|75|76|76
La Liga|Spain|Athletic Bilbao|ATH|#EE2523|#FFFFFF|77|76|77|77
La Liga|Spain|Real Betis|BET|#00954C|#FFFFFF|77|77|78|76
La Liga|Spain|Girona|GIR|#D4001A|#FFFFFF|76|78|75|73
La Liga|Spain|Osasuna|OSA|#DA291C|#0A346F|74|74|74|74
La Liga|Spain|Celta Vigo|CEL|#8AC3EE|#FFFFFF|73|73|73|73
La Liga|Spain|Mallorca|MLL|#E20613|#000000|74|74|74|74
La Liga|Spain|Rayo Vallecano|RAY|#FFFFFF|#E53027|74|74|74|73
La Liga|Spain|Getafe|GET|#005999|#FFFFFF|73|72|73|74
La Liga|Spain|Alaves|ALA|#0761AF|#FFFFFF|73|72|73|74
La Liga|Spain|Espanyol|EPD|#007FC8|#FFFFFF|72|72|72|73
La Liga|Spain|Elche|ELC|#00913F|#FFFFFF|72|72|72|72
La Liga|Spain|Levante|LEV|#B4053F|#003DA5|71|71|71|71
La Liga|Spain|Real Oviedo|OVI|#0050A0|#FFFFFF|71|71|71|72
Bundesliga|Germany|Bayern Munich|FCB|#DC052D|#FFFFFF|90|91|89|88
Bundesliga|Germany|Borussia Dortmund|BVB|#FDE100|#000000|85|86|84|84
Bundesliga|Germany|RB Leipzig|RBL|#DD0741|#FFFFFF|83|84|83|82
Bundesliga|Germany|Bayer Leverkusen|B04|#E32221|#000000|86|87|86|85
Bundesliga|Germany|Eintracht Frankfurt|SGE|#E1000F|#000000|78|79|77|78
Bundesliga|Germany|Wolfsburg|WOB|#65B32E|#FFFFFF|76|76|76|76
Bundesliga|Germany|Freiburg|SCF|#5D1A1F|#000000|76|75|76|77
Bundesliga|Germany|Union Berlin|FCU|#EB1923|#FFFFFF|74|73|74|76
Bundesliga|Germany|Mainz|M05|#C3141E|#FFFFFF|74|74|74|74
Bundesliga|Germany|Hoffenheim|TSG|#1961B5|#FFFFFF|75|76|75|74
Bundesliga|Germany|Werder Bremen|SVW|#1D9053|#FFFFFF|74|75|74|74
Bundesliga|Germany|Stuttgart|VFB|#FFFFFF|#E32219|77|78|77|76
Bundesliga|Germany|Borussia M'gladbach|BMG|#000000|#FFFFFF|75|76|75|74
Bundesliga|Germany|Augsburg|FCA|#BA3733|#FFFFFF|73|73|73|73
Bundesliga|Germany|Koln|KOE|#FFFFFF|#ED1C24|73|73|73|72
Bundesliga|Germany|Hamburg|HSV|#0A3F86|#000000|72|72|72|72
Bundesliga|Germany|Heidenheim|FCH|#E30613|#FFFFFF|72|72|72|72
Bundesliga|Germany|St. Pauli|STP|#6B4A2B|#FFFFFF|71|71|71|72
Serie A|Italy|Inter|INT|#0068A8|#000000|87|88|87|87
Serie A|Italy|AC Milan|MIL|#FB090B|#000000|85|85|85|85
Serie A|Italy|Juventus|JUV|#000000|#FFFFFF|84|84|84|85
Serie A|Italy|Napoli|NAP|#12A0D7|#FFFFFF|83|84|83|82
Serie A|Italy|Roma|ROM|#8E1F2F|#F0BC42|82|82|82|82
Serie A|Italy|Lazio|LAZ|#87D8F7|#FFFFFF|81|82|81|80
Serie A|Italy|Atalanta|ATA|#1D71B8|#000000|82|84|81|79
Serie A|Italy|Fiorentina|FIO|#4D2C8B|#FFFFFF|78|79|78|77
Serie A|Italy|Bologna|BOL|#A21C25|#1E2A55|78|78|79|77
Serie A|Italy|Torino|TOR|#A6192E|#FFFFFF|75|74|75|76
Serie A|Italy|Udinese|UDI|#000000|#FFFFFF|73|73|73|74
Serie A|Italy|Genoa|GEN|#B71F2E|#00265D|73|73|73|73
Serie A|Italy|Como|COM|#005CA9|#FFFFFF|74|74|74|73
Serie A|Italy|Cagliari|CAG|#002350|#B90E2E|72|72|72|72
Serie A|Italy|Hellas Verona|VER|#FFC72C|#003DA5|71|71|71|71
Serie A|Italy|Lecce|LEC|#FFD200|#E30613|71|71|71|71
Serie A|Italy|Parma|PAR|#FFFFFF|#000000|71|71|71|71
Serie A|Italy|Sassuolo|SAS|#00A752|#000000|72|72|72|72
Serie A|Italy|Pisa|PIS|#005CA9|#FFFFFF|70|70|70|70
Serie A|Italy|Cremonese|CRE|#C8102E|#FFFFFF|70|70|70|70
Ligue 1|France|Paris Saint-Germain|PSG|#004170|#DA291C|88|89|88|86
Ligue 1|France|Monaco|ASM|#E20E0E|#FFFFFF|82|83|81|81
Ligue 1|France|Marseille|OM|#2FAEE0|#FFFFFF|81|82|80|80
Ligue 1|France|Lyon|OL|#DA001A|#004B8D|79|80|79|78
Ligue 1|France|Lille|LIL|#E01E13|#FFFFFF|79|79|79|79
Ligue 1|France|Nice|NIC|#ED1C24|#000000|77|77|77|77
Ligue 1|France|Rennes|REN|#E23A2E|#000000|77|78|77|76
Ligue 1|France|Lens|RCL|#E71D25|#FFE500|76|76|76|76
Ligue 1|France|Strasbourg|RCS|#009AE4|#FFFFFF|74|74|74|74
Ligue 1|France|Nantes|NAN|#FDC300|#00864D|73|73|73|73
Ligue 1|France|Toulouse|TOU|#6E2585|#FFFFFF|74|74|74|73
Ligue 1|France|Brest|BRS|#E30613|#FFFFFF|74|74|74|73
Ligue 1|France|Auxerre|AUX|#0055A4|#FFFFFF|72|72|72|72
Ligue 1|France|Angers|ANG|#000000|#FFFFFF|71|71|71|71
Ligue 1|France|Le Havre|HAC|#0055A4|#FFFFFF|71|71|71|71
Ligue 1|France|Lorient|LOR|#F77F00|#000000|72|72|72|72
Ligue 1|France|Metz|MET|#8B0000|#FFFFFF|71|71|71|71
Ligue 1|France|Paris FC|PFC|#004B8D|#FFFFFF|72|72|72|72
National|Brazil|Brazil|BRA|#009C3B|#FFDF00|92|92|91|90
National|Argentina|Argentina|ARG|#74ACDF|#FFFFFF|91|92|90|89
National|France|France NT|FRA|#0055A4|#FFFFFF|90|90|89|89
National|England|England NT|ENG|#FFFFFF|#CE1124|88|88|87|87
National|Spain|Spain NT|ESP|#AA151B|#F1BF00|88|88|88|87
National|Germany|Germany NT|GER|#000000|#DD0000|87|87|87|86
National|Portugal|Portugal NT|POR|#006600|#FF0000|87|88|86|86
National|Netherlands|Netherlands NT|NED|#F36C21|#FFFFFF|86|87|85|86
National|Uganda|Uganda|UGA|#000000|#FCDC04|74|74|73|74
National|Nigeria|Nigeria|NGA|#008751|#FFFFFF|80|80|79|80
National|Senegal|Senegal|SEN|#00853F|#FDEF42|82|82|81|82
National|Egypt|Egypt|EGY|#CE1126|#FFFFFF|79|79|79|79
National|Morocco|Morocco|MAR|#C1272D|#006233|82|82|81|82
National|Cameroon|Cameroon|CMR|#007A5E|#CE1126|78|78|77|78
National|Ghana|Ghana|GHA|#006B3F|#FCD116|77|77|77|77
National|Ivory Coast|Ivory Coast|CIV|#F77F00|#FFFFFF|78|79|77|77
National|Italy|Italy NT|ITA|#0066CC|#FFFFFF|86|86|86|86
National|Belgium|Belgium NT|BEL|#000000|#FDDA24|85|85|85|84
National|Croatia|Croatia NT|CRO|#FF0000|#FFFFFF|83|83|83|82
National|Uruguay|Uruguay NT|URU|#74ACDF|#FFFFFF|82|82|81|82
National|Colombia|Colombia NT|COL|#FCD116|#003893|81|81|80|80
National|Mexico|Mexico NT|MEX|#006847|#FFFFFF|80|80|79|80
National|USA|USA NT|USA|#FFFFFF|#3C3B6E|79|79|79|79
National|Japan|Japan NT|JPN|#0000FF|#FFFFFF|80|80|80|79
National|South Korea|South Korea NT|KOR|#FFFFFF|#CD2E3A|79|79|78|79
National|Denmark|Denmark NT|DEN|#C60C30|#FFFFFF|81|81|80|81
National|Switzerland|Switzerland NT|SUI|#D52B1E|#FFFFFF|79|79|79|79
National|Poland|Poland NT|POL|#FFFFFF|#DC143C|79|79|78|79
National|Turkey|Turkey NT|TUR|#E30A17|#FFFFFF|78|78|78|77
National|Australia|Australia NT|AUS|#FFCD00|#00843D|74|74|73|74
National|Saudi Arabia|Saudi Arabia NT|KSA|#006C35|#FFFFFF|73|73|73|72
National|Qatar|Qatar NT|QAT|#8A1538|#FFFFFF|72|72|72|72
National|Tunisia|Tunisia NT|TUN|#E70013|#FFFFFF|76|76|76|76
National|Algeria|Algeria NT|ALG|#006233|#FFFFFF|78|78|77|78
National|Mali|Mali NT|MLI|#14B53A|#FCD116|77|77|77|76
National|South Africa|South Africa NT|RSA|#007A4D|#FFB612|74|74|74|74
National|DR Congo|DR Congo NT|COD|#007FFF|#FCD116|76|76|75|76
National|Burkina Faso|Burkina Faso NT|BFA|#EF2B2D|#009E49|75|75|75|75
National|Guinea|Guinea NT|GUI|#CE1126|#FCD116|75|75|75|75
National|Zambia|Zambia NT|ZAM|#198A00|#EF7D00|73|73|73|73
"""

    val leagues: List<String> get() = rawTeams.map { it.league }.distinct()
    val clubLeagues: List<String> get() =
        rawTeams.map { it.league }.distinct().filter { it != "National" }

    private val rawTeams: List<Team> by lazy {
        val builtIn = RAW_TEAMS.trim().lines().map { line ->
            val p = line.split("|")
            val team = Team(
                league = p[0], country = p[1], name = p[2], short = p[3],
                primary = hexToColor(p[4]), secondary = hexToColor(p[5]),
                overall = p[6].toInt(), attack = p[7].toInt(),
                midfield = p[8].toInt(), defense = p[9].toInt()
            )
            team.players = generateSquad(team)
            team
        }.toMutableList()

        applyEmbeddedRealSquads(builtIn)

        val csvOverrides = loadCsvOverrides()
        if (csvOverrides.isNotEmpty()) {
            for (ov in csvOverrides) {
                val idx = builtIn.indexOfFirst {
                    it.short.equals(ov.short, ignoreCase = true) ||
                        it.name.equals(ov.name, ignoreCase = true)
                }
                if (idx >= 0) {
                    if (ov.players.isNotEmpty()) builtIn[idx].players = ov.players
                } else {
                    builtIn.add(ov)
                }
            }
        } else {
            val jsonOverrides = loadJsonTeams()
            for (ov in jsonOverrides) {
                val idx = builtIn.indexOfFirst {
                    it.short.equals(ov.short, ignoreCase = true) ||
                        it.name.equals(ov.name, ignoreCase = true)
                }
                if (idx >= 0) builtIn[idx] = ov else builtIn.add(ov)
            }
        }

        appendAllCountries(builtIn)
        applyJsonData(builtIn)
        builtIn
    }

    private fun normalizeNationName(n: String): String =
        n.replace(" NT", "", ignoreCase = true).trim().lowercase()

    private fun appendAllCountries(teams: MutableList<Team>) {
        val existingShorts = teams.filter { it.league == "National" }
            .map { it.short.uppercase() }.toMutableSet()
        val existingNames = teams.filter { it.league == "National" }
            .map { normalizeNationName(it.name) }.toMutableSet()

        for (c in CountryDb.all) {
            if (c.code.uppercase() in existingShorts) continue
            if (normalizeNationName(c.name) in existingNames) continue

            val (pri, sec) = CountryDb.colorPair(c)
            val overall = CountryDb.ratingFor(c.code)
            val seed = c.code.hashCode()
            val atk = (overall + ((seed shr 3) % 5) - 2).coerceIn(55, 95)
            val mid = (overall + ((seed shr 7) % 5) - 2).coerceIn(55, 95)
            val def = (overall + ((seed shr 11) % 5) - 2).coerceIn(55, 95)
            val t = Team(
                league = "National", country = c.name, name = c.name, short = c.code,
                primary = pri, secondary = sec,
                overall = overall, attack = atk, midfield = mid, defense = def
            )
            t.players = generateSquad(t)
            teams.add(t)
            existingShorts.add(c.code.uppercase())
            existingNames.add(normalizeNationName(c.name))
        }
    }

    private fun applyJsonData(teams: MutableList<Team>) {
        val map = try {
            PLData.loadAll(teams)
        } catch (e: Exception) {
            Gdx.app?.log("Db", "JSON load failed: ${e.message}")
            emptyMap()
        }
        if (map.isEmpty()) return

        val summary = StringBuilder()

        for ((league, jsonTeams) in map) {
            if (league == "National") continue
            if (jsonTeams.isEmpty()) continue
            teams.removeAll { it.league.equals(league, ignoreCase = true) }
            teams.addAll(jsonTeams)
            summary.append("$league=${jsonTeams.size} ")
        }

        map["National"]?.forEach { jt ->
            val idx = teams.indexOfFirst {
                it.league == "National" &&
                    (it.short.equals(jt.short, true) ||
                        normalizeNationName(it.name) == normalizeNationName(jt.name))
            }
            if (idx >= 0) teams[idx] = jt else teams.add(jt)
            summary.append("NAT:${jt.short} ")
        }

        if (summary.isNotEmpty()) {
            Gdx.app?.log("Db", "JSON applied: $summary")
            datasetStatus = "OK JSON ${summary}| $datasetStatus"
        }
    }

    private fun applyEmbeddedRealSquads(teams: MutableList<Team>) {
        val map = mapOf(
            "MCI" to listOf(
                Player("Ederson", "GK", 87, 31), Player("Stefan Ortega", "GK", 82, 18),
                Player("Kyle Walker", "RB", 81, 2), Player("Ruben Dias", "CB", 89, 3),
                Player("Nathan Ake", "CB", 83, 6), Player("John Stones", "CB", 85, 5),
                Player("Manuel Akanji", "CB", 84, 25), Player("Josko Gvardiol", "LB", 85, 24),
                Player("Rodri", "CDM", 92, 16), Player("Mateo Kovacic", "CM", 83, 8),
                Player("Bernardo Silva", "CM", 87, 20), Player("Kevin De Bruyne", "CAM", 89, 17),
                Player("Phil Foden", "CAM", 88, 47), Player("Erling Haaland", "ST", 93, 9),
                Player("Jeremy Doku", "LW", 85, 11), Player("Savinho", "RW", 82, 26),
                Player("Jack Grealish", "LW", 83, 10), Player("Oscar Bobb", "RW", 76, 52),
                Player("Rico Lewis", "RB", 79, 82), Player("Matheus Nunes", "CM", 80, 27)
            ),
            "ARS" to listOf(
                Player("David Raya", "GK", 85, 22), Player("Neto", "GK", 79, 32),
                Player("Ben White", "RB", 82, 4), Player("William Saliba", "CB", 87, 2),
                Player("Gabriel", "CB", 86, 6), Player("Riccardo Calafiori", "LB", 82, 33),
                Player("Jurrien Timber", "RB", 82, 12), Player("Takehiro Tomiyasu", "RB", 78, 18),
                Player("Declan Rice", "CDM", 87, 41), Player("Thomas Partey", "CDM", 81, 5),
                Player("Martin Odegaard", "CAM", 87, 8), Player("Mikel Merino", "CM", 82, 23),
                Player("Jorginho", "CM", 78, 20), Player("Ethan Nwaneri", "CAM", 76, 53),
                Player("Bukayo Saka", "RW", 88, 7), Player("Gabriel Martinelli", "LW", 82, 11),
                Player("Leandro Trossard", "LW", 82, 19), Player("Kai Havertz", "ST", 82, 29),
                Player("Gabriel Jesus", "ST", 81, 9), Player("Oleksandr Zinchenko", "LB", 79, 17)
            ),
            "LIV" to listOf(
                Player("Alisson", "GK", 88, 1), Player("Caoimhin Kelleher", "GK", 80, 62),
                Player("Trent Alexander-Arnold", "RB", 86, 66), Player("Virgil Van Dijk", "CB", 88, 4),
                Player("Ibrahima Konate", "CB", 84, 5), Player("Andy Robertson", "LB", 84, 26),
                Player("Joe Gomez", "CB", 79, 2), Player("Kostas Tsimikas", "LB", 78, 21),
                Player("Alexis Mac Allister", "CM", 85, 10), Player("Ryan Gravenberch", "CDM", 83, 38),
                Player("Dominik Szoboszlai", "CM", 82, 8), Player("Curtis Jones", "CM", 79, 17),
                Player("Wataru Endo", "CDM", 78, 3), Player("Harvey Elliott", "CAM", 79, 19),
                Player("Mohamed Salah", "RW", 89, 11), Player("Luis Diaz", "LW", 85, 7),
                Player("Cody Gakpo", "LW", 82, 18), Player("Darwin Nunez", "ST", 82, 9),
                Player("Diogo Jota", "ST", 83, 20), Player("Federico Chiesa", "RW", 79, 14)
            ),
            "RMA" to listOf(
                Player("Thibaut Courtois", "GK", 90, 1), Player("Andriy Lunin", "GK", 82, 13),
                Player("Dani Carvajal", "RB", 85, 2), Player("Antonio Rudiger", "CB", 87, 22),
                Player("Eder Militao", "CB", 85, 3), Player("David Alaba", "CB", 83, 4),
                Player("Ferland Mendy", "LB", 83, 23), Player("Fran Garcia", "LB", 79, 20),
                Player("Aurelien Tchouameni", "CDM", 85, 18), Player("Eduardo Camavinga", "CM", 85, 6),
                Player("Federico Valverde", "CM", 87, 15), Player("Luka Modric", "CM", 85, 10),
                Player("Jude Bellingham", "CAM", 90, 5), Player("Vinicius Junior", "LW", 92, 7),
                Player("Kylian Mbappe", "ST", 93, 9), Player("Rodrygo", "RW", 86, 11),
                Player("Brahim Diaz", "RW", 82, 21), Player("Endrick", "ST", 78, 16),
                Player("Arda Guler", "CAM", 82, 24), Player("Lucas Vazquez", "RB", 79, 17)
            ),
            "BAR" to listOf(
                Player("Marc-Andre ter Stegen", "GK", 85, 1), Player("Inaki Pena", "GK", 78, 13),
                Player("Jules Kounde", "RB", 84, 23), Player("Pau Cubarsi", "CB", 82, 2),
                Player("Ronald Araujo", "CB", 84, 4), Player("Andreas Christensen", "CB", 80, 15),
                Player("Alejandro Balde", "LB", 83, 3), Player("Eric Garcia", "CB", 79, 24),
                Player("Frenkie de Jong", "CM", 86, 21), Player("Pedri", "CM", 88, 8),
                Player("Marc Casado", "CDM", 79, 17), Player("Gavi", "CM", 83, 6),
                Player("Dani Olmo", "CAM", 85, 20), Player("Fermin Lopez", "CAM", 80, 16),
                Player("Lamine Yamal", "RW", 88, 27), Player("Raphinha", "LW", 85, 11),
                Player("Robert Lewandowski", "ST", 87, 9), Player("Ferran Torres", "ST", 81, 7),
                Player("Ansu Fati", "LW", 78, 10), Player("Pablo Torre", "CAM", 77, 18)
            ),
            "FCB" to listOf(
                Player("Manuel Neuer", "GK", 88, 1), Player("Sven Ulreich", "GK", 76, 26),
                Player("Joshua Kimmich", "RB", 87, 6), Player("Dayot Upamecano", "CB", 84, 2),
                Player("Kim Min-jae", "CB", 84, 3), Player("Alphonso Davies", "LB", 85, 19),
                Player("Eric Dier", "CB", 79, 15), Player("Hiroki Ito", "CB", 78, 21),
                Player("Leon Goretzka", "CM", 84, 8), Player("Joao Palhinha", "CDM", 83, 16),
                Player("Aleksandar Pavlovic", "CDM", 78, 45), Player("Konrad Laimer", "CM", 80, 27),
                Player("Jamal Musiala", "CAM", 87, 42), Player("Harry Kane", "ST", 90, 9),
                Player("Leroy Sane", "RW", 84, 10), Player("Michael Olise", "RW", 85, 17),
                Player("Serge Gnabry", "LW", 82, 7), Player("Kingsley Coman", "LW", 83, 11),
                Player("Mathys Tel", "ST", 77, 39), Player("Thomas Muller", "CAM", 84, 25)
            ),
            "PSG" to listOf(
                Player("Gianluigi Donnarumma", "GK", 86, 99), Player("Matvey Safonov", "GK", 79, 40),
                Player("Achraf Hakimi", "RB", 85, 2), Player("Marquinhos", "CB", 85, 5),
                Player("Willian Pacho", "CB", 80, 51), Player("Nuno Mendes", "LB", 84, 25),
                Player("Lucas Hernandez", "CB", 81, 21), Player("Presnel Kimpembe", "CB", 80, 3),
                Player("Vitinha", "CM", 85, 17), Player("Warren Zaire-Emery", "CM", 83, 33),
                Player("Fabian Ruiz", "CM", 83, 8), Player("Joao Neves", "CDM", 82, 87),
                Player("Marco Asensio", "CAM", 80, 11), Player("Ousmane Dembele", "RW", 85, 10),
                Player("Bradley Barcola", "LW", 83, 29), Player("Desire Doue", "RW", 78, 14),
                Player("Randal Kolo Muani", "ST", 80, 23), Player("Goncalo Ramos", "ST", 80, 9),
                Player("Lee Kang-in", "CAM", 80, 19), Player("Senny Mayulu", "CM", 75, 24)
            ),
            "INT" to listOf(
                Player("Yann Sommer", "GK", 85, 1), Player("Josep Martinez", "GK", 77, 13),
                Player("Denzel Dumfries", "RB", 83, 2), Player("Alessandro Bastoni", "CB", 86, 95),
                Player("Francesco Acerbi", "CB", 82, 15), Player("Federico Dimarco", "LB", 85, 32),
                Player("Benjamin Pavard", "CB", 83, 28), Player("Stefan de Vrij", "CB", 80, 6),
                Player("Nicolo Barella", "CM", 87, 23), Player("Hakan Calhanoglu", "CDM", 86, 20),
                Player("Henrikh Mkhitaryan", "CM", 82, 22), Player("Davide Frattesi", "CM", 80, 16),
                Player("Kristjan Asllani", "CDM", 77, 21), Player("Piotr Zielinski", "CAM", 81, 7),
                Player("Lautaro Martinez", "ST", 89, 10), Player("Marcus Thuram", "ST", 85, 9),
                Player("Mehdi Taremi", "ST", 79, 99), Player("Joaquin Correa", "ST", 77, 11),
                Player("Carlos Augusto", "LB", 79, 30), Player("Matteo Darmian", "RB", 78, 36)
            )
        )
        for (t in teams) {
            val real = map[t.short] ?: continue
            t.players = real.map { it.copy() }.toMutableList()
        }
    }

    private val TM_LEAGUES = mapOf(
        "GB1" to "Premier League", "ES1" to "La Liga", "L1" to "Bundesliga",
        "IT1" to "Serie A", "FR1" to "Ligue 1"
    )

    private val TM_ALIASES = mapOf(
        "Arsenal FC" to "Arsenal", "Liverpool FC" to "Liverpool", "Chelsea FC" to "Chelsea",
        "Everton FC" to "Everton", "Brentford FC" to "Brentford", "Fulham FC" to "Fulham",
        "Burnley FC" to "Burnley", "Sunderland AFC" to "Sunderland", "AFC Bournemouth" to "Bournemouth",
        "Brighton & Hove Albion" to "Brighton", "Wolverhampton Wanderers" to "Wolverhampton",
        "Real Madrid CF" to "Real Madrid", "FC Barcelona" to "Barcelona",
        "Club Atlético de Madrid" to "Atletico Madrid", "Sevilla FC" to "Sevilla",
        "Real Sociedad de Fútbol" to "Real Sociedad", "Villarreal CF" to "Villarreal",
        "Valencia CF" to "Valencia", "Athletic Club Bilbao" to "Athletic Bilbao",
        "Athletic Club" to "Athletic Bilbao", "Real Betis Balompié" to "Real Betis",
        "Girona FC" to "Girona", "CA Osasuna" to "Osasuna", "RC Celta de Vigo" to "Celta Vigo",
        "RC Celta" to "Celta Vigo", "RCD Mallorca" to "Mallorca", "Getafe CF" to "Getafe",
        "Deportivo Alavés" to "Alaves", "RCD Espanyol Barcelona" to "Espanyol",
        "Elche CF" to "Elche", "Levante UD" to "Levante",
        "FC Bayern München" to "Bayern Munich", "Bayer 04 Leverkusen" to "Bayer Leverkusen",
        "VfL Wolfsburg" to "Wolfsburg", "SC Freiburg" to "Freiburg",
        "1.FC Union Berlin" to "Union Berlin", "1.FSV Mainz 05" to "Mainz",
        "TSG 1899 Hoffenheim" to "Hoffenheim", "SV Werder Bremen" to "Werder Bremen",
        "VfB Stuttgart" to "Stuttgart", "Borussia Mönchengladbach" to "Borussia M'gladbach",
        "FC Augsburg" to "Augsburg", "1.FC Köln" to "Koln", "Hamburger SV" to "Hamburg",
        "1.FC Heidenheim 1846" to "Heidenheim", "FC St. Pauli" to "St. Pauli",
        "FC Internazionale Milano" to "Inter", "Inter Milan" to "Inter",
        "Juventus FC" to "Juventus", "SSC Napoli" to "Napoli", "AS Roma" to "Roma",
        "SS Lazio" to "Lazio", "Atalanta BC" to "Atalanta", "ACF Fiorentina" to "Fiorentina",
        "Bologna FC 1909" to "Bologna", "Torino FC" to "Torino", "Udinese Calcio" to "Udinese",
        "Genoa CFC" to "Genoa", "Como 1907" to "Como", "Cagliari Calcio" to "Cagliari",
        "Hellas Verona" to "Hellas Verona", "US Lecce" to "Lecce", "Parma Calcio 1913" to "Parma",
        "US Sassuolo" to "Sassuolo", "Pisa SC" to "Pisa", "US Cremonese" to "Cremonese",
        "AS Monaco" to "Monaco", "Olympique de Marseille" to "Marseille", "Olympique Marseille" to "Marseille",
        "Olympique Lyonnais" to "Lyon", "LOSC Lille" to "Lille", "OGC Nice" to "Nice",
        "Stade Rennais FC 1901" to "Rennes", "Stade Rennais FC" to "Rennes",
        "RC Strasbourg Alsace" to "Strasbourg", "FC Nantes" to "Nantes",
        "Toulouse FC" to "Toulouse", "Stade Brestois 29" to "Brest",
        "AJ Auxerre" to "Auxerre", "Angers SCO" to "Angers", "Le Havre AC" to "Le Havre",
        "FC Lorient" to "Lorient", "FC Metz" to "Metz"
    )

    private val COUNTRY_ALIASES = mapOf(
        "United States" to "USA", "Korea, South" to "South Korea", "South Korea" to "South Korea",
        "Türkiye" to "Turkey", "Turkey" to "Turkey",
        "Cote d'Ivoire" to "Ivory Coast", "Côte d'Ivoire" to "Ivory Coast",
        "Congo, DR" to "DR Congo", "DR Congo" to "DR Congo"
    )

    private fun normalizeCountry(c: String?): String {
        if (c.isNullOrBlank()) return ""
        val t = c.trim()
        return COUNTRY_ALIASES[t] ?: t
    }

    private fun normalizeId(s: String?): String {
        if (s.isNullOrBlank()) return ""
        return s.trim().substringBefore('.')
    }

    private fun mapPosition(pos: String?, sub: String?): String {
        val p = (pos ?: "").lowercase()
        val s = (sub ?: "").lowercase()
        return when {
            p.contains("goalkeeper") -> "GK"
            p.contains("defender") -> when {
                s.contains("left") -> "LB"; s.contains("right") -> "RB"; else -> "CB"
            }
            p.contains("midfield") -> when {
                s.contains("defensive") -> "CDM"
                s.contains("attacking") -> "CAM"
                s.contains("left") -> "LM"
                s.contains("right") -> "RM"
                else -> "CM"
            }
            p.contains("attack") || p.contains("forward") -> when {
                s.contains("left") -> "LW"
                s.contains("right") -> "RW"
                s.contains("second") -> "CF"
                else -> "ST"
            }
            else -> "CM"
        }
    }

    private fun ratingFromValue(v: Float): Int {
        if (v <= 0f) return 64
        val r = 58.0 + 9.5 * log10(max(v.toDouble(), 50_000.0) / 50_000.0)
        return r.roundToInt().coerceIn(60, 94)
    }

    private fun openGzAsset(name: String, log: StringBuilder): BufferedReader? {
        val candidates = listOf(
            name, "data/$name", "dataset/$name",
            "assets/$name", "assets/data/$name", "assets/dataset/$name"
        )
        for (c in candidates) {
            val fh = try { Gdx.files.internal(c) } catch (e: Exception) { continue }
            val exists = try { fh.exists() } catch (e: Exception) { false }
            if (exists) {
                log.append("FOUND $c; ")
                return try {
                    BufferedReader(InputStreamReader(GZIPInputStream(fh.read()), Charsets.UTF_8))
                } catch (e: Exception) {
                    log.append("readfail ${e.javaClass.simpleName}; ")
                    null
                }
            }
        }
        return null
    }

    private fun extractFields(line: String, maxCol: Int): Array<String?> {
        val out = Array<String?>(maxCol + 1) { null }
        var i = 0; var col = 0; val n = line.length
        while (i <= n && col <= maxCol) {
            if (i < n && line[i] == '"') {
                i++
                val sb = StringBuilder()
                while (i < n) {
                    if (line[i] == '"') {
                        if (i + 1 < n && line[i + 1] == '"') { sb.append('"'); i += 2 }
                        else { i++; break }
                    } else { sb.append(line[i]); i++ }
                }
                out[col] = sb.toString()
            } else {
                val start = i
                while (i < n && line[i] != ',') i++
                out[col] = line.substring(start, i)
            }
            if (i < n && line[i] == ',') { i++; col++ } else break
        }
        return out
    }

    private fun readHeader(reader: BufferedReader): Map<String, Int> {
        val raw = reader.readLine() ?: return emptyMap()
        val line = raw.removePrefix("\uFEFF")
        val map = HashMap<String, Int>()
        var i = 0; var col = 0; val n = line.length
        while (i <= n) {
            val start = i
            if (i < n && line[i] == '"') {
                i++
                val sb = StringBuilder()
                while (i < n) {
                    if (line[i] == '"') {
                        if (i + 1 < n && line[i + 1] == '"') { sb.append('"'); i += 2 }
                        else { i++; break }
                    } else { sb.append(line[i]); i++ }
                }
                map[sb.toString().trim()] = col
            } else {
                while (i < n && line[i] != ',') i++
                map[line.substring(start, i).trim()] = col
            }
            if (i < n && line[i] == ',') i++ else if (i >= n) break
            col++
        }
        return map
    }

    private fun loadCsvOverrides(): List<Team> {
        val log = StringBuilder()
        try {
            val builtInSnapshot = RAW_TEAMS.trim().lines().map { line ->
                val p = line.split("|")
                Team(p[0], p[1], p[2], p[3], hexToColor(p[4]), hexToColor(p[5]),
                    p[6].toInt(), p[7].toInt(), p[8].toInt(), p[9].toInt())
            }

            val clubReader = openGzAsset("clubs.csv.gz", log)
            if (clubReader == null) {
                datasetStatus = "clubs missing | $log"
                return emptyList()
            }
            val clubs = HashMap<String, Team>()
            clubReader.use { r ->
                val hdr = readHeader(r)
                val idCol = hdr["club_id"] ?: -1
                val nameCol = hdr["name"] ?: -1
                val compCol = hdr["domestic_competition_id"] ?: -1
                val maxCol = maxOf(idCol, nameCol, compCol)
                if (idCol >= 0 && nameCol >= 0 && compCol >= 0) {
                    r.forEachLine { line ->
                        if (line.isBlank()) return@forEachLine
                        val f = extractFields(line, maxCol)
                        val cid = normalizeId(f[idCol])
                        val leagueName = TM_LEAGUES[(f[compCol] ?: "").trim()] ?: return@forEachLine
                        val tmName = (f[nameCol] ?: "").trim()
                        val mapped = TM_ALIASES[tmName] ?: tmName
                        val matched = builtInSnapshot.firstOrNull {
                            it.league == leagueName && (it.name.equals(mapped, true) || it.name.equals(tmName, true))
                        } ?: builtInSnapshot.firstOrNull {
                            it.name.equals(mapped, true) || it.name.equals(tmName, true)
                        }
                        if (matched != null && cid.isNotEmpty()) {
                            clubs[cid] = matched.copy(players = mutableListOf())
                        }
                    }
                }
            }
            log.append("clubs=${clubs.size}; ")
            if (clubs.isEmpty()) {
                datasetStatus = "no clubs matched | $log"
                return emptyList()
            }

            val playerReader = openGzAsset("players.csv.gz", log)
            if (playerReader == null) {
                datasetStatus = "players missing | $log"
                return emptyList()
            }

            val clubPlayers = HashMap<String, MutableList<Pair<Float, Player>>>()
            val nationPlayers = HashMap<String, MutableList<Pair<Float, Player>>>()
            var totalPlayers = 0

            playerReader.use { r ->
                val hdr = readHeader(r)
                val clubCol = hdr["current_club_id"] ?: -1
                val nameCol = hdr["name"] ?: -1
                val posCol = hdr["position"] ?: -1
                val subCol = hdr["sub_position"] ?: -1
                val citCol = hdr["country_of_citizenship"] ?: -1
                val valCol = hdr["market_value_in_eur"] ?: -1
                val maxCol = maxOf(clubCol, nameCol, posCol, subCol, citCol, valCol)
                if (nameCol >= 0) {
                    r.forEachLine { line ->
                        if (line.isBlank()) return@forEachLine
                        val f = extractFields(line, maxCol)
                        val nm = (f[nameCol] ?: "").trim()
                        if (nm.isEmpty()) return@forEachLine
                        totalPlayers++
                        val pos = mapPosition(f[posCol], f[subCol])
                        val value = f[valCol]?.toFloatOrNull() ?: 0f
                        val rating = ratingFromValue(value)
                        val player = Player(nm, pos, rating, 0)

                        val clubId = normalizeId(f[clubCol])
                        if (clubId.isNotEmpty() && clubs.containsKey(clubId)) {
                            clubPlayers.getOrPut(clubId) { mutableListOf() }.add(value to player)
                        }
                        val country = normalizeCountry(f[citCol])
                        if (country.isNotEmpty()) {
                            nationPlayers.getOrPut(country) { mutableListOf() }.add(value to player)
                        }
                    }
                }
            }
            log.append("players=$totalPlayers; ")

            fun pickBalanced(list: List<Pair<Float, Player>>, limit: Int): List<Player> {
                val sorted = list.sortedByDescending { it.first }
                val gks = sorted.filter { it.second.position == "GK" }.take(3).map { it.second }
                val outfield = sorted.filter { it.second.position != "GK" }.map { it.second }
                val result = mutableListOf<Player>()
                result.addAll(gks)
                for (p in outfield) { if (result.size >= limit) break; result.add(p) }
                for ((_, p) in sorted) {
                    if (result.size >= limit) break
                    if (result.none { it.name == p.name }) result.add(p)
                }
                return result.take(limit)
            }

            val result = mutableListOf<Team>()
            for ((clubId, team) in clubs) {
                val list = clubPlayers[clubId] ?: continue
                if (list.size < 11) continue
                val picked = pickBalanced(list, 24)
                val numbered = picked.mapIndexed { idx, p -> Player(p.name, p.position, p.rating, idx + 1, p.form, p.age) }.toMutableList()
                result.add(team.copy(players = numbered))
            }
            for (nat in builtInSnapshot.filter { it.league == "National" }) {
                val list = nationPlayers[nat.country] ?: continue
                if (list.size < 11) continue
                val picked = pickBalanced(list, 23)
                val numbered = picked.mapIndexed { idx, p -> Player(p.name, p.position, p.rating, idx + 1, p.form, p.age) }.toMutableList()
                result.add(nat.copy(players = numbered))
            }
            datasetStatus = "OK teams=${result.size} players=$totalPlayers | $log"
            return result
        } catch (e: Exception) {
            datasetStatus = "EX ${e.javaClass.simpleName}: ${e.message?.take(80)} | $log"
            return emptyList()
        }
    }

    private fun loadJsonTeams(): List<Team> {
        return try {
            val file = Gdx.files.internal("data/teams.json")
            if (!file.exists()) return emptyList()
            val root = JsonReader().parse(file)
            if (!root.isArray) return emptyList()
            val out = mutableListOf<Team>()
            for (tv in root) {
                val name = if (tv.has("name")) tv.getString("name") else continue
                val short = if (tv.has("short")) tv.getString("short") else name.take(3).uppercase()
                val league = if (tv.has("league")) tv.getString("league") else "Custom"
                val country = if (tv.has("country")) tv.getString("country") else "Unknown"
                val primary = hexToColor(if (tv.has("primary")) tv.getString("primary") else "#FFFFFF")
                val secondary = hexToColor(if (tv.has("secondary")) tv.getString("secondary") else "#000000")
                val overall = if (tv.has("overall")) tv.getInt("overall") else 75
                val attack = if (tv.has("attack")) tv.getInt("attack") else overall
                val midfield = if (tv.has("midfield")) tv.getInt("midfield") else overall
                val defense = if (tv.has("defense")) tv.getInt("defense") else overall
                val parsedPlayers = mutableListOf<Player>()
                val pv = tv.get("players")
                if (pv != null && pv.isArray) {
                    var autoNumber = 1
                    for (p in pv) {
                        if (!p.has("name")) continue
                        val pname = p.getString("name")
                        val pos = if (p.has("position")) p.getString("position") else "CM"
                        val rating = if (p.has("rating")) p.getInt("rating") else overall
                        val number = if (p.has("number")) p.getInt("number") else autoNumber
                        val form = if (p.has("form")) p.getInt("form") else 0
                        val age = if (p.has("age")) p.getInt("age") else 25
                        parsedPlayers.add(Player(pname, pos, rating, number, form, age))
                        autoNumber++
                    }
                }
                val team = Team(league, country, name, short, primary, secondary, overall, attack, midfield, defense)
                team.players = if (parsedPlayers.isNotEmpty()) parsedPlayers.toMutableList() else generateSquad(team)
                out.add(team)
            }
            out
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun teamsInLeague(league: String): List<Team> = rawTeams.filter { it.league == league }
    fun allTeams(): List<Team> = rawTeams
    fun teamByShort(short: String): Team? = rawTeams.firstOrNull { it.short.equals(short, true) }
    fun leagueTeams(leagueName: String, count: Int = Int.MAX_VALUE): List<Team> =
        teamsInLeague(leagueName).sortedByDescending { it.overall }.take(count)

    private val namePools = mapOf(
        "England" to listOf("Smith", "Walker", "Price", "Bennett", "Hayes", "Cole", "Wright", "Hall"),
        "Spain" to listOf("Garcia", "Lopez", "Sanchez", "Torres", "Ruiz", "Navarro", "Vidal", "Serrano"),
        "Germany" to listOf("Müller", "Schmidt", "Weber", "Fischer", "Wagner", "Becker", "Hoffmann", "Koch"),
        "Italy" to listOf("Rossi", "Russo", "Ferrari", "Esposito", "Bianchi", "Romano", "Colombo", "Ricci"),
        "France" to listOf("Dubois", "Leroy", "Moreau", "Simon", "Laurent", "Lefebvre", "Mercier", "Blanc"),
        "Brazil" to listOf("Silva", "Santos", "Oliveira", "Souza", "Costa", "Pereira", "Almeida", "Lima"),
        "Argentina" to listOf("Gonzalez", "Rodriguez", "Fernandez", "Lopez", "Diaz", "Perez", "Alvarez", "Romero"),
        "Portugal" to listOf("Silva", "Santos", "Ferreira", "Pereira", "Costa", "Ribeiro", "Carvalho", "Almeida"),
        "Netherlands" to listOf("de Jong", "van Dijk", "Bakker", "Visser", "Smit", "Meijer", "de Boer", "Mulder"),
        "Uganda" to listOf("Okello", "Ssekabira", "Mukasa", "Kizito", "Sserwadda", "Byaruhanga", "Wasswa", "Kyambadde"),
        "Nigeria" to listOf("Okafor", "Adeyemi", "Okonkwo", "Balogun", "Eze", "Nwosu", "Chukwu", "Obi"),
        "Senegal" to listOf("Diallo", "Sarr", "Ndiaye", "Gueye", "Cisse", "Faye", "Ndoye", "Seck"),
        "Egypt" to listOf("Hassan", "Ibrahim", "Mahmoud", "Ali", "Said", "Mostafa", "Fathy", "Gomaa"),
        "Morocco" to listOf("Benali", "El Amrani", "Hakimi", "Ziyech", "Benzia", "Ait Taleb", "Said", "Idrissi"),
        "Cameroon" to listOf("Etoo", "Mbia", "Nkoulou", "Onana", "Aboubakar", "Choupo", "Fai", "Ngadeu"),
        "Ghana" to listOf("Asamoah", "Mensah", "Kouassi", "Ayew", "Boateng", "Wakaso", "Agyemang", "Sarpong"),
        "Ivory Coast" to listOf("Kone", "Toure", "Bamba", "Gervinho", "Zaha", "Serey", "Gradel", "Kessie"),
        "Belgium" to listOf("Peeters", "Janssens", "Maes", "Jacobs", "Mertens", "Willems", "Claes", "Goossens"),
        "Croatia" to listOf("Horvat", "Kovac", "Babic", "Maric", "Novak", "Juric", "Knezevic", "Vukovic"),
        "Uruguay" to listOf("Rodriguez", "Gonzalez", "Martinez", "Pereira", "Fernandez", "Silva", "Castro", "Suarez"),
        "Colombia" to listOf("Rodriguez", "Gomez", "Martinez", "Garcia", "Lopez", "Diaz", "Munoz", "Rojas"),
        "Mexico" to listOf("Hernandez", "Garcia", "Martinez", "Lopez", "Gonzalez", "Perez", "Sanchez", "Ramirez"),
        "USA" to listOf("Smith", "Johnson", "Williams", "Brown", "Jones", "Miller", "Davis", "Wilson"),
        "Japan" to listOf("Tanaka", "Sato", "Suzuki", "Takahashi", "Watanabe", "Ito", "Yamamoto", "Nakamura"),
        "South Korea" to listOf("Kim", "Lee", "Park", "Choi", "Jung", "Kang", "Cho", "Yoon"),
        "Denmark" to listOf("Nielsen", "Jensen", "Hansen", "Pedersen", "Andersen", "Christensen", "Larsen", "Sorensen"),
        "Switzerland" to listOf("Muller", "Meier", "Schmid", "Keller", "Weber", "Huber", "Schneider", "Meyer"),
        "Poland" to listOf("Nowak", "Kowalski", "Wisniewski", "Wojcik", "Kowalczyk", "Kaminski", "Lewandowski", "Zielinski"),
        "Turkey" to listOf("Yilmaz", "Kaya", "Demir", "Celik", "Sahin", "Ozturk", "Aydin", "Arslan"),
        "Australia" to listOf("Smith", "Jones", "Williams", "Brown", "Wilson", "Taylor", "Anderson", "Thomas"),
        "Saudi Arabia" to listOf("Al-Shehri", "Al-Harbi", "Al-Qahtani", "Al-Dossari", "Al-Ghamdi", "Al-Zahrani", "Al-Otaibi", "Al-Mutairi"),
        "Qatar" to listOf("Al-Hajri", "Al-Kuwari", "Al-Thani", "Al-Mohannadi", "Al-Ansari", "Al-Emadi", "Al-Sulaiti", "Al-Marri"),
        "Tunisia" to listOf("Ben Youssef", "Msakni", "Khazri", "Sassi", "Bronn", "Talbi", "Laidouni", "Dahmen"),
        "Algeria" to listOf("Mahrez", "Bennacer", "Bounedjah", "Feghouli", "Slimani", "Atal", "Mandi", "Belaid"),
        "Mali" to listOf("Keita", "Traore", "Doucoure", "Haidara", "Sissoko", "Coulibaly", "Diarra", "Samake"),
        "South Africa" to listOf("Dlamini", "Nkosi", "Mokoena", "Zwane", "Foster", "Mbeki", "Mabena", "Tau"),
        "DR Congo" to listOf("Bakambu", "Mbemba", "Mukiele", "Wissa", "Kabasele", "Masuaku", "Bolasie", "Moutinho"),
        "Burkina Faso" to listOf("Traore", "Kabore", "Tapsoba", "Sangare", "Ouattara", "Bance", "Dabo", "Yago"),
        "Guinea" to listOf("Keita", "Diallo", "Sow", "Camara", "Sylla", "Conte", "Cisse", "Barry"),
        "Zambia" to listOf("Mweene", "Sunzu", "Musonda", "Daka", "Mwepu", "Sakala", "Kangwa", "Chama")
    )

    private val genericSurnames = listOf(
        "Mensah", "Okafor", "Silva", "Costa", "Fernandez", "Novak", "Petrov", "Hassan",
        "Ali", "Kim", "Park", "Tanaka", "Sato", "Diallo", "Traore", "Smith", "Jones",
        "Garcia", "Lopez", "Muller", "Rossi", "Dubois", "Bakker", "Yilmaz", "Kaya",
        "Jensen", "Horvat", "Sousa", "Ndlovu", "Mokoena", "Kiprop", "Mwangi", "Okello",
        "Adeyemi", "Benali", "Mahmoud", "Mensah", "Jallow", "Ceesay", "Kone", "Sow"
    )

    private val firstNames = listOf(
        "Marco", "Andrea", "Luca", "Diego", "Carlos", "Joao", "Pierre", "Thomas", "James", "Ryan",
        "Ollie", "Karim", "Yussuf", "Rafael", "Sergio", "Bruno", "Kevin", "Leon", "Nico", "Alex",
        "Mohamed", "Sadio", "Victor", "Sami", "Hakim", "Andre", "Jordan", "Mateo"
    )

    private val squadPositions = listOf(
        "GK", "GK", "GK",
        "RB", "LB", "CB", "CB", "CB", "CB", "RB", "LB",
        "CDM", "CM", "CM", "CM", "CAM", "LM", "RM",
        "LW", "RW", "ST", "ST", "CF"
    )

    private fun generateSquad(team: Team): MutableList<Player> {
        val rnd = Random(team.short.hashCode())
        val pool = namePools[team.country] ?: genericSurnames
        return squadPositions.mapIndexed { i, pos ->
            val nm = "${firstNames[rnd.nextInt(firstNames.size)]} ${pool[rnd.nextInt(pool.size)]}"
            val rating = (team.overall + rnd.nextInt(-5, 6)).coerceIn(55, 95)
            val age = 18 + rnd.nextInt(19)
            Player(nm, pos, rating, i + 1, 0, age)
        }.toMutableList()
    }

    private val RAW_FORMATIONS = """
4-4-2|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.45,.85,LM;.45,.6,CM;.45,.4,CM;.45,.15,RM;.75,.62,ST;.75,.38,ST
4-4-2 Diamond|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.45,.5,CDM;.45,.72,CM;.45,.28,CM;.62,.5,CAM;.78,.62,ST;.78,.38,ST
4-3-3|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.45,.7,CM;.45,.5,CDM;.45,.3,CM;.78,.85,LW;.78,.5,ST;.78,.15,RW
4-3-3 Attack|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.45,.7,CM;.45,.5,CM;.45,.3,CM;.82,.85,LW;.82,.5,ST;.82,.15,RW
4-2-3-1|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.42,.65,CDM;.42,.35,CDM;.65,.85,LW;.65,.5,CAM;.65,.15,RW;.85,.5,ST
4-1-4-1|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.38,.5,CDM;.55,.85,LM;.55,.6,CM;.55,.4,CM;.55,.15,RM;.82,.5,ST
4-3-2-1|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.45,.7,CM;.45,.5,CDM;.45,.3,CM;.68,.65,CAM;.68,.35,CAM;.88,.5,ST
3-5-2|.05,.5,GK;.22,.75,CB;.22,.5,CB;.22,.25,CB;.45,.88,LM;.45,.65,CM;.45,.5,CDM;.45,.35,CM;.45,.12,RM;.78,.62,ST;.78,.38,ST
3-4-3|.05,.5,GK;.22,.78,CB;.22,.5,CB;.22,.22,CB;.42,.85,LM;.42,.6,CM;.42,.4,CM;.42,.15,RM;.78,.85,LW;.78,.5,ST;.78,.15,RW
3-4-2-1|.05,.5,GK;.22,.78,CB;.22,.5,CB;.22,.22,CB;.42,.85,LM;.42,.62,CM;.42,.38,CM;.42,.15,RM;.68,.62,CAM;.68,.38,CAM;.88,.5,ST
5-3-2|.05,.5,GK;.22,.88,LWB;.22,.7,CB;.22,.5,CB;.22,.3,CB;.22,.12,RWB;.48,.7,CM;.48,.5,CM;.48,.3,CM;.78,.62,ST;.78,.38,ST
4-5-1|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.45,.88,LM;.45,.7,CM;.45,.5,CDM;.45,.3,CM;.45,.12,RM;.85,.5,ST
4-1-2-1-2|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.4,.5,CDM;.55,.75,CM;.55,.25,CM;.68,.5,CAM;.85,.62,ST;.85,.38,ST
4-2-2-2|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.42,.6,CDM;.42,.4,CDM;.65,.85,LW;.65,.15,RW;.85,.62,ST;.85,.38,ST
4-2-4|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.42,.6,CDM;.42,.4,CDM;.78,.85,LW;.78,.62,ST;.78,.38,ST;.78,.15,RW
3-6-1|.05,.5,GK;.22,.78,CB;.22,.5,CB;.22,.22,CB;.42,.88,LM;.42,.68,CM;.42,.55,CM;.42,.45,CM;.42,.32,CM;.42,.12,RM;.82,.5,ST
""".trimIndent()

    val formations: List<Formation> by lazy {
        RAW_FORMATIONS.lines().filter { it.isNotBlank() }.map { line ->
            val parts = line.split("|")
            val name = parts[0]
            val posList = parts[1].split(";").map { p ->
                val bits = p.split(",")
                FormPos(bits[0].toFloat(), bits[1].toFloat(), bits[2])
            }
            Formation(name, posList)
        }
    }

    fun formationByName(name: String): Formation =
        formations.firstOrNull { it.name == name } ?: formations.first()

    fun generateLeague(name: String, teams: List<Team>, playerTeamIdx: Int): LeagueState {
        val n = teams.size
        val standings = teams.mapIndexed { i, t -> StandingsRow(i, t) }.toMutableList()
        val fixtures = mutableListOf<List<Pair<Int, Int>>>()
        val idx = (0 until n).toMutableList()
        for (round in 0 until n - 1) {
            val roundFixtures = mutableListOf<Pair<Int, Int>>()
            for (i in 0 until n / 2) {
                val a = idx[i]; val b = idx[n - 1 - i]
                if (round % 2 == 0) roundFixtures.add(a to b) else roundFixtures.add(b to a)
            }
            fixtures.add(roundFixtures)
            val last = idx.removeAt(n - 1)
            idx.add(1, last)
        }
        return LeagueState(name, teams, standings, fixtures, 0, playerTeamIdx)
    }

    fun generateDoubleLeague(name: String, teams: List<Team>, playerTeamIdx: Int): LeagueState {
        val single = generateLeague(name, teams, playerTeamIdx)
        val doubleFixtures = mutableListOf<List<Pair<Int, Int>>>()
        doubleFixtures.addAll(single.fixtures)
        for (round in single.fixtures) {
            doubleFixtures.add(round.map { (a, b) -> b to a })
        }
        return LeagueState(name, teams, single.standings, doubleFixtures, 0, playerTeamIdx)
    }

    fun createMasterWorld(userTeam: Team): MasterLeagueState? {
        val leagueNames = leagues.filter { it != "National" }
        if (leagueNames.isEmpty()) return null

        val allLeagues = LinkedHashMap<String, LeagueState>()
        val allResults = LinkedHashMap<String, MutableList<List<MatchResult>>>()

        for (leagueName in leagueNames) {
            val teams = teamsInLeague(leagueName).sortedByDescending { it.overall }
            if (teams.size < 2) continue
            val playerIdx = if (leagueName == userTeam.league) {
                val found = teams.indexOfFirst { it.short.equals(userTeam.short, true) }
                if (found >= 0) found else 0
            } else -1
            allLeagues[leagueName] = generateDoubleLeague(leagueName, teams, playerIdx)
            allResults[leagueName] = mutableListOf()
        }

        val userLeagueState = allLeagues[userTeam.league] ?: return null
        val leagueTeam = if (userLeagueState.playerTeamIdx >= 0)
            userLeagueState.teams[userLeagueState.playerTeamIdx] else userTeam

        return MasterLeagueState(
            league = userLeagueState,
            budget = 50_000_000,
            playerTeam = leagueTeam,
            allLeagues = allLeagues,
            allResults = allResults
        )
    }

    fun reload() {
        datasetStatus = "not loaded"
    }
}

private object SquadStore {
    val squads = WeakHashMap<UdlGame, MutableList<Int>?>()
}

var UdlGame.playerSquad: MutableList<Int>?
    get() = SquadStore.squads[this]
    set(value) { SquadStore.squads[this] = value }

private object WorldStore {
    val worlds = WeakHashMap<UdlGame, MasterLeagueState>()
}

var UdlGame.masterWorld: MasterLeagueState?
    get() = WorldStore.worlds[this]
    set(value) { WorldStore.worlds[this] = value }

object SquadExtras {
    private const val STARTER_COUNT = 11
    private val defence = setOf("CB", "RB", "LB", "LWB", "RWB")
    private val midfield = setOf("CDM", "CM", "CAM", "LM", "RM")
    private val attack = setOf("LW", "RW", "ST", "CF")

    fun starters(team: Team, playerSquad: MutableList<Int>?): List<Player> {
        val all = team.players
        if (playerSquad != null && playerSquad.isNotEmpty()) {
            val byNumber = all.associateBy { it.number }
            val picked = playerSquad.mapNotNull { byNumber[it] }.distinctBy { it.number }
            if (picked.size >= STARTER_COUNT) return picked.take(STARTER_COUNT)
            val remaining = all.filter { p -> picked.none { it.number == p.number } }
            return (picked + remaining).take(STARTER_COUNT)
        }
        val gks = all.filter { it.position == "GK" }.sortedByDescending { it.rating }
        val defs = all.filter { it.position in defence }.sortedByDescending { it.rating }
        val mids = all.filter { it.position in midfield }.sortedByDescending { it.rating }
        val fwds = all.filter { it.position in attack }.sortedByDescending { it.rating }
        val picked = mutableListOf<Player>()
        picked.addAll(gks.take(1)); picked.addAll(defs.take(4))
        picked.addAll(mids.take(4)); picked.addAll(fwds.take(2))
        if (picked.size < STARTER_COUNT) {
            val rest = all.filter { p -> picked.none { it.number == p.number } }.sortedByDescending { it.rating }
            picked.addAll(rest.take(STARTER_COUNT - picked.size))
        }
        return picked.take(STARTER_COUNT)
    }

    fun bench(team: Team, playerSquad: MutableList<Int>?): List<Player> {
        val starterNumbers = starters(team, playerSquad).map { it.number }.toSet()
        return team.players.filter { it.number !in starterNumbers }
    }
}

object Forms {
    fun stars(teamShort: String, playerNumber: Int): Int {
        val h = teamShort.hashCode() * 31 + playerNumber * 17
        return 2 + (h and 0x7fffffff) % 4
    }
}

enum class Difficulty(val label: String, val aiSpeedMul: Float, val aiKickMul: Float) {
    VERY_EASY("Very Easy", 0.6f, 0.7f),
    EASY("Easy", 0.75f, 0.85f),
    NORMAL("Normal", 1.0f, 1.0f),
    PROFESSIONAL("Professional", 1.2f, 1.15f),
    LEGEND("Legend", 1.4f, 1.3f)
}

enum class CameraAngle(val label: String) {
    TV("TV"),
    SIDE("Sideline"),
    GOAL_TO_GOAL("Goal to Goal"),
    BALL("Ball")
}

data class GameSettings(
    var difficulty: Difficulty = Difficulty.NORMAL,
    var matchSeconds: Int = 90,
    var camera: CameraAngle = CameraAngle.TV,
    var cameraDistance: Int = 50,
    var autoSubs: Boolean = false,
    var aiSubsEnabled: Boolean = true,
    var ballColor: Color = Color.WHITE,
    var soundOn: Boolean = true
) {
    fun save() {
        val snappedDist = ((cameraDistance / 5f).roundToInt() * 5).coerceIn(10, 100)
        cameraDistance = snappedDist

        val p = Gdx.app.getPreferences("udl")
        p.putString("difficulty", difficulty.name)
        p.putInteger("matchSeconds", matchSeconds)
        p.putString("camera", camera.name)
        p.putInteger("cameraDistance", snappedDist)
        p.putBoolean("autoSubs", autoSubs)
        p.putBoolean("aiSubsEnabled", aiSubsEnabled)
        p.putString("ballColor", ballColor.toString())
        p.putBoolean("soundOn", soundOn)
        p.flush()
    }

    companion object {
        fun load(): GameSettings {
            val p = Gdx.app.getPreferences("udl")
            val s = GameSettings()
            s.difficulty = try {
                Difficulty.valueOf(p.getString("difficulty", "NORMAL"))
            } catch (_: Exception) {
                Difficulty.NORMAL
            }
            s.matchSeconds = p.getInteger("matchSeconds", 90)
            s.camera = try {
                CameraAngle.valueOf(p.getString("camera", "TV"))
            } catch (_: Exception) {
                CameraAngle.TV
            }
            val rawDist = p.getInteger("cameraDistance", 50)
            s.cameraDistance = ((rawDist / 5f).roundToInt() * 5).coerceIn(10, 100)
            s.autoSubs = p.getBoolean("autoSubs", false)
            s.aiSubsEnabled = p.getBoolean("aiSubsEnabled", true)
            s.ballColor = try {
                Color.valueOf(p.getString("ballColor", "ffffffff"))
            } catch (_: Exception) {
                Color.WHITE
            }
            s.soundOn = p.getBoolean("soundOn", true)
            return s
        }
    }
}
