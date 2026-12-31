package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.utils.JsonReader
import com.badlogic.gdx.utils.JsonValue
import com.badlogic.gdx.utils.JsonWriter
import java.io.File
import java.io.StringWriter
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random

enum class CalendarNegKind { BUY_PLAYER, SELL_PLAYER, LOAN_IN, FREE_AGENT }
enum class CalendarNegStatus { PENDING, ACCEPTED, REJECTED, COUNTERED }

data class PendingNegotiation(
    val id: String,
    val kind: CalendarNegKind,
    val playerName: String,
    val playerPosition: String,
    val playerRating: Int,
    val playerAge: Int,
    val playerNumber: Int,
    val fromClub: String,
    val toClub: String,
    val fee: Long,
    val weeklyWage: Long,
    val useClubBudget: Boolean,
    val createdDay: Int,
    var daysRemaining: Int,
    var status: CalendarNegStatus = CalendarNegStatus.PENDING,
    var resolutionNote: String = ""
)

data class LeagueFixtureBetItem(
    val leagueName: String,
    val round: Int,
    val matchKey: String,
    val homeTeam: Team,
    val awayTeam: Team,
    val homeOdds: Double,
    val drawOdds: Double,
    val awayOdds: Double
)

data class CalendarRuntimeState(
    var absoluteDay: Int = 1,
    var matchdayInterval: Int = 7,
    var lastMatchdayWeek: Int = -1,
    var lastPlayedFixtureRound: Int = -1,
    val negotiations: MutableList<PendingNegotiation> = mutableListOf(),
    val recentOutcomes: MutableList<String> = mutableListOf()
)

object MasterLeagueCalendarOps {
    private val states = WeakHashMap<MasterLeagueState, CalendarRuntimeState>()
    private var seq = 1L

    private val dateFmt = DateTimeFormatter.ofPattern("EEE, d MMM yyyy")
    private val timeSlots = listOf(
        LocalTime.of(14, 30),
        LocalTime.of(17, 0),
        LocalTime.of(19, 30),
        LocalTime.of(22, 0)
    )

    fun seasonStartDate(seasonNumber: Int): LocalDate {
        val year = 2026 + max(0, seasonNumber - 1)
        // Saturday mid-August season opener
        var d = LocalDate.of(year, 8, 15)
        while (d.dayOfWeek.value != 6) d = d.plusDays(1)
        return d
    }

    fun currentDate(ml: MasterLeagueState): LocalDate {
        val st = stateFor(ml)
        val dayOffset = max(0, st.absoluteDay - 1).toLong()
        return seasonStartDate(ml.seasonNumber).plusDays(dayOffset)
    }

    fun fixtureKickoffTime(ml: MasterLeagueState, round: Int, homeName: String, awayName: String): LocalTime {
        val hash = abs((round * 31 + homeName.hashCode() * 7 + awayName.hashCode()))
        return timeSlots[hash % timeSlots.size]
    }

    fun fixtureDateTimeLabel(ml: MasterLeagueState): String {
        val fix = ml.userFixture() ?: return "No fixture scheduled"
        val st = stateFor(ml)
        val round = ml.currentWeek
        val daysUntilMatchday = ((st.matchdayInterval - ((st.absoluteDay - 1) % st.matchdayInterval)) % st.matchdayInterval)
        val matchDate = currentDate(ml).plusDays(daysUntilMatchday.toLong())
        val home = ml.playerTeam.name
        val away = fix.opponent?.name ?: "OPP"
        val time = fixtureKickoffTime(ml, round, home, away)
        return "${matchDate.format(dateFmt)} · ${time} EAT"
    }

    fun stateFor(ml: MasterLeagueState): CalendarRuntimeState =
        states.getOrPut(ml) {
            CalendarRuntimeState(
                absoluteDay = max(1, ml.currentWeek * 7 + 1),
                lastMatchdayWeek = ml.currentWeek - 1,
                lastPlayedFixtureRound = ml.currentWeek - 1
            )
        }

    /**
     * True ONLY when there is an unplayed fixture for the current week AND
     * we are on the matchday slot (day 7 of the cycle, or after stepping to matchday).
     */
    fun isMatchday(ml: MasterLeagueState): Boolean {
        val st = stateFor(ml)
        if (ml.userFixture() == null) return false
        if (st.lastPlayedFixtureRound >= ml.currentWeek) return false
        val dayInCycle = ((st.absoluteDay - 1) % st.matchdayInterval) + 1
        return dayInCycle == st.matchdayInterval
    }

    fun actionButtonLabel(ml: MasterLeagueState): String =
        if (isMatchday(ml)) "PLAY MATCH" else "NEXT DAY"

