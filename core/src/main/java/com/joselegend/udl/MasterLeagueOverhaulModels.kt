package com.joselegend.udl

// ==================== CALENDAR ====================

enum class DayOfWeek(val short: String) {
    MON("MON"), TUE("TUE"), WED("WED"), THU("THU"), FRI("FRI"), SAT("SAT"), SUN("SUN");

    fun next(): DayOfWeek = values()[(ordinal + 1) % values().size]
}

data class GameDate(
    var season: Int = 1,
    var month: Int = 8,       // 8 = August (season start)
    var dayOfMonth: Int = 1,
    var dayOfWeek: DayOfWeek = DayOfWeek.MON,
    var dayIndex: Int = 0     // Monotonically increasing day counter within the season
) {
    fun advanceOneDay() {
        dayIndex++
        dayOfWeek = dayOfWeek.next()
        dayOfMonth++
        val daysInMonth = when (month) {
            2 -> 28
            4, 6, 9, 11 -> 30
            else -> 31
        }
        if (dayOfMonth > daysInMonth) {
            dayOfMonth = 1
            month = if (month == 12) 1 else month + 1
        }
    }

    fun format(): String = "${dayOfWeek.short} $dayOfMonth/$month/S$season"
}

data class ScheduledMatch(
    val id: String,
    val round: Int,
    val leagueName: String,
    val homeTeamName: String,
    val awayTeamName: String,
    val dayIndex: Int,
    var played: Boolean = false,
    var homeScore: Int = 0,
    var awayScore: Int = 0,
    var fixedOutcome: FixedOutcome = FixedOutcome.NONE
)

enum class FixedOutcome { NONE, FORCE_HOME_WIN, FORCE_AWAY_WIN, FORCE_DRAW }

// ==================== ECONOMY & SPONSORS ====================

enum class SponsorFrequency { DAILY, WEEKLY, SEASONAL }

data class SponsorDeal(
    val id: String,
    val sponsorName: String,
    val frequency: SponsorFrequency,
    val payout: Long,
    val askingPrice: Long,
    val startSeason: Int,
    val endSeason: Int,
    var active: Boolean = true
)

data class ClubInvestment(
    val clubName: String,
    val amountInvested: Long,
    val equityPercent: Double,   // 0.0 - 100.0
    val winReturnRate: Double    // e.g. 0.08 = 8% dividend per win/season milestone
)

// ==================== TRANSFERS & NEGOTIATIONS ====================

enum class LoanDuration(val label: String, val days: Int) {
    THREE_MONTHS("3 Months", 90),
    SIX_MONTHS("6 Months", 180),
    ONE_YEAR("1 Year", 365)
}

enum class NegotiationKind {
    BUY_FROM_CLUB,
    SELL_TO_CLUB,
    FREE_AGENT,
    LOAN_IN,
    TRIGGER_BUY_CLAUSE
}

enum class NegotiationStage {
    SUBMITTED,          // Submitted today (e.g., Monday) — cannot finalize same day
    AWAITING_REPLY,     // Waiting for next-day AI response
    COUNTER_RECEIVED,   // AI countered or player can Advance/Counter
    ACCEPTED,
    REJECTED,
    EXPIRED
}

data class MarketNegotiation(
    val id: String,
    val kind: NegotiationKind,
    val playerName: String,
    val fromClubName: String,     // Empty string for Free Agents
    val toClubName: String,
    val offeredFee: Long,
    val offeredWage: Long,
    val contractYears: Int = 2,
    val swapPlayerName: String? = null, // Cash + Player option
    val loanDuration: LoanDuration? = null,
    val buyClauseFee: Long? = null,
    val submittedDayIndex: Int,
    var nextUpdateDayIndex: Int,  // Submitted on Mon -> reply on Tue (+1 day)
    var stage: NegotiationStage = NegotiationStage.SUBMITTED,
    var lastMessage: String = "Offer submitted. Check back tomorrow."
)

data class OfferToast(
    val id: String,
    val title: String,
    val subtitle: String,
    val negotiationId: String,
    var remainingSeconds: Float = 6.0f
)

// ==================== AWARDS & RECAPS ====================

data class PlayerSeasonStat(
    val playerName: String,
    val clubName: String,
    val position: String,
    var rating: Int = 75,
    var appearances: Int = 0,
    var goals: Int = 0,
    var assists: Int = 0,
    var avgMatchRating: Float = 6.5f
)

data class TeamOfWeekEntry(
    val week: Int,
    val dateLabel: String,
    val xi: List<PlayerSeasonStat>,
    val managerOfWeek: String
)

data class SeasonRecap(
    val season: Int,
    val leagueName: String,
    val top4: List<String>,
    val top20Scorers: List<PlayerSeasonStat>,
    val top20Assists: List<PlayerSeasonStat>,
    val clubOfSeason: String,
    val teamOfSeason: List<PlayerSeasonStat>,
    val bestSigning: String,
    val flopPlayer: String
)

// ==================== DUAL BETTING LEDGERS ====================

enum class BetWalletSource { MANAGER_WALLET, CLUB_BALANCE }
enum class BetPickType { HOME_WIN, DRAW, AWAY_WIN, EXACT_SCORE }
enum class BetStatus { PENDING, WON, LOST, WITHDRAWN }

data class BetSlip(
    val id: String,
    val source: BetWalletSource,
    val matchId: String,
    val homeTeam: String,
    val awayTeam: String,
    val pickType: BetPickType,
    val targetHomeScore: Int? = null,
    val targetAwayScore: Int? = null,
    val stake: Long,
    val odds: Float,
    var status: BetStatus = BetStatus.PENDING
) {
    fun potentialPayout(): Long = (stake * odds).toLong()
}
