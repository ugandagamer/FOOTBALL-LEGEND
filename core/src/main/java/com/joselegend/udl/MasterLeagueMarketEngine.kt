package com.joselegend.udl

import kotlin.random.Random

// ==================== 1. SUBMIT OFFER (DAY N) ====================

fun submitNegotiation(
    queue: MutableList<MarketNegotiation>,
    date: GameDate,
    kind: NegotiationKind,
    playerName: String,
    fromClub: String,
    toClub: String,
    fee: Long,
    wage: Long,
    years: Int = 2,
    swapPlayerName: String? = null,
    loanDuration: LoanDuration? = null,
    buyClauseFee: Long? = null
): MarketNegotiation {
    val neg = MarketNegotiation(
        id = "neg_${date.dayIndex}_${queue.size + 1}_${playerName.hashCode()}",
        kind = kind,
        playerName = playerName,
        fromClubName = fromClub,
        toClubName = toClub,
        offeredFee = fee,
        offeredWage = wage,
        contractYears = years,
        swapPlayerName = swapPlayerName,
        loanDuration = loanDuration,
        buyClauseFee = buyClauseFee,
        submittedDayIndex = date.dayIndex,
        nextUpdateDayIndex = date.dayIndex + 1, // Monday -> Tuesday
        stage = NegotiationStage.AWAITING_REPLY,
        lastMessage = "Sent on ${date.dayOfWeek.short}. Reply expected tomorrow."
    )
    queue.add(neg)
    return neg
}

// ==================== 2. ADVANCE / COUNTER INCOMING OFFER ====================

fun counterIncomingOffer(
    neg: MarketNegotiation,
    date: GameDate,
    newAskedFee: Long,
    requestedSwapPlayer: String? = null
) {
    neg.stage = NegotiationStage.AWAITING_REPLY
    neg.nextUpdateDayIndex = date.dayIndex + 1
    neg.lastMessage = if (requestedSwapPlayer != null) {
        "Countered: $${"%,d".format(newAskedFee)} + $requestedSwapPlayer. Reply tomorrow."
    } else {
        "Countered: $${"%,d".format(newAskedFee)}. Reply tomorrow."
    }
}

// ==================== 3. DAILY TICK (CALL ON "NEXT DAY" TAP) ====================

fun processDailyNegotiations(
    date: GameDate,
    queue: MutableList<MarketNegotiation>,
    playerClubName: String,
    playerRatingLookup: (String) -> Int,
    onToast: (OfferToast) -> Unit
) {
    val rng = Random(date.dayIndex * 997 + date.season * 31)

    for (neg in queue) {
        if (neg.stage != NegotiationStage.AWAITING_REPLY) continue
        if (date.dayIndex < neg.nextUpdateDayIndex) continue

        when (neg.kind) {
            NegotiationKind.FREE_AGENT -> {
                val fairWage = playerRatingLookup(neg.playerName) * 18_000L
                if (neg.offeredWage >= fairWage * 0.90) {
                    neg.stage = NegotiationStage.ACCEPTED
                    neg.lastMessage = "${neg.playerName} accepted your contract terms!"
                } else {
                    neg.stage = NegotiationStage.COUNTER_RECEIVED
                    neg.lastMessage = "${neg.playerName} wants a higher wage (~$${"%,d".format(fairWage)}/wk)."
                }
            }
            NegotiationKind.BUY_FROM_CLUB,
            NegotiationKind.LOAN_IN,
            NegotiationKind.TRIGGER_BUY_CLAUSE -> {
                val rating = playerRatingLookup(neg.playerName)
                val fairValue = MasterLeagueEconomy.calculatePlayerValue(rating, age = 25)
                val swapBonus = if (neg.swapPlayerName != null) {
                    MasterLeagueEconomy.calculatePlayerValue(playerRatingLookup(neg.swapPlayerName), age = 25) / 2
                } else 0L
                val totalPackage = neg.offeredFee + swapBonus
                val accepted = neg.kind == NegotiationKind.LOAN_IN || totalPackage >= (fairValue * 0.88).toLong()

                if (accepted) {
                    neg.stage = NegotiationStage.ACCEPTED
                    neg.lastMessage = "${neg.fromClubName} accepted your offer for ${neg.playerName}!"
                } else {
                    neg.stage = NegotiationStage.COUNTER_RECEIVED
                    neg.lastMessage = "${neg.fromClubName} rejected $${"%,d".format(neg.offeredFee)}. Try raising the bid or adding a player swap."
                }
            }
            NegotiationKind.SELL_TO_CLUB -> {
                val acceptRoll = rng.nextFloat()
                if (acceptRoll < 0.65f) {
                    neg.stage = NegotiationStage.ACCEPTED
                    neg.lastMessage = "${neg.toClubName} accepted your counter for ${neg.playerName}!"
                } else {
                    neg.stage = NegotiationStage.COUNTER_RECEIVED
                    neg.lastMessage = "${neg.toClubName} hesitated on your counter. You can edit price or reject."
                }
            }
        }

        onToast(
            OfferToast(
                id = "toast_${neg.id}_${date.dayIndex}",
                title = "Transfer Update",
                subtitle = "${neg.playerName}: ${neg.stage.name.replace('_', ' ')}",
                negotiationId = neg.id
            )
        )
    }
}

// ==================== 4. BEST 11 AUTO-PICK ====================

enum class BestXiMode { RATING, FORM, PERFORMANCE, POSITION }

fun autoPickBestEleven(
    squad: List<Player>,
    mode: BestXiMode,
    formMap: Map<String, Int> = emptyMap(),
    performanceMap: Map<String, Float> = emptyMap()
): List<Player> {
    if (squad.size <= 11) return squad.toList()

    fun score(p: Player): Float = when (mode) {
        BestXiMode.RATING -> p.rating.toFloat()
        BestXiMode.FORM -> p.rating + (formMap[p.name] ?: 0) * 4f
        BestXiMode.PERFORMANCE -> (performanceMap[p.name] ?: 6.5f) * 10f + p.rating * 0.25f
        BestXiMode.POSITION -> p.rating.toFloat()
    }

    val picked = mutableListOf<Player>()
    val remaining = squad.toMutableList()

    // 1 GK, 4 DEF, 3 MID, 3 FWD (4-3-3 baseline)
    fun pickGroup(count: Int, matcher: (Player) -> Boolean) {
        val candidates = remaining.filter(matcher).sortedByDescending(::score).take(count)
        picked.addAll(candidates)
        remaining.removeAll(candidates.toSet())
    }

    pickGroup(1) { it.position == "GK" }
    pickGroup(4) { it.position in listOf("CB", "LB", "RB", "DF") }
    pickGroup(3) { it.position in listOf("CM", "CDM", "CAM", "LM", "RM", "MF") }
    pickGroup(3) { it.position in listOf("ST", "CF", "LW", "RW", "FW") }

    // Fill any empty slot with highest remaining score
    while (picked.size < 11 && remaining.isNotEmpty()) {
        val best = remaining.maxByOrNull(::score) ?: break
        picked.add(best)
        remaining.remove(best)
    }

    return picked
}