    fun calendarLabel(ml: MasterLeagueState): String {
        val st = stateFor(ml)
        val dateStr = currentDate(ml).format(dateFmt)
        val tag = if (isMatchday(ml)) "MATCHDAY" else "W${ml.currentWeek + 1}"
        return "$dateStr · $tag"
    }

    fun queueNegotiation(
        ml: MasterLeagueState,
        kind: CalendarNegKind,
        player: Player,
        fromClub: String,
        toClub: String,
        fee: Long,
        weeklyWage: Long,
        useClubBudget: Boolean = true,
        negotiationDays: Int = 2
    ): PendingNegotiation {
        val st = stateFor(ml)
        val item = PendingNegotiation(
            id = "NEG-${seq++}",
            kind = kind,
            playerName = player.name,
            playerPosition = player.position,
            playerRating = player.rating,
            playerAge = player.age,
            playerNumber = player.number,
            fromClub = fromClub,
            toClub = toClub,
            fee = max(0L, fee),
            weeklyWage = max(0L, weeklyWage),
            useClubBudget = useClubBudget,
            createdDay = st.absoluteDay,
            daysRemaining = negotiationDays.coerceIn(1, 5)
        )
        st.negotiations.add(item)
        save(ml)
        return item
    }

    /**
     * Advances 1 real calendar day. If a fixture was already marked played for the
     * current week and we wrap past the matchday cycle, advances ml.currentWeek once.
     */
    fun advanceDay(ml: MasterLeagueState, rng: Random = Random.Default): List<PendingNegotiation> {
        val st = stateFor(ml)
        st.absoluteDay += 1

        val dayInCycle = ((st.absoluteDay - 1) % st.matchdayInterval) + 1
        if (dayInCycle == 1 && st.lastPlayedFixtureRound >= ml.currentWeek) {
            ml.currentWeek += 1
        }

        val resolvedNow = mutableListOf<PendingNegotiation>()
        for (neg in st.negotiations) {
            if (neg.status != CalendarNegStatus.PENDING) continue
            neg.daysRemaining -= 1
            if (neg.daysRemaining <= 0) {
                resolveNegotiation(ml, neg, rng)
                resolvedNow.add(neg)
            }
        }

        val pending = st.negotiations.filter { it.status == CalendarNegStatus.PENDING }
        val done = st.negotiations.filter { it.status != CalendarNegStatus.PENDING }.takeLast(15)
        st.negotiations.clear()
        st.negotiations.addAll(pending)
        st.negotiations.addAll(done)

        save(ml)
        return resolvedNow
    }

    private fun resolveNegotiation(
        ml: MasterLeagueState,
        neg: PendingNegotiation,
        rng: Random
    ) {
        val boardSt = ManagerBoardOps.stateFor(ml)
        val playerClub = ml.playerTeam

        when (neg.kind) {
            CalendarNegKind.BUY_PLAYER, CalendarNegKind.LOAN_IN, CalendarNegKind.FREE_AGENT -> {
                val sellerTeam = ml.allLeagues.values.asSequence()
                    .flatMap { it.teams.asSequence() }
                    .firstOrNull { it.name == neg.fromClub }

                val candidate: Player? = when (neg.kind) {
                    CalendarNegKind.FREE_AGENT -> ml.freeAgents.firstOrNull { it.name == neg.playerName }
                    else -> sellerTeam?.players?.firstOrNull { it.name == neg.playerName }
                }

                if (candidate == null) {
                    neg.status = CalendarNegStatus.REJECTED
                    neg.resolutionNote = "${neg.playerName} no longer available"
                    recordOutcome(ml, "transfer", "Negotiation Failed", neg.resolutionNote)
                    return
                }

                val ovrGap = candidate.effectiveRating - playerClub.overall
                val acceptChance = when (neg.kind) {
                    CalendarNegKind.FREE_AGENT -> 0.88f
                    CalendarNegKind.LOAN_IN -> (0.76f - ovrGap * 0.02f).coerceIn(0.25f, 0.92f)
                    else -> (0.70f - ovrGap * 0.025f).coerceIn(0.18f, 0.90f)
                }

                if (rng.nextFloat() > acceptChance) {
                    neg.status = CalendarNegStatus.REJECTED
                    neg.resolutionNote = "${neg.fromClub} rejected offer for ${neg.playerName}"
                    recordOutcome(ml, "transfer", "Offer Rejected", neg.resolutionNote)
                    return
                }

                val cost = if (neg.kind == CalendarNegKind.FREE_AGENT) 0L else neg.fee
                if (neg.useClubBudget) {
                    if (ml.budget.toLong() < cost) {
                        neg.status = CalendarNegStatus.REJECTED
                        neg.resolutionNote = "Insufficient club budget for ${neg.playerName}"
                        recordOutcome(ml, "transfer", "Deal Collapsed", neg.resolutionNote)
                        return
                    }
                    ml.budget = (ml.budget.toLong() - cost).coerceAtLeast(0L).toInt()
                } else {
                    if (boardSt.managerWallet < cost) {
                        neg.status = CalendarNegStatus.REJECTED
                        neg.resolutionNote = "Insufficient wallet for ${neg.playerName}"
                        recordOutcome(ml, "transfer", "Deal Collapsed", neg.resolutionNote)
                        return
                    }
                    boardSt.managerWallet -= cost
                }

                when (neg.kind) {
                    CalendarNegKind.FREE_AGENT -> ml.freeAgents.removeAll { it.name == candidate.name }
                    else -> sellerTeam?.players?.removeAll { it.name == candidate.name }
                }
                if (playerClub.players.none { it.name == candidate.name }) {
                    playerClub.players.add(candidate)
                }
                ml.contractYears[candidate.name] = if (neg.kind == CalendarNegKind.LOAN_IN) 1 else 3
                ml.transferLog.add(
                    TransferRecord(
                        season = ml.seasonNumber,
                        week = ml.currentWeek,
                        playerName = candidate.name,
                        fromTeam = neg.fromClub,
                        toTeam = playerClub.name,
                        fee = cost.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    )
                )

                neg.status = CalendarNegStatus.ACCEPTED
                neg.resolutionNote = "${candidate.name} signed for $${"%,d".format(cost)}"
                recordOutcome(ml, "transfer", "Deal Completed", neg.resolutionNote)
            }

            CalendarNegKind.SELL_PLAYER -> {
                val targetPlayer = playerClub.players.firstOrNull { it.name == neg.playerName }
                val buyerTeam = ml.allLeagues.values.asSequence()
                    .flatMap { it.teams.asSequence() }
                    .firstOrNull { it.name == neg.toClub }

                if (targetPlayer == null || buyerTeam == null) {
                    neg.status = CalendarNegStatus.REJECTED
                    neg.resolutionNote = "Sale of ${neg.playerName} cancelled"
                    recordOutcome(ml, "transfer", "Sale Cancelled", neg.resolutionNote)
                    return
                }

                if (rng.nextFloat() > 0.78f) {
                    neg.status = CalendarNegStatus.REJECTED
                    neg.resolutionNote = "${neg.toClub} walked away from ${neg.playerName}"
                    recordOutcome(ml, "transfer", "Sale Failed", neg.resolutionNote)
                    return
                }

                playerClub.players.removeAll { it.name == targetPlayer.name }
                if (buyerTeam.players.none { it.name == targetPlayer.name }) {
                    buyerTeam.players.add(targetPlayer)
                }
                ml.budget = (ml.budget.toLong() + neg.fee).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                ml.transferLog.add(
                    TransferRecord(
                        season = ml.seasonNumber,
                        week = ml.currentWeek,
                        playerName = targetPlayer.name,
                        fromTeam = playerClub.name,
                        toTeam = buyerTeam.name,
                        fee = neg.fee.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    )
                )

                neg.status = CalendarNegStatus.ACCEPTED
                neg.resolutionNote = "${targetPlayer.name} sold to ${buyerTeam.name} (+$${"%,d".format(neg.fee)})"
                recordOutcome(ml, "transfer", "Player Sold", neg.resolutionNote)
            }
        }
    }

    private fun recordOutcome(ml: MasterLeagueState, category: String, headline: String, body: String) {
        val st = stateFor(ml)
        st.recentOutcomes.add("[$headline] $body")
        if (st.recentOutcomes.size > 20) st.recentOutcomes.removeAt(0)
        ml.news.add(
            NewsItem(
                season = ml.seasonNumber,
                week = ml.currentWeek,
                category = category,
                headline = headline,
                body = body
            )
        )
    }

    fun bettableFixtures(ml: MasterLeagueState): List<LeagueFixtureBetItem> {
        val userTeamName = ml.playerTeam.name
        val results = mutableListOf<LeagueFixtureBetItem>()

        for ((leagueName, ls) in ml.allLeagues) {
            val roundIdx = ls.currentRound
            val fixtures = ls.fixtures
            if (roundIdx !in fixtures.indices) continue
            for (pair in fixtures[roundIdx]) {
                val home = ls.teams.getOrNull(pair.first) ?: continue
                val away = ls.teams.getOrNull(pair.second) ?: continue
                if (home.name == userTeamName || away.name == userTeamName) continue

                val key = "${leagueName}:R${roundIdx + 1}:${home.name}v${away.name}"
                results.add(
                    LeagueFixtureBetItem(
                        leagueName = leagueName,
                        round = roundIdx + 1,
                        matchKey = key,
                        homeTeam = home,
                        awayTeam = away,
                        homeOdds = ManagerBoardOps.estimateOdds(BetOutcome.HOME_WIN, home.overall, away.overall),
                        drawOdds = ManagerBoardOps.estimateOdds(BetOutcome.DRAW, home.overall, away.overall),
                        awayOdds = ManagerBoardOps.estimateOdds(BetOutcome.AWAY_WIN, home.overall, away.overall)
                    )
                )
            }
        }
        return results
    }

    fun markMatchdayCompleted(ml: MasterLeagueState) {
        val st = stateFor(ml)
        st.lastMatchdayWeek = ml.currentWeek
        st.lastPlayedFixtureRound = ml.currentWeek
        save(ml)
    }

    private fun fileFor(ml: MasterLeagueState): File {
        val basePath = runCatching { Gdx.files?.localStoragePath }
            .getOrNull()?.takeIf { it.isNotBlank() } ?: "."
        val slug = ml.playerTeam.name.lowercase().replace(Regex("[^a-z0-9]+"), "_")
        return File(File(basePath), "calendar_ops_${slug}.json")
    }

    fun save(ml: MasterLeagueState) {
        val st = stateFor(ml)
        runCatching {
            val out = StringWriter()
            val w = JsonWriter(out)
            w.`object`()
                .set("absoluteDay", st.absoluteDay)
                .set("lastMatchdayWeek", st.lastMatchdayWeek)
                .set("lastPlayedFixtureRound", st.lastPlayedFixtureRound)
                .array("recentOutcomes")
            for (o in st.recentOutcomes) w.value(o)
            w.pop()
                .array("negotiations")
            for (n in st.negotiations) {
                w.`object`()
                    .set("id", n.id)
                    .set("kind", n.kind.name)
                    .set("playerName", n.playerName)
                    .set("playerPosition", n.playerPosition)
                    .set("playerRating", n.playerRating)
                    .set("playerAge", n.playerAge)
                    .set("playerNumber", n.playerNumber)
                    .set("fromClub", n.fromClub)
                    .set("toClub", n.toClub)
                    .set("fee", n.fee)
                    .set("weeklyWage", n.weeklyWage)
                    .set("useClubBudget", n.useClubBudget)
                    .set("createdDay", n.createdDay)
                    .set("daysRemaining", n.daysRemaining)
                    .set("status", n.status.name)
                    .set("resolutionNote", n.resolutionNote)
                    .pop()
            }
            w.pop().pop()
            fileFor(ml).writeText(out.toString())
        }
    }

    fun load(ml: MasterLeagueState) {
        val f = fileFor(ml)
        if (!f.exists()) return
        val st = stateFor(ml)
        runCatching {
            val root: JsonValue = JsonReader().parse(f.readText())
            st.absoluteDay = root.getInt("absoluteDay", st.absoluteDay)
            st.lastMatchdayWeek = root.getInt("lastMatchdayWeek", st.lastMatchdayWeek)
            st.lastPlayedFixtureRound = root.getInt("lastPlayedFixtureRound", st.lastMatchdayWeek)
            st.recentOutcomes.clear()
            var outNode: JsonValue? = root.get("recentOutcomes")?.child
            while (outNode != null) {
                outNode.asString()?.let { st.recentOutcomes.add(it) }
                outNode = outNode.next
            }
            st.negotiations.clear()
            var node: JsonValue? = root.get("negotiations")?.child
            while (node != null) {
                val n = node
                val id = n.getString("id", "")
                id.removePrefix("NEG-").toLongOrNull()?.let { num ->
                    if (num >= seq) seq = num + 1L
                }
                st.negotiations.add(
                    PendingNegotiation(
                        id = id,
                        kind = runCatching { CalendarNegKind.valueOf(n.getString("kind", "BUY_PLAYER")) }
                            .getOrDefault(CalendarNegKind.BUY_PLAYER),
                        playerName = n.getString("playerName", ""),
                        playerPosition = n.getString("playerPosition", "CM"),
                        playerRating = n.getInt("playerRating", 75),
                        playerAge = n.getInt("playerAge", 24),
                        playerNumber = n.getInt("playerNumber", 10),
                        fromClub = n.getString("fromClub", ""),
                        toClub = n.getString("toClub", ""),
                        fee = n.getLong("fee", 0L),
                        weeklyWage = n.getLong("weeklyWage", 0L),
                        useClubBudget = n.getBoolean("useClubBudget", true),
                        createdDay = n.getInt("createdDay", st.absoluteDay),
                        daysRemaining = n.getInt("daysRemaining", 1),
                        status = runCatching { CalendarNegStatus.valueOf(n.getString("status", "PENDING")) }
                            .getOrDefault(CalendarNegStatus.PENDING),
                        resolutionNote = n.getString("resolutionNote", "")
                    )
                )
                node = n.next
            }
        }
    }
}
