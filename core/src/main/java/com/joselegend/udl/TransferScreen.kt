package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.Screen
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.ExtendViewport
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong

class TransferScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val scroll = ScrollState()

    private val backRect = Rectangle()
    private val tabRects = mutableListOf<Pair<Rectangle, Int>>()
    private val chipRects = mutableListOf<Pair<Rectangle, String>>()
    private val playerRects = mutableListOf<Pair<Rectangle, Pair<Player, Team>>>()
    private val freeAgentRects = mutableListOf<Pair<Rectangle, Player>>()
    private val mySquadPriceRects = mutableListOf<Pair<Rectangle, Pair<Player, Long>>>()
    private val mySquadListRects = mutableListOf<Pair<Rectangle, Player>>()
    private val offerRects = mutableListOf<Pair<Rectangle, TransferOffer>>()
    private val queuedCommitRects = mutableListOf<Pair<Rectangle, CalendarNegotiation>>()
    private val incomingAcceptRects = mutableListOf<Pair<Rectangle, IncomingOffer>>()
    private val incomingAdvanceRects = mutableListOf<Pair<Rectangle, IncomingOffer>>()
    private val incomingRejectRects = mutableListOf<Pair<Rectangle, IncomingOffer>>()
    private val contractRects = mutableListOf<Pair<Rectangle, Player>>()

    private val feeMinusBig = Rectangle()
    private val feeMinus = Rectangle()
    private val feePlus = Rectangle()
    private val feePlusBig = Rectangle()
    private val bidBtn = Rectangle()
    private val acceptCounterBtn = Rectangle()
    private val loanToggleBtn = Rectangle()
    private val loanDurationBtn = Rectangle()
    private val buyClauseToggleBtn = Rectangle()
    private val wageMinus = Rectangle()
    private val wagePlus = Rectangle()
    private val yearsMinus = Rectangle()
    private val yearsPlus = Rectangle()
    private val submitContractBtn = Rectangle()
    private val finalizeBtn = Rectangle()
    private val cancelBtn = Rectangle()

    private val renewWageMinus = Rectangle()
    private val renewWagePlus = Rectangle()
    private val renewYearsMinus = Rectangle()
    private val renewYearsPlus = Rectangle()
    private val renewSubmitBtn = Rectangle()
    private val renewCancelBtn = Rectangle()

    private val editPriceMinusBig = Rectangle()
    private val editPriceMinus = Rectangle()
    private val editPricePlus = Rectangle()
    private val editPricePlusBig = Rectangle()
    private val editPriceSaveBtn = Rectangle()
    private val editPriceCancelBtn = Rectangle()

    private val counterSwapCycleBtn = Rectangle()
    private val counterSendBtn = Rectangle()
    private val counterCancelBtn = Rectangle()

    private var mode = 0
    private var negotiationReturnMode = 0
    private var selectedLeague = "All"
    private var selectedPos = "All"
    private var activeOffer: TransferOffer? = null
    private var activeIncomingCounter: IncomingOffer? = null
    private var counterSwapCandidates: List<String> = emptyList()
    private var counterSwapIndex = -1
    private var renewPlayer: Player? = null
    private var priceEditPlayer: Player? = null
    private var draftAskingPrice: Long = 0L

    private var draftFee: Long = 0L
    private var draftWage: Long = 0L
    private var draftYears = 3
    private var renewDraftWage: Long = 0L
    private var renewDraftYears = 3
    private var isLoanMode = false
    private var loanDuration = LoanDuration.SIX_MONTHS
    private var buyClauseEnabled = false
    private var isFreeAgentNegotiation = false

    private var statusBannerText: String = ""
    private var statusBannerTimer: Float = 0f

    private var downX = 0f
    private var downY = 0f
    private var downAction: (() -> Unit)? = null
    private var pressedKey: String? = null
    private var touchMoved = false

    private val headerH = 70f
    private val margin = 20f
    private val tabNames = listOf("BROWSE", "FREE AGENTS", "MY SQUAD", "OFFERS", "INCOMING", "CONTRACTS", "LOG")

    private fun playerKey(p: Player, teamName: String = ""): String = "$teamName:${p.number}:${p.name}"

    private fun tabForMode(m: Int): Int = when (m) {
        0 -> 0
        7 -> 1
        8, 9 -> 2
        1, 6 -> 3
        2, 10 -> 4
        3, 5 -> 5
        4 -> 6
        else -> 0
    }

    private fun setBanner(msg: String, duration: Float = 3.5f) {
        statusBannerText = msg
        statusBannerTimer = duration
    }

    private fun syncGameReferences(ml: MasterLeagueState) {
        game.masterLeague = ml
        game.masterWorld = ml
        game.playerTeam = ml.playerTeam
    }

    private fun findPlayerInWorld(ml: MasterLeagueState, playerName: String): Pair<Player, Team?>? {
        ml.freeAgents.firstOrNull { it.name == playerName }?.let { return it to null }
        for ((_, ls) in ml.allLeagues) {
            for (team in ls.teams) {
                val found = team.players.firstOrNull { it.name == playerName }
                if (found != null) return found to team
            }
        }
        return null
    }

    private fun commitPlayerToSquad(
        ml: MasterLeagueState,
        playerName: String,
        fallbackPlayer: Player? = null,
        fromClubHint: String = "",
        fee: Long = 0L,
        isLoan: Boolean = false,
        years: Int = 3
    ): Boolean {
        val myTeam = ml.playerTeam
        val foundPair = findPlayerInWorld(ml, playerName)
        val player = foundPair?.first ?: fallbackPlayer ?: return false
        val sourceTeam = foundPair?.second

        // Remove from free agents if present
        ml.freeAgents.removeAll { it.name == player.name }

        // Remove from selling club (unless loan, where club keeps ownership reference if desired)
        if (!isLoan && sourceTeam != null && sourceTeam.name != myTeam.name) {
            sourceTeam.players.removeAll { it.name == player.name }
        }

        // Add once to player's squad
        if (myTeam.players.none { it.name == player.name }) {
            myTeam.players.add(player)
        }

        ml.contractYears[player.name] = years.coerceAtLeast(1)

        val originLabel = when {
            sourceTeam != null -> sourceTeam.name
            fromClubHint.isNotBlank() -> fromClubHint
            else -> "Free Agent"
        }
        val alreadyLogged = ml.transferLog.any {
            it.playerName == player.name && it.toTeam == myTeam.name && it.fromTeam == originLabel
        }
        if (!alreadyLogged) {
            runCatching {
                ml.transferLog.add(
                    TransferRecord(
                        playerName = player.name,
                        fromTeam = originLabel,
                        toTeam = myTeam.name,
                        fee = fee.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    )
                )
            }
        }

        syncGameReferences(ml)
        return true
    }

    private fun leagueTier(league: String): Int = when (league.lowercase()) {
        "premier league", "la liga", "serie a", "bundesliga", "ligue 1", "champions" -> 1
        "championship", "liga adelante", "serie b", "2. bundesliga" -> 2
        "national" -> 2
        else -> 3
    }

    private fun performanceMarketValue(player: Player, clubLeague: String = "League"): Long {
        val tierMult = when (leagueTier(clubLeague)) {
            1 -> 1.12f
            2 -> 0.96f
            else -> 0.85f
        }
        val base = MasterLeagueEconomy.calculatePlayerValue(
            rating = player.effectiveRating,
            age = player.age,
            countryPrestige = tierMult
        )
        return ((base + 250_000L) / 500_000L * 500_000L).coerceAtLeast(10_000_000L)
    }

    private fun effectiveAskingPrice(ml: MasterLeagueState, player: Player, team: Team): Long {
        val key = playerKey(player, team.name)
        ml.customAskingPrices[key]?.let { return@effectiveAskingPrice it }
        val mlPrice = runCatching { ml.playerAskingPrice(player, team).toLong() }.getOrDefault(0L)
        val perfPrice = performanceMarketValue(player, team.league)
        return max(mlPrice, perfPrice)
    }

    private fun effectiveDemandedWage(ml: MasterLeagueState, player: Player, toTeam: Team, fromTeam: Team): Long {
        val baseWage = runCatching { ml.playerDemandedWage(player, toTeam, fromTeam).toLong() }.getOrDefault(0L)
        val ratingFloor = when {
            player.effectiveRating >= 90 -> 420_000L
            player.effectiveRating >= 86 -> 260_000L
            player.effectiveRating >= 82 -> 140_000L
            player.effectiveRating >= 77 -> 65_000L
            else -> 20_000L
        }
        return max(baseWage, ratingFloor)
    }

    private fun ensureFreeAgentsSeeded(ml: MasterLeagueState) {
        if (ml.freeAgents.isNotEmpty()) return
        val seen = mutableSetOf<String>()
        val candidates = mutableListOf<Player>()
        for ((_, ls) in ml.allLeagues) {
            for (t in ls.teams) {
                if (t.name == ml.playerTeam.name) continue
                t.players.filter { it.age >= 31 || it.effectiveRating in 76..92 }.take(2).forEach { p ->
                    if (seen.add(p.name)) candidates.add(p)
                }
            }
        }
        ml.freeAgents.addAll(candidates.sortedByDescending { it.effectiveRating }.take(28))
    }

    private fun allPlayers(): List<Pair<Player, Team>> {
        val ml = game.masterLeague ?: return emptyList()
        val myName = ml.playerTeam.name
        val out = mutableListOf<Pair<Player, Team>>()

        if (selectedLeague == "National") {
            for (t in Db.teamsInLeague("National")) {
                if (t.name == myName) continue
                for (p in t.players) {
                    if (selectedPos != "All" && !posMatches(p.position)) continue
                    out.add(p to t)
                }
            }
        } else {
            for ((_, ls) in ml.allLeagues) {
                for (t in ls.teams) {
                    if (t.name == myName) continue
                    if (selectedLeague != "All" && t.league != selectedLeague) continue
                    for (p in t.players) {
                        if (selectedPos != "All" && !posMatches(p.position)) continue
                        out.add(p to t)
                    }
                }
            }
        }
        return out.sortedByDescending { it.first.rating }
    }

    private fun posMatches(pos: String): Boolean = when (selectedPos) {
        "GK" -> pos == "GK"
        "DEF" -> pos in setOf("CB", "RB", "LB", "LWB", "RWB")
        "MID" -> pos in setOf("CDM", "CM", "CAM", "LM", "RM")
        "ATT" -> pos in setOf("ST", "CF", "LW", "RW")
        else -> true
    }

    private fun leagueChips(): List<String> {
        val set = linkedSetOf("All")
        game.masterLeague?.allLeagues?.keys?.forEach { set.add(it) }
        set.add("National")
        return set.toList()
    }

    private fun posChips(): List<String> = listOf("All", "GK", "DEF", "MID", "ATT")

    override fun show() {
        val ml = game.masterLeague ?: game.masterWorld
        if (ml == null) {
            game.setScreen(MasterLeagueScreen(game))
            return
        }
        syncGameReferences(ml)
        MasterLeagueLoopHooks.onSessionLoaded(ml)
        MasterLeagueCalendarOps.load(ml)
        ensureFreeAgentsSeeded(ml)
        scroll.reset()
        mode = 0
        negotiationReturnMode = 0
        selectedLeague = "All"
        selectedPos = "All"
        activeOffer = null
        activeIncomingCounter = null
        renewPlayer = null
        priceEditPlayer = null
        pressedKey = null
        downAction = null

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(sx: Int, sy: Int, ptr: Int, btn: Int): Boolean {
                Ui.toWorld(viewport, sx, sy, tmp)
                downX = tmp.x; downY = tmp.y; touchMoved = false; downAction = null; pressedKey = null
                scroll.touchDown(tmp.y)

                if (backRect.contains(tmp.x, tmp.y)) {
                    pressedKey = "back"
                    downAction = { handleBack() }
                    return true
                }

                tabRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    val idx = it.second
                    pressedKey = "tab:$idx"
                    downAction = {
                        mode = when (idx) {
                            1 -> 7
                            2 -> 8
                            3 -> 6
                            4 -> 2
                            5 -> 3
                            6 -> 4
                            else -> 0
                        }
                        activeOffer = null
                        activeIncomingCounter = null
                        renewPlayer = null
                        priceEditPlayer = null
                        scroll.reset()
                    }
                    return true
                }

                when (mode) {
                    0 -> {
                        chipRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                            val chip = it.second
                            pressedKey = "chip:$chip"
                            downAction = {
                                when {
                                    chip.startsWith("L:") -> selectedLeague = chip.removePrefix("L:")
                                    chip.startsWith("P:") -> selectedPos = chip.removePrefix("P:")
                                }
                                scroll.reset()
                            }
                            return true
                        }
                        playerRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                            val (player, team) = it.second
                            pressedKey = "player:${player.name}"
                            downAction = { openNegotiation(player, team, TransferType.PERMANENT, false) }
                            return true
                        }
                    }
                    1 -> handleNegotiationTap(tmp.x, tmp.y)
                    2 -> {
                        incomingAcceptRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                            val offer = it.second
                            pressedKey = "inAccept:${offer.id}"
                            downAction = {
                                ml.acceptIncomingOffer(offer)
                                syncGameReferences(ml)
                                MasterLeagueLoopHooks.onSaveAll(ml)
                                setBanner("Accepted offer from ${offer.fromTeam.name}")
                            }
                            return true
                        }
                        incomingAdvanceRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                            val offer = it.second
                            pressedKey = "inAdvance:${offer.id}"
                            downAction = { openIncomingCounter(ml, offer) }
                            return true
                        }
                        incomingRejectRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                            val offer = it.second
                            pressedKey = "inReject:${offer.id}"
                            downAction = {
                                ml.rejectIncomingOffer(offer)
                                syncGameReferences(ml)
                                MasterLeagueLoopHooks.onSaveAll(ml)
                                setBanner("Rejected offer from ${offer.fromTeam.name}")
                            }
                            return true
                        }
                    }
                    3 -> {
                        contractRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                            val player = it.second
                            pressedKey = "renew:${player.name}"
                            downAction = { openRenewal(player) }
                            return true
                        }
                    }
                    5 -> handleRenewalTap(tmp.x, tmp.y)
                    6 -> {
                        queuedCommitRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                            val neg = it.second
                            pressedKey = "commit:${neg.id}"
                            downAction = {
                                val isLoan = neg.kind == CalendarNegKind.LOAN_IN
                                val committed = commitPlayerToSquad(
                                    ml = ml,
                                    playerName = neg.playerName,
                                    fromClubHint = neg.fromClub,
                                    fee = neg.fee,
                                    isLoan = isLoan,
                                    years = draftYears
                                )
                                if (committed) {
                                    neg.status = CalendarNegStatus.ACCEPTED
                                    if (neg.resolutionNote.isBlank()) neg.resolutionNote = "Signed to squad"
                                    MasterLeagueLoopHooks.onSaveAll(ml)
                                    MasterLeagueCalendarOps.save(ml)
                                    setBanner("${neg.playerName} added to your squad!")
                                } else {
                                    setBanner("Could not locate ${neg.playerName} in world pool")
                                }
                            }
                            return true
                        }
                        offerRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                            val offer = it.second
                            pressedKey = "offer:${offer.id}"
                            downAction = { openNegotiationFromOffer(offer) }
                            return true
                        }
                    }
                    7 -> {
                        freeAgentRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                            val fa = it.second
                            pressedKey = "fa:${fa.name}"
                            downAction = { queueFreeAgentNegotiation(ml, fa) }
                            return true
                        }
                    }
                    8 -> {
                        mySquadListRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                            val p = it.second
                            val key = playerKey(p, ml.playerTeam.name)
                            pressedKey = "list:${p.name}"
                            downAction = {
                                if (ml.listedPlayers.contains(key)) {
                                    ml.listedPlayers.remove(key)
                                    MasterLeagueLoopHooks.onSaveAll(ml)
                                    setBanner("${p.name} removed from market")
                                } else {
                                    ml.listedPlayers.add(key)
                                    val price = effectiveAskingPrice(ml, p, ml.playerTeam)
                                    ml.customAskingPrices[key] = price
                                    MasterLeagueLoopHooks.onSaveAll(ml)
                                    setBanner("${p.name} listed at $${"%,d".format(price)}")
                                }
                            }
                            return true
                        }
                        mySquadPriceRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                            val (p, currentAsk) = it.second
                            pressedKey = "editPrice:${p.name}"
                            downAction = {
                                priceEditPlayer = p
                                draftAskingPrice = currentAsk
                                mode = 9
                                scroll.reset()
                            }
                            return true
                        }
                    }
                    9 -> handlePriceEditTap(tmp.x, tmp.y)
                    10 -> handleIncomingCounterTap(tmp.x, tmp.y)
                }
                return true
            }

            override fun touchDragged(sx: Int, sy: Int, ptr: Int): Boolean {
                Ui.toWorld(viewport, sx, sy, tmp)
                scroll.touchDragged(tmp.y)
                if (abs(tmp.x - downX) > 10f || abs(tmp.y - downY) > 10f) {
                    touchMoved = true
                    pressedKey = null
                }
                return true
            }

            override fun touchUp(sx: Int, sy: Int, ptr: Int, btn: Int): Boolean {
                scroll.touchUp()
                if (!touchMoved) downAction?.invoke()
                downAction = null
                pressedKey = null
                return true
            }
        }
    }

    private fun queueFreeAgentNegotiation(ml: MasterLeagueState, fa: Player) {
        val st = MasterLeagueCalendarOps.stateFor(ml)
        if (st.negotiations.any {
                it.status == CalendarNegStatus.PENDING &&
                    it.playerName == fa.name &&
                    it.kind == CalendarNegKind.FREE_AGENT
            }
        ) {
            setBanner("Free agent talks already in progress for ${fa.name}")
            return
        }
        val wage = effectiveDemandedWage(ml, fa, ml.playerTeam, ml.playerTeam)
        val neg = MasterLeagueCalendarOps.queueNegotiation(
            ml = ml,
            kind = CalendarNegKind.FREE_AGENT,
            player = fa,
            fromClub = "Free Agent",
            toClub = ml.playerTeam.name,
            fee = 0L,
            weeklyWage = wage,
            useClubBudget = true,
            negotiationDays = 1
        )
        MasterLeagueCalendarOps.save(ml)
        setBanner("Free agent talks queued for ${fa.name} (${neg.daysRemaining}d · check NEXT DAY)")
    }

    private fun openIncomingCounter(ml: MasterLeagueState, offer: IncomingOffer) {
        activeIncomingCounter = offer
        counterSwapCandidates = offer.fromTeam.players
            .sortedByDescending { it.rating }
            .take(8)
            .map { it.name }
        counterSwapIndex = -1
        draftAskingPrice = max(offer.fee.toLong(), effectiveAskingPrice(ml, offer.player, ml.playerTeam))
        mode = 10
        scroll.reset()
    }

    private fun handleIncomingCounterTap(x: Float, y: Float) {
        val offer = activeIncomingCounter ?: return
        val ml = game.masterLeague ?: return
        val hitting: String? = when {
            editPriceMinusBig.contains(x, y) -> "cMinusBig"
            editPriceMinus.contains(x, y) -> "cMinus"
            editPricePlus.contains(x, y) -> "cPlus"
            editPricePlusBig.contains(x, y) -> "cPlusBig"
            counterSwapCycleBtn.contains(x, y) -> "swapCycle"
            counterSendBtn.contains(x, y) -> "sendCounter"
            counterCancelBtn.contains(x, y) -> "cancelCounter"
            else -> null
        } ?: return
        pressedKey = hitting
        downAction = {
            when (hitting) {
                "cMinusBig" -> draftAskingPrice = (draftAskingPrice - 10_000_000L).coerceAtLeast(10_000_000L)
                "cMinus" -> draftAskingPrice = (draftAskingPrice - 2_000_000L).coerceAtLeast(10_000_000L)
                "cPlus" -> draftAskingPrice = (draftAskingPrice + 2_000_000L).coerceAtMost(2_000_000_000L)
                "cPlusBig" -> draftAskingPrice = (draftAskingPrice + 10_000_000L).coerceAtMost(2_000_000_000L)
                "swapCycle" -> {
                    if (counterSwapCandidates.isNotEmpty()) {
                        counterSwapIndex = if (counterSwapIndex + 1 >= counterSwapCandidates.size) -1 else counterSwapIndex + 1
                    }
                }
                "sendCounter" -> {
                    val neg = MasterLeagueCalendarOps.queueNegotiation(
                        ml = ml,
                        kind = CalendarNegKind.SELL_PLAYER,
                        player = offer.player,
                        fromClub = ml.playerTeam.name,
                        toClub = offer.fromTeam.name,
                        fee = draftAskingPrice,
                        weeklyWage = 0L,
                        useClubBudget = true,
                        negotiationDays = 2
                    )
                    ml.customAskingPrices[playerKey(offer.player, ml.playerTeam.name)] = draftAskingPrice
                    offer.fee = draftAskingPrice.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    MasterLeagueLoopHooks.onSaveAll(ml)
                    MasterLeagueCalendarOps.save(ml)
                    setBanner("Sale counter queued (${neg.daysRemaining}d · check NEXT DAY)")
                    activeIncomingCounter = null
                    mode = 2
                }
                "cancelCounter" -> {
                    activeIncomingCounter = null
                    mode = 2
                }
            }
        }
    }

    private fun handlePriceEditTap(x: Float, y: Float) {
        val player = priceEditPlayer ?: return
        val ml = game.masterLeague ?: return
        val hitting: String? = when {
            editPriceMinusBig.contains(x, y) -> "pMinusBig"
            editPriceMinus.contains(x, y) -> "pMinus"
            editPricePlus.contains(x, y) -> "pPlus"
            editPricePlusBig.contains(x, y) -> "pPlusBig"
            editPriceSaveBtn.contains(x, y) -> "save"
            editPriceCancelBtn.contains(x, y) -> "cancel"
            else -> null
        } ?: return
        pressedKey = hitting
        downAction = {
            when (hitting) {
                "pMinusBig" -> draftAskingPrice = (draftAskingPrice - 25_000_000L).coerceAtLeast(10_000_000L)
                "pMinus" -> draftAskingPrice = (draftAskingPrice - 5_000_000L).coerceAtLeast(10_000_000L)
                "pPlus" -> draftAskingPrice = (draftAskingPrice + 5_000_000L).coerceAtMost(2_000_000_000L)
                "pPlusBig" -> draftAskingPrice = (draftAskingPrice + 25_000_000L).coerceAtMost(2_000_000_000L)
                "save" -> {
                    val key = playerKey(player, ml.playerTeam.name)
                    ml.customAskingPrices[key] = draftAskingPrice
                    ml.listedPlayers.add(key)
                    MasterLeagueLoopHooks.onSaveAll(ml)
                    setBanner("${player.name} price set to $${"%,d".format(draftAskingPrice)}")
                    priceEditPlayer = null
                    mode = 8
                }
                "cancel" -> {
                    priceEditPlayer = null
                    mode = 8
                }
            }
        }
    }

    private fun handleNegotiationTap(x: Float, y: Float) {
        val offer = activeOffer ?: return
        val ml = game.masterLeague ?: return
        val hitting: String? = when {
            feeMinusBig.contains(x, y) -> "feeMinusBig"
            feeMinus.contains(x, y) -> "feeMinus"
            feePlus.contains(x, y) -> "feePlus"
            feePlusBig.contains(x, y) -> "feePlusBig"
            bidBtn.contains(x, y) -> "bid"
            acceptCounterBtn.contains(x, y) -> "acceptCounter"
            loanToggleBtn.contains(x, y) -> "loanToggle"
            loanDurationBtn.contains(x, y) -> "loanDuration"
            buyClauseToggleBtn.contains(x, y) -> "buyClause"
            wageMinus.contains(x, y) -> "wageMinus"
            wagePlus.contains(x, y) -> "wagePlus"
            yearsMinus.contains(x, y) -> "yearsMinus"
            yearsPlus.contains(x, y) -> "yearsPlus"
            submitContractBtn.contains(x, y) -> "submitContract"
            finalizeBtn.contains(x, y) -> "finalize"
            cancelBtn.contains(x, y) -> "cancel"
            else -> null
        } ?: return
        pressedKey = hitting
        downAction = {
            val feeStepSmall = 5_000_000L
            val feeStepBig = 25_000_000L
            val wageStep = 10_000L
            val budgetLong = ml.budget.toLong()
            when (hitting) {
                "feeMinusBig" -> draftFee = (draftFee - feeStepBig).coerceAtLeast(0L)
                "feeMinus" -> draftFee = (draftFee - feeStepSmall).coerceAtLeast(0L)
                "feePlus" -> draftFee = (draftFee + feeStepSmall).coerceAtMost(budgetLong)
                "feePlusBig" -> draftFee = (draftFee + feeStepBig).coerceAtMost(budgetLong)
                "bid" -> {
                    val kind = when {
                        isFreeAgentNegotiation -> CalendarNegKind.FREE_AGENT
                        isLoanMode -> CalendarNegKind.LOAN_IN
                        else -> CalendarNegKind.BUY_PLAYER
                    }
                    val feeToQueue = when (kind) {
                        CalendarNegKind.FREE_AGENT -> 0L
                        CalendarNegKind.LOAN_IN -> (effectiveAskingPrice(ml, offer.player, offer.fromTeam) * 0.05).roundToLong()
                        else -> draftFee
                    }
                    if (kind != CalendarNegKind.FREE_AGENT && ml.budget < feeToQueue) {
                        setBanner("Insufficient budget for $${"%,d".format(feeToQueue)} bid")
                    } else {
                        val neg = MasterLeagueCalendarOps.queueNegotiation(
                            ml = ml,
                            kind = kind,
                            player = offer.player,
                            fromClub = if (kind == CalendarNegKind.FREE_AGENT) "Free Agent" else offer.fromTeam.name,
                            toClub = ml.playerTeam.name,
                            fee = feeToQueue,
                            weeklyWage = draftWage,
                            useClubBudget = true,
                            negotiationDays = if (kind == CalendarNegKind.FREE_AGENT) 1 else 2
                        )
                        MasterLeagueCalendarOps.save(ml)
                        offer.status = NegotiationStatus.PENDING
                        offer.message = "Queued (${neg.daysRemaining}d left). Outcome arrives on NEXT DAY!"
                        setBanner("Negotiation queued for ${offer.player.name}. Check NEXT DAY.")
                    }
                }
                "acceptCounter" -> {
                    ml.acceptCounter(offer)
                    offer.status = NegotiationStatus.COMPLETED
                    setBanner("Counter accepted for ${offer.player.name} — tap FINALIZE")
                }
                "loanToggle" -> {
                    isLoanMode = !isLoanMode
                    if (!isLoanMode) buyClauseEnabled = false
                    offer.type = if (isLoanMode) TransferType.LOAN else TransferType.PERMANENT
                    offer.status = NegotiationStatus.PENDING
                    offer.message = if (isLoanMode) "Loan (${loanDuration.label}): submit request" else "Permanent: submit bid"
                }
                "loanDuration" -> {
                    val values = LoanDuration.entries
                    loanDuration = values[(values.indexOf(loanDuration) + 1) % values.size]
                }
                "buyClause" -> {
                    if (isLoanMode) buyClauseEnabled = !buyClauseEnabled
                }
                "wageMinus" -> draftWage = (draftWage - wageStep).coerceAtLeast(0L)
                "wagePlus" -> draftWage = (draftWage + wageStep).coerceAtMost(1_000_000L)
                "yearsMinus" -> draftYears = (draftYears - 1).coerceAtLeast(1)
                "yearsPlus" -> draftYears = (draftYears + 1).coerceAtMost(6)
                "submitContract" -> {
                    val demanded = effectiveDemandedWage(ml, offer.player, ml.playerTeam, offer.fromTeam)
                    val ratingGap = (offer.player.effectiveRating - ml.playerTeam.overall).coerceAtLeast(0)
                    val tierGap = (leagueTier(ml.playerTeam.league) - 1).coerceAtLeast(0)
                    val rejectChance = (0.15f + ratingGap * 0.045f + tierGap * 0.14f).coerceIn(0.10f, 0.85f)
                    if (draftWage >= demanded && kotlin.random.Random.nextFloat() < rejectChance) {
                        offer.status = NegotiationStatus.PLAYER_REJECTED
                        offer.message = "Club agreed, but ${offer.player.name} rejected the move"
                    } else {
                        ml.placeContractOffer(offer, draftWage.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), draftYears)
                        offer.status = NegotiationStatus.COMPLETED
                        offer.message = "Terms agreed — tap FINALIZE SIGNING"
                    }
                }
                "finalize" -> {
                    val feeUsed = if (isLoanMode) {
                        (effectiveAskingPrice(ml, offer.player, offer.fromTeam) * 0.05).roundToLong()
                    } else {
                        draftFee
                    }
                    if (feeUsed > 0L && ml.budget >= feeUsed) {
                        ml.budget = (ml.budget - feeUsed).coerceAtLeast(0)
                    }
                    if (offer.type == TransferType.LOAN || isLoanMode) {
                        runCatching { ml.finalizeLoan(offer) }
                    } else {
                        runCatching { ml.finalizeTransfer(offer) }
                    }
                    val ok = commitPlayerToSquad(
                        ml = ml,
                        playerName = offer.player.name,
                        fallbackPlayer = offer.player,
                        fromClubHint = offer.fromTeam.name,
                        fee = feeUsed,
                        isLoan = offer.type == TransferType.LOAN || isLoanMode,
                        years = draftYears
                    )
                    offer.status = NegotiationStatus.COMPLETED
                    MasterLeagueLoopHooks.onSaveAll(ml)
                    MasterLeagueCalendarOps.save(ml)
                    if (ok) {
                        setBanner("${offer.player.name} signed and added to your squad!")
                    } else {
                        setBanner("Signed ${offer.player.name} (check MY SQUAD)")
                    }
                }
                "cancel" -> {
                    if (offer.status != NegotiationStatus.COMPLETED) ml.cancelOffer(offer)
                    mode = negotiationReturnMode
                    activeOffer = null
                    scroll.reset()
                }
            }
        }
    }

    private fun handleRenewalTap(x: Float, y: Float) {
        val player = renewPlayer ?: return
        val ml = game.masterLeague ?: return
        val hitting: String? = when {
            renewWageMinus.contains(x, y) -> "wMinus"
            renewWagePlus.contains(x, y) -> "wPlus"
            renewYearsMinus.contains(x, y) -> "yMinus"
            renewYearsPlus.contains(x, y) -> "yPlus"
            renewSubmitBtn.contains(x, y) -> "submit"
            renewCancelBtn.contains(x, y) -> "cancel"
            else -> null
        } ?: return
        pressedKey = hitting
        downAction = {
            when (hitting) {
                "wMinus" -> renewDraftWage = (renewDraftWage - 10_000L).coerceAtLeast(0L)
                "wPlus" -> renewDraftWage = (renewDraftWage + 10_000L).coerceAtMost(1_000_000L)
                "yMinus" -> renewDraftYears = (renewDraftYears - 1).coerceAtLeast(1)
                "yPlus" -> renewDraftYears = (renewDraftYears + 1).coerceAtMost(6)
                "submit" -> {
                    val fee = (renewDraftWage * renewDraftYears * 12L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    val ok = runCatching {
                        ml.renewContract(player, renewDraftYears, renewDraftWage.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                    }.getOrDefault(false)
                    if (ok || ml.budget >= fee) {
                        if (!ok) ml.budget = (ml.budget - fee).coerceAtLeast(0)
                        ml.contractYears[player.name] = renewDraftYears
                        syncGameReferences(ml)
                        MasterLeagueLoopHooks.onSaveAll(ml)
                        setBanner("Renewed ${player.name} for $renewDraftYears yrs")
                        mode = 3
                        renewPlayer = null
                    } else {
                        setBanner("Not enough budget to renew ${player.name}")
                    }
                }
                "cancel" -> { mode = 3; renewPlayer = null }
            }
        }
    }

    private fun openNegotiation(player: Player, fromTeam: Team, type: TransferType, isFreeAgent: Boolean) {
        val ml = game.masterLeague ?: return
        val offer = ml.startNegotiation(player, fromTeam, type) ?: return
        activeOffer = offer
        isFreeAgentNegotiation = isFreeAgent
        isLoanMode = type == TransferType.LOAN
        buyClauseEnabled = false
        val ask = effectiveAskingPrice(ml, player, fromTeam)
        draftFee = if (offer.fee > 0) offer.fee.toLong() else ask
        draftWage = if (offer.wage > 0) offer.wage.toLong() else effectiveDemandedWage(ml, player, ml.playerTeam, fromTeam)
        draftYears = if (offer.years > 0) offer.years else 3
        negotiationReturnMode = if (isFreeAgent) 7 else 0
        mode = 1
        scroll.reset()
    }

    private fun openNegotiationFromOffer(offer: TransferOffer) {
        val ml = game.masterLeague ?: return
        activeOffer = offer
        isLoanMode = offer.type == TransferType.LOAN
        val ask = effectiveAskingPrice(ml, offer.player, offer.fromTeam)
        draftFee = if (offer.fee > 0) offer.fee.toLong() else ask
        draftWage = if (offer.wage > 0) offer.wage.toLong() else effectiveDemandedWage(ml, offer.player, offer.toTeam, offer.fromTeam)
        draftYears = if (offer.years > 0) offer.years else 3
        negotiationReturnMode = 6
        mode = 1
        scroll.reset()
    }

    private fun openRenewal(player: Player) {
        val ml = game.masterLeague ?: return
        renewPlayer = player
        renewDraftWage = max(ml.playerWage(player).toLong(), effectiveDemandedWage(ml, player, ml.playerTeam, ml.playerTeam) / 2L)
        renewDraftYears = (ml.contractYears[player.name] ?: 2).coerceAtLeast(3)
        mode = 5
        scroll.reset()
    }

    private fun handleBack() {
        when (mode) {
            1 -> { mode = negotiationReturnMode; activeOffer = null; scroll.reset() }
            5 -> { mode = 3; renewPlayer = null; scroll.reset() }
            6 -> { mode = 0; scroll.reset() }
            9 -> { mode = 8; priceEditPlayer = null; scroll.reset() }
            10 -> { mode = 2; activeIncomingCounter = null; scroll.reset() }
            else -> {
                game.masterLeague?.let {
                    syncGameReferences(it)
                    MasterLeagueLoopHooks.onSaveAll(it)
                    MasterLeagueCalendarOps.save(it)
                }
                game.setScreen(MasterLeagueScreen(game))
            }
        }
    }

    override fun render(delta: Float) {
        scroll.update(delta)
        if (statusBannerTimer > 0f) {
            statusBannerTimer = (statusBannerTimer - delta).coerceAtLeast(0f)
            if (statusBannerTimer == 0f) statusBannerText = ""
        }

        Gdx.gl.glClearColor(Palette.BG_DARK.r, Palette.BG_DARK.g, Palette.BG_DARK.b, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight

        val ml = game.masterLeague ?: run {
            game.setScreen(MasterLeagueScreen(game))
            return
        }

        tabRects.clear(); chipRects.clear(); playerRects.clear(); freeAgentRects.clear()
        mySquadPriceRects.clear(); mySquadListRects.clear(); offerRects.clear(); queuedCommitRects.clear()
        incomingAcceptRects.clear(); incomingAdvanceRects.clear(); incomingRejectRects.clear()
        contractRects.clear()

        backRect.set(16f, h - headerH + 8f, 56f, 54f)
        val tabsY = h - headerH - 10f - 44f
        val tabsH = 44f
        val tabGap = 6f
        val tabW = (w - margin * 2f - tabGap * (tabNames.size - 1)) / tabNames.size
        tabNames.forEachIndexed { i, _ ->
            val x = margin + i * (tabW + tabGap)
            tabRects.add(Rectangle(x, tabsY, tabW, tabsH) to i)
        }

        val infoY = tabsY - 12f - 44f
        val infoH = 44f
        val contentTop = infoY - 8f
        val contentBottom = 20f

        var contentH = 0f
        var visibleH = 1f
        var trackTop = contentBottom
        val trackBottom = contentBottom

        when (mode) {
            0 -> {
                val listTop = contentTop - 32f - 8f - 32f - 8f
                contentH = allPlayers().size * 68f
                visibleH = (listTop - contentBottom).coerceAtLeast(1f)
                trackTop = listTop
            }
            2 -> {
                contentH = ml.pendingIncomingOffers().size * 110f
                visibleH = (contentTop - contentBottom).coerceAtLeast(1f)
                trackTop = contentTop
            }
            3 -> {
                contentH = ml.playerTeam.players.size * 68f
                visibleH = (contentTop - contentBottom).coerceAtLeast(1f)
                trackTop = contentTop
            }
            4 -> {
                contentH = ml.transferLog.size * 60f
                visibleH = (contentTop - contentBottom).coerceAtLeast(1f)
                trackTop = contentTop
            }
            6 -> {
                val queuedSize = MasterLeagueCalendarOps.stateFor(ml).negotiations.size
                contentH = max(queuedSize, ml.activeOffers().size) * 100f
                visibleH = (contentTop - contentBottom).coerceAtLeast(1f)
                trackTop = contentTop
            }
            7 -> {
                contentH = ml.freeAgents.size * 68f
                visibleH = (contentTop - contentBottom).coerceAtLeast(1f)
                trackTop = contentTop
            }
            8 -> {
                contentH = ml.playerTeam.players.size * 68f
                visibleH = (contentTop - contentBottom).coerceAtLeast(1f)
                trackTop = contentTop
            }
        }
        scroll.maxOffset = max(0f, contentH - visibleH)
        scroll.offset = scroll.offset.coerceIn(0f, scroll.maxOffset)
        val showScroll = scroll.maxOffset > 0f

        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        game.shapes.color = Palette.BG_DARK
        game.shapes.rect(0f, 0f, w, h)

        Ui.roundedRectBordered(game.shapes, margin, infoY, w - margin * 2f, infoH, 10f, Palette.SURFACE, Palette.BORDER, 2f)
        Ui.roundedRectFilled(game.shapes, margin + 6f, infoY + 8f, 6f, infoH - 16f, 3f, Palette.ACCENT_GOLD)

        tabRects.forEach { (rect, idx) ->
            val sel = idx == tabForMode(mode)
            val isPressed = pressedKey == "tab:$idx"
            val bg = when {
                sel && isPressed -> Color(0.18f, 0.48f, 0.82f, 1f)
                sel -> Color(0.24f, 0.60f, 0.98f, 1f)
                isPressed -> Palette.SURFACE.cpy().lerp(Color.BLACK, 0.2f)
                else -> Palette.SURFACE
            }
            val border = if (sel) Color(1f, 1f, 1f, 0.5f) else Palette.BORDER
            Ui.roundedRectBordered(game.shapes, rect.x, rect.y, rect.width, rect.height, 10f, bg, border, 2f)
        }

        when (mode) {
            0 -> drawBrowseShapes(w, contentTop, contentBottom)
            1 -> drawNegotiationShapes(w, contentTop, contentBottom)
            2 -> drawIncomingShapes(ml, w, contentTop, contentBottom)
            3 -> drawContractsShapes(ml, w, contentTop, contentBottom)
            4 -> drawLogShapes(ml, w, contentTop, contentBottom)
            5 -> drawRenewalShapes(w, contentTop, contentBottom)
            6 -> drawOffersShapes(ml, w, contentTop, contentBottom)
            7 -> drawFreeAgentsShapes(ml, w, contentTop, contentBottom)
            8 -> drawMySquadShapes(ml, w, contentTop, contentBottom)
            9 -> drawPriceEditShapes(w, contentTop)
            10 -> drawIncomingCounterShapes(w, contentTop)
        }

        if (showScroll) {
            val trackX = w - 12f; val trackW = 5f
            val trackH = (trackTop - trackBottom).coerceAtLeast(1f)
            val ratio = (visibleH / contentH).coerceIn(0.05f, 1f)
            val thumbH = (trackH * ratio).coerceAtLeast(28f)
            val travel = (trackH - thumbH).coerceAtLeast(1f)
            val scrollRatio = if (scroll.maxOffset > 0f) scroll.offset / scroll.maxOffset else 0f
            val thumbY = trackTop - thumbH - travel * scrollRatio.coerceIn(0f, 1f)
            Ui.roundedRectFilled(game.shapes, trackX, trackBottom, trackW, trackH, trackW / 2f, Color(1f, 1f, 1f, 0.10f))
            Ui.roundedRectFilled(game.shapes, trackX, thumbY, trackW, thumbH, trackW / 2f, Color(0.4f, 0.7f, 0.95f, 0.85f))
        }

        if (statusBannerText.isNotBlank()) {
            Ui.roundedRectBordered(game.shapes, margin + 120f, contentBottom, w - margin * 2f - 240f, 34f, 8f,
                Color(0.08f, 0.13f, 0.22f, 0.96f), Palette.ACCENT_GOLD, 1.5f)
        }

        game.shapes.color = Color(0.03f, 0.05f, 0.09f, 0.96f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        game.shapes.color = Palette.ACCENT_GOLD
        game.shapes.rect(0f, h - headerH - 2f, w, 2f)
        val backBg = if (pressedKey == "back") Palette.SURFACE_HI.cpy().lerp(Color.BLACK, 0.2f) else Palette.SURFACE
        Ui.roundedRectBordered(game.shapes, backRect.x, backRect.y, backRect.width, backRect.height, 10f, backBg, Palette.BORDER, 2f)

        game.shapes.end()

        game.batch.projectionMatrix = proj
        game.batch.begin()

        val pendingCount = MasterLeagueCalendarOps.stateFor(ml).negotiations.count { it.status == CalendarNegStatus.PENDING }

        drawCentered("TRANSFERS", w / 2f, h - headerH / 2f, 1.7f, Palette.TEXT_PRIMARY)
        drawCentered("<", backRect.x + backRect.width / 2f, backRect.y + backRect.height / 2f, 1.4f, Palette.TEXT_PRIMARY)

        drawLeft("BUDGET: $${"%,d".format(ml.budget)}", margin + 22f, infoY + infoH / 2f, 0.9f, Palette.TEXT_PRIMARY)
        drawCentered("QUEUE: $pendingCount PENDING", w / 2f, infoY + infoH / 2f, 0.85f, Palette.ACCENT_GOLD)
        val winColor = when (ml.currentWindow) {
            TransferWindow.SUMMER -> Color(0.35f, 0.85f, 0.45f, 1f)
            TransferWindow.WINTER -> Color(0.28f, 0.62f, 1f, 1f)
            TransferWindow.CLOSED -> Color(0.9f, 0.35f, 0.35f, 1f)
        }
        drawRight(ml.currentWindow.label.uppercase(), w - margin - 20f, infoY + infoH / 2f, 0.9f, winColor)

        tabRects.forEach { (rect, idx) ->
            val label = tabNames[idx]
            val count = when (idx) {
                1 -> ml.freeAgents.size
                3 -> max(ml.activeOffers().size, pendingCount)
                4 -> ml.pendingIncomingOffers().size
                5 -> ml.expiringContracts().size
                else -> 0
            }
            val finalLabel = if (count > 0) "$label ($count)" else label
            drawCentered(fitText(finalLabel, rect.width - 6f, 0.70f), rect.x + rect.width / 2f, rect.y + rect.height / 2f, 0.70f, Palette.TEXT_PRIMARY)
        }

        when (mode) {
            0 -> drawBrowseText(ml, w, contentTop, contentBottom)
            1 -> drawNegotiationText(ml, w, contentTop, contentBottom)
            2 -> drawIncomingText(w, contentTop, contentBottom)
            3 -> drawContractsText(ml, w, contentTop, contentBottom)
            4 -> drawLogText(ml, w, contentTop, contentBottom)
            5 -> drawRenewalText(w, contentTop, contentBottom)
            6 -> drawOffersText(ml, w, contentTop, contentBottom)
            7 -> drawFreeAgentsText(ml, w, contentTop, contentBottom)
            8 -> drawMySquadText(ml, w, contentTop, contentBottom)
            9 -> drawPriceEditText(w, contentTop)
            10 -> drawIncomingCounterText(w, contentTop)
        }

        if (statusBannerText.isNotBlank()) {
            drawCentered(fitText(statusBannerText, w - margin * 2f - 260f, 0.84f), w / 2f, contentBottom + 17f, 0.84f, Palette.ACCENT_GOLD)
        }

        game.font.data.setScale(1f)
        game.font.color.set(Color.WHITE)
        game.batch.end()
        Gdx.gl.glDisable(GL20.GL_BLEND)
    }

    private fun drawBrowseShapes(w: Float, contentTop: Float, contentBottom: Float) {
        val chipRow1Y = contentTop - 32f
        val chipRow2Y = chipRow1Y - 8f - 32f
        val leagues = leagueChips()
        val pos = posChips()
        val chipGap = 6f
        val lChipW = (w - margin * 2f - chipGap * (leagues.size - 1)) / leagues.size
        leagues.forEachIndexed { i, lg ->
            val x = margin + i * (lChipW + chipGap)
            val rect = Rectangle(x, chipRow1Y, lChipW, 32f)
            chipRects.add(rect to "L:$lg")
            val sel = lg == selectedLeague
            Ui.roundedRectBordered(game.shapes, x, chipRow1Y, lChipW, 32f, 8f,
                if (sel) Color(0.24f, 0.60f, 0.98f, 1f) else Palette.SURFACE,
                if (sel) Color(1f, 1f, 1f, 0.5f) else Palette.BORDER, 1.5f)
        }
        val pChipW = (w - margin * 2f - chipGap * (pos.size - 1)) / pos.size
        pos.forEachIndexed { i, pg ->
            val x = margin + i * (pChipW + chipGap)
            val rect = Rectangle(x, chipRow2Y, pChipW, 32f)
            chipRects.add(rect to "P:$pg")
            val sel = pg == selectedPos
            Ui.roundedRectBordered(game.shapes, x, chipRow2Y, pChipW, 32f, 8f,
                if (sel) Color(0.24f, 0.60f, 0.98f, 1f) else Palette.SURFACE,
                if (sel) Color(1f, 1f, 1f, 0.5f) else Palette.BORDER, 1.5f)
        }
        val listTop = chipRow2Y - 8f
        allPlayers().forEachIndexed { i, pair ->
            val y = listTop - 68f - i * 68f + scroll.offset
            if (y + 64f < contentBottom || y > listTop) return@forEachIndexed
            val (p, t) = pair
            playerRects.add(Rectangle(margin, y, w - margin * 2f, 64f) to (p to t))
            Ui.roundedRectBordered(game.shapes, margin, y, w - margin * 2f, 64f, 10f, Palette.SURFACE, Palette.BORDER, 1.5f)
            Ui.roundedRectFilled(game.shapes, margin + 4f, y + 6f, 6f, 52f, 3f, posColor(p.position))
            drawRatingPill(w - margin - 24f - 52f, y + 18f, p.rating)
        }
    }

    private fun drawBrowseText(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        val chipRow1Y = contentTop - 32f
        val chipRow2Y = chipRow1Y - 8f - 32f
        chipRects.forEach { (rect, chip) ->
            drawCentered(fitText(chip.removePrefix("L:").removePrefix("P:"), rect.width - 6f, 0.78f),
                rect.x + rect.width / 2f, rect.y + rect.height / 2f, 0.78f, Palette.TEXT_PRIMARY)
        }
        val listTop = chipRow2Y - 8f
        allPlayers().forEachIndexed { i, pair ->
            val y = listTop - 68f - i * 68f + scroll.offset
            if (y + 64f < contentBottom || y > listTop) return@forEachIndexed
            val (p, t) = pair
            val cy = y + 32f
            drawLeft(fitText(p.name, w - 540f, 1.05f), margin + 20f, cy + 12f, 1.05f, Palette.TEXT_PRIMARY)
            drawLeft("${p.position}  ·  Age ${p.age}  ·  ${t.short}  ·  ${t.name}", margin + 20f, cy - 14f, 0.72f, Palette.TEXT_MUTED)
            val asking = effectiveAskingPrice(ml, p, t)
            val wage = effectiveDemandedWage(ml, p, ml.playerTeam, t)
            drawRight("$${"%,d".format(asking)}", w - margin - 90f, cy + 10f, 0.95f, Palette.ACCENT_GOLD)
            drawRight("$${"%,d".format(wage)}/wk", w - margin - 90f, cy - 14f, 0.72f, Palette.TEXT_MUTED)
            drawCentered("${p.rating}", w - margin - 24f - 26f, cy, 1.0f, Color.WHITE)
        }
    }

    private fun drawFreeAgentsShapes(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        ml.freeAgents.forEachIndexed { i, fa ->
            val y = contentTop - 68f - i * 68f + scroll.offset
            if (y + 64f < contentBottom || y > contentTop) return@forEachIndexed
            freeAgentRects.add(Rectangle(margin, y, w - margin * 2f, 64f) to fa)
            Ui.roundedRectBordered(game.shapes, margin, y, w - margin * 2f, 64f, 10f, Palette.SURFACE, Palette.BORDER, 1.5f)
            Ui.roundedRectFilled(game.shapes, margin + 4f, y + 6f, 6f, 52f, 3f, Color(0.35f, 0.85f, 0.45f, 1f))
            drawRatingPill(w - margin - 24f - 52f, y + 18f, fa.rating)
        }
    }

    private fun drawFreeAgentsText(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        if (ml.freeAgents.isEmpty()) {
            drawCentered("NO FREE AGENTS AVAILABLE", w / 2f, contentTop - 100f, 1.1f, Palette.TEXT_MUTED)
            return
        }
        ml.freeAgents.forEachIndexed { i, fa ->
            val y = contentTop - 68f - i * 68f + scroll.offset
            if (y + 64f < contentBottom || y > contentTop) return@forEachIndexed
            val cy = y + 32f
            val wage = effectiveDemandedWage(ml, fa, ml.playerTeam, ml.playerTeam)
            drawLeft(fitText(fa.name, w - 540f, 1.05f), margin + 20f, cy + 12f, 1.05f, Palette.TEXT_PRIMARY)
            drawLeft("${fa.position}  ·  Age ${fa.age}  ·  FREE AGENT", margin + 20f, cy - 14f, 0.72f, Color(0.35f, 0.85f, 0.45f, 1f))
            drawRight("$${"%,d".format(wage)}/wk · TAP TO QUEUE", w - margin - 90f, cy, 0.78f, Palette.ACCENT_GOLD)
            drawCentered("${fa.rating}", w - margin - 24f - 26f, cy, 1.0f, Color.WHITE)
        }
    }

    private fun drawMySquadShapes(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        ml.playerTeam.players.sortedByDescending { it.rating }.forEachIndexed { i, p ->
            val y = contentTop - 68f - i * 68f + scroll.offset
            if (y + 64f < contentBottom || y > contentTop) return@forEachIndexed
            val key = playerKey(p, ml.playerTeam.name)
            val ask = effectiveAskingPrice(ml, p, ml.playerTeam)
            val listed = ml.listedPlayers.contains(key)
            Ui.roundedRectBordered(game.shapes, margin, y, w - margin * 2f, 64f, 10f, Palette.SURFACE, Palette.BORDER, 1.5f)
            Ui.roundedRectFilled(game.shapes, margin + 4f, y + 6f, 6f, 52f, 3f, if (listed) Color(0.35f, 0.85f, 0.45f, 1f) else posColor(p.position))
            val listRect = Rectangle(w - margin - 130f, y + 14f, 114f, 36f)
            val priceRect = Rectangle(w - margin - 285f, y + 14f, 145f, 36f)
            mySquadListRects.add(listRect to p)
            mySquadPriceRects.add(priceRect to (p to ask))
            Ui.roundedRectBordered(game.shapes, listRect.x, listRect.y, listRect.width, listRect.height, 8f,
                if (listed) Color(0.20f, 0.62f, 0.30f, 1f) else Color(0.24f, 0.30f, 0.40f, 1f), Palette.BORDER, 1.2f)
            Ui.roundedRectBordered(game.shapes, priceRect.x, priceRect.y, priceRect.width, priceRect.height, 8f,
                Color(0.16f, 0.22f, 0.34f, 1f), Palette.ACCENT_GOLD, 1.2f)
        }
    }

    private fun drawMySquadText(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        ml.playerTeam.players.sortedByDescending { it.rating }.forEachIndexed { i, p ->
            val y = contentTop - 68f - i * 68f + scroll.offset
            if (y + 64f < contentBottom || y > contentTop) return@forEachIndexed
            val cy = y + 32f
            val key = playerKey(p, ml.playerTeam.name)
            val ask = effectiveAskingPrice(ml, p, ml.playerTeam)
            val listed = ml.listedPlayers.contains(key)
            drawLeft(fitText(p.name, w - 580f, 1.02f), margin + 20f, cy + 12f, 1.02f, Palette.TEXT_PRIMARY)
            drawLeft("${p.position}  ·  ${p.rating} OVR  ·  Age ${p.age}", margin + 20f, cy - 14f, 0.72f, Palette.TEXT_MUTED)
            val priceRect = Rectangle(w - margin - 285f, y + 14f, 145f, 36f)
            val listRect = Rectangle(w - margin - 130f, y + 14f, 114f, 36f)
            drawCentered(fitText("$${"%,d".format(ask)}", priceRect.width - 8f, 0.72f), priceRect.x + priceRect.width / 2f, priceRect.y + priceRect.height / 2f, 0.72f, Palette.ACCENT_GOLD)
            drawCentered(if (listed) "ON MARKET" else "LIST", listRect.x + listRect.width / 2f, listRect.y + listRect.height / 2f, 0.72f, Palette.TEXT_PRIMARY)
        }
    }

    private fun drawPriceEditShapes(w: Float, contentTop: Float) {
        val player = priceEditPlayer ?: return
        val pad = 16f; val cardH = 110f; val cardY = contentTop - cardH
        Ui.roundedRectBordered(game.shapes, margin, cardY, w - margin * 2f, cardH, 14f, Palette.SURFACE, Palette.BORDER, 2f)
        val rowY = cardY - 96f; val btnSize = 62f
        editPriceMinusBig.set(margin + pad, rowY, btnSize * 1.4f, btnSize)
        editPriceMinus.set(margin + pad + btnSize * 1.4f + 10f, rowY, btnSize, btnSize)
        editPricePlus.set(w - margin - pad - btnSize * 2.4f - 10f, rowY, btnSize, btnSize)
        editPricePlusBig.set(w - margin - pad - btnSize * 1.4f, rowY, btnSize * 1.4f, btnSize)
        drawMiniButton(editPriceMinusBig, pressedKey == "pMinusBig")
        drawMiniButton(editPriceMinus, pressedKey == "pMinus")
        drawMiniButton(editPricePlus, pressedKey == "pPlus")
        drawMiniButton(editPricePlusBig, pressedKey == "pPlusBig")
        editPriceSaveBtn.set(margin + pad, rowY - 104f, (w - margin * 2f - pad * 3f) / 2f, 64f)
        editPriceCancelBtn.set(editPriceSaveBtn.x + editPriceSaveBtn.width + pad, rowY - 104f, editPriceSaveBtn.width, 64f)
        Ui.roundedRectBordered(game.shapes, editPriceSaveBtn.x, editPriceSaveBtn.y, editPriceSaveBtn.width, editPriceSaveBtn.height, 12f, Color(0.24f, 0.76f, 0.34f, 1f), Palette.BORDER, 2f)
        Ui.roundedRectBordered(game.shapes, editPriceCancelBtn.x, editPriceCancelBtn.y, editPriceCancelBtn.width, editPriceCancelBtn.height, 12f, Color(0.55f, 0.20f, 0.20f, 1f), Palette.BORDER, 2f)
    }

    private fun drawPriceEditText(w: Float, contentTop: Float) {
        val player = priceEditPlayer ?: return
        val cardH = 110f; val cardY = contentTop - cardH; val rowY = cardY - 96f
        drawLeft(fitText(player.name, w - 300f, 1.35f), margin + 26f, cardY + 74f, 1.35f, Palette.TEXT_PRIMARY)
        drawLeft("${player.position}  ·  ${player.rating} OVR", margin + 26f, cardY + 38f, 0.85f, Palette.ACCENT_GOLD)
        drawCentered("$${"%,d".format(draftAskingPrice)}", w / 2f, rowY + 31f, 1.45f, Palette.ACCENT_GOLD)
        drawCentered("-25M", editPriceMinusBig.x + editPriceMinusBig.width / 2f, rowY + 31f, 0.78f, Palette.TEXT_PRIMARY)
        drawCentered("-5M", editPriceMinus.x + editPriceMinus.width / 2f, rowY + 31f, 0.78f, Palette.TEXT_PRIMARY)
        drawCentered("+5M", editPricePlus.x + editPricePlus.width / 2f, rowY + 31f, 0.78f, Palette.TEXT_PRIMARY)
        drawCentered("+25M", editPricePlusBig.x + editPricePlusBig.width / 2f, rowY + 31f, 0.78f, Palette.TEXT_PRIMARY)
        drawCentered("SAVE ASKING PRICE", editPriceSaveBtn.x + editPriceSaveBtn.width / 2f, editPriceSaveBtn.y + 32f, 1.0f, Palette.TEXT_PRIMARY)
        drawCentered("CANCEL", editPriceCancelBtn.x + editPriceCancelBtn.width / 2f, editPriceCancelBtn.y + 32f, 1.0f, Palette.TEXT_PRIMARY)
    }

    private fun clearNegotiationRects() {
        feeMinusBig.set(0f, 0f, 0f, 0f); feeMinus.set(0f, 0f, 0f, 0f); feePlus.set(0f, 0f, 0f, 0f); feePlusBig.set(0f, 0f, 0f, 0f)
        bidBtn.set(0f, 0f, 0f, 0f); acceptCounterBtn.set(0f, 0f, 0f, 0f)
        loanToggleBtn.set(0f, 0f, 0f, 0f); loanDurationBtn.set(0f, 0f, 0f, 0f); buyClauseToggleBtn.set(0f, 0f, 0f, 0f)
        wageMinus.set(0f, 0f, 0f, 0f); wagePlus.set(0f, 0f, 0f, 0f); yearsMinus.set(0f, 0f, 0f, 0f); yearsPlus.set(0f, 0f, 0f, 0f)
        submitContractBtn.set(0f, 0f, 0f, 0f); finalizeBtn.set(0f, 0f, 0f, 0f); cancelBtn.set(0f, 0f, 0f, 0f)
    }

    private fun drawNegotiationShapes(w: Float, contentTop: Float, contentBottom: Float) {
        clearNegotiationRects()
        val offer = activeOffer ?: return
        val pad = 16f; val cardH = 110f; val cardY = contentTop - cardH
        Ui.roundedRectBordered(game.shapes, margin, cardY, w - margin * 2f, cardH, 14f, Palette.SURFACE, Palette.BORDER, 2f)

        var y = cardY - 56f
        if (offer.status != NegotiationStatus.COMPLETED && offer.status != NegotiationStatus.CANCELLED) {
            loanToggleBtn.set(margin + pad, y, 180f, 44f)
            Ui.roundedRectBordered(game.shapes, loanToggleBtn.x, loanToggleBtn.y, 180f, 44f, 8f,
                if (isLoanMode) Color(0.28f, 0.62f, 1f, 1f) else Color(0.28f, 0.42f, 0.58f, 1f), Palette.BORDER, 1.5f)
            if (isLoanMode) {
                loanDurationBtn.set(margin + pad + 192f, y, 180f, 44f)
                Ui.roundedRectBordered(game.shapes, loanDurationBtn.x, loanDurationBtn.y, 180f, 44f, 8f,
                    Color(0.22f, 0.48f, 0.72f, 1f), Palette.ACCENT_GOLD, 1.5f)
                buyClauseToggleBtn.set(margin + pad + 384f, y, 220f, 44f)
                Ui.roundedRectBordered(game.shapes, buyClauseToggleBtn.x, buyClauseToggleBtn.y, 220f, 44f, 8f,
                    if (buyClauseEnabled) Color(0.24f, 0.76f, 0.34f, 1f) else Color(0.24f, 0.30f, 0.40f, 1f), Palette.BORDER, 1.5f)
            }
            y -= 64f
        }

        val btnSize = 54f
        if (!isLoanMode) {
            feeMinusBig.set(margin + pad, y, btnSize * 1.4f, btnSize)
            feeMinus.set(margin + pad + btnSize * 1.4f + 8f, y, btnSize, btnSize)
            feePlus.set(w - margin - pad - btnSize * 2.4f - 8f, y, btnSize, btnSize)
            feePlusBig.set(w - margin - pad - btnSize * 1.4f, y, btnSize * 1.4f, btnSize)
            drawMiniButton(feeMinusBig, pressedKey == "feeMinusBig")
            drawMiniButton(feeMinus, pressedKey == "feeMinus")
            drawMiniButton(feePlus, pressedKey == "feePlus")
            drawMiniButton(feePlusBig, pressedKey == "feePlusBig")
            y -= 72f
        }

        val halfW = (w - margin * 2f - pad * 3f) / 2f
        bidBtn.set(margin + pad, y, halfW, 58f)
        submitContractBtn.set(bidBtn.x + halfW + pad, y, halfW, 58f)
        Ui.roundedRectBordered(game.shapes, bidBtn.x, bidBtn.y, bidBtn.width, bidBtn.height, 12f, Color(0.24f, 0.76f, 0.34f, 1f), Palette.BORDER, 2f)
        Ui.roundedRectBordered(game.shapes, submitContractBtn.x, submitContractBtn.y, submitContractBtn.width, submitContractBtn.height, 12f, Color(0.24f, 0.60f, 0.98f, 1f), Palette.ACCENT_GOLD, 2f)

        y -= 68f
        finalizeBtn.set(margin + pad, y, w - margin * 2f - pad * 2f, 56f)
        Ui.roundedRectBordered(game.shapes, finalizeBtn.x, finalizeBtn.y, finalizeBtn.width, finalizeBtn.height, 12f, Palette.ACCENT_GOLD, Palette.BORDER, 2f)

        cancelBtn.set(margin + pad, contentBottom + 12f, w - margin * 2f - pad * 2f, 52f)
        Ui.roundedRectBordered(game.shapes, cancelBtn.x, cancelBtn.y, cancelBtn.width, cancelBtn.height, 12f, Color(0.55f, 0.20f, 0.20f, 1f), Palette.BORDER, 2f)
    }

    private fun drawNegotiationText(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        val offer = activeOffer ?: return
        val cardH = 110f; val cardY = contentTop - cardH
        val ask = effectiveAskingPrice(ml, offer.player, offer.fromTeam)
        drawLeft(fitText(offer.player.name, w - 400f, 1.35f), margin + 26f, cardY + 72f, 1.35f, Palette.TEXT_PRIMARY)
        drawLeft("${offer.player.position}  ·  ${offer.fromTeam.name}  ·  Ask $${"%,d".format(ask)}", margin + 26f, cardY + 34f, 0.85f, Palette.ACCENT_GOLD)

        if (loanToggleBtn.width > 0f) {
            drawCentered(if (isLoanMode) "LOAN MODE" else "PERMANENT", loanToggleBtn.x + 90f, loanToggleBtn.y + 22f, 0.82f, Palette.TEXT_PRIMARY)
            if (isLoanMode) {
                drawCentered(loanDuration.label.uppercase(), loanDurationBtn.x + 90f, loanDurationBtn.y + 22f, 0.82f, Palette.ACCENT_GOLD)
                drawCentered(if (buyClauseEnabled) "BUY CLAUSE: ON" else "BUY CLAUSE: OFF", buyClauseToggleBtn.x + 110f, buyClauseToggleBtn.y + 22f, 0.80f, Palette.TEXT_PRIMARY)
            }
        }

        var y = cardY - 56f
        if (loanToggleBtn.width > 0f) y -= 64f
        if (!isLoanMode) {
            drawCentered("$${"%,d".format(draftFee)}", w / 2f, y + 27f, 1.35f, Palette.ACCENT_GOLD)
            drawCentered("-25M", feeMinusBig.x + feeMinusBig.width / 2f, y + 27f, 0.76f, Palette.TEXT_PRIMARY)
            drawCentered("-5M", feeMinus.x + feeMinus.width / 2f, y + 27f, 0.76f, Palette.TEXT_PRIMARY)
            drawCentered("+5M", feePlus.x + feePlus.width / 2f, y + 27f, 0.76f, Palette.TEXT_PRIMARY)
            drawCentered("+25M", feePlusBig.x + feePlusBig.width / 2f, y + 27f, 0.76f, Palette.TEXT_PRIMARY)
            y -= 72f
        }
        drawCentered(if (isLoanMode) "QUEUE LOAN (2D)" else "QUEUE BID (2D)", bidBtn.x + bidBtn.width / 2f, y + 29f, 0.95f, Palette.TEXT_PRIMARY)
        drawCentered("OFFER WAGE $${"%,d".format(draftWage)}/wk", submitContractBtn.x + submitContractBtn.width / 2f, y + 29f, 0.88f, Palette.TEXT_PRIMARY)
        drawCentered("FINALIZE & SIGN TO SQUAD", finalizeBtn.x + finalizeBtn.width / 2f, finalizeBtn.y + 28f, 1.0f, Color(0.08f, 0.10f, 0.14f, 1f))
        if (offer.message.isNotBlank()) drawCentered(fitText(offer.message, w - 80f, 0.9f), w / 2f, contentBottom + 86f, 0.9f, Palette.ACCENT_GOLD)
        drawCentered("CANCEL / BACK", w / 2f, cancelBtn.y + 26f, 1.0f, Palette.TEXT_PRIMARY)
    }

    private fun drawIncomingShapes(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        ml.pendingIncomingOffers().forEachIndexed { i, offer ->
            val y = contentTop - 110f - i * 110f + scroll.offset
            if (y + 100f < contentBottom || y > contentTop) return@forEachIndexed
            Ui.roundedRectBordered(game.shapes, margin, y, w - margin * 2f, 100f, 12f, Palette.SURFACE, Palette.BORDER, 1.5f)
            val btnW = 150f
            val acceptRect = Rectangle(w - margin - 12f - btnW * 3f - 16f, y + 30f, btnW, 40f)
            val advanceRect = Rectangle(w - margin - 12f - btnW * 2f - 8f, y + 30f, btnW, 40f)
            val rejectRect = Rectangle(w - margin - 12f - btnW, y + 30f, btnW, 40f)
            incomingAcceptRects.add(acceptRect to offer)
            incomingAdvanceRects.add(advanceRect to offer)
            incomingRejectRects.add(rejectRect to offer)
            Ui.roundedRectBordered(game.shapes, acceptRect.x, acceptRect.y, btnW, 40f, 8f, Color(0.24f, 0.76f, 0.34f, 1f), Palette.BORDER, 1.2f)
            Ui.roundedRectBordered(game.shapes, advanceRect.x, advanceRect.y, btnW, 40f, 8f, Color(0.24f, 0.60f, 0.98f, 1f), Palette.ACCENT_GOLD, 1.2f)
            Ui.roundedRectBordered(game.shapes, rejectRect.x, rejectRect.y, btnW, 40f, 8f, Color(0.55f, 0.20f, 0.20f, 1f), Palette.BORDER, 1.2f)
        }
    }

    private fun drawIncomingText(w: Float, contentTop: Float, contentBottom: Float) {
        val offers = game.masterLeague?.pendingIncomingOffers().orEmpty()
        if (offers.isEmpty()) {
            drawCentered("NO INCOMING OFFERS", w / 2f, contentTop - 100f, 1.1f, Palette.TEXT_MUTED)
            return
        }
        offers.forEachIndexed { i, offer ->
            val y = contentTop - 110f - i * 110f + scroll.offset
            if (y + 100f < contentBottom || y > contentTop) return@forEachIndexed
            drawLeft(fitText("${offer.fromTeam.name} -> ${offer.player.name}", w - 540f, 1.0f), margin + 22f, y + 66f, 1.0f, Palette.TEXT_PRIMARY)
            drawLeft("Bid: $${"%,d".format(offer.fee)}", margin + 22f, y + 32f, 0.92f, Palette.ACCENT_GOLD)
        }
        incomingAcceptRects.forEach { (r, _) -> drawCentered("ACCEPT", r.x + r.width / 2f, r.y + r.height / 2f, 0.85f, Palette.TEXT_PRIMARY) }
        incomingAdvanceRects.forEach { (r, _) -> drawCentered("COUNTER", r.x + r.width / 2f, r.y + r.height / 2f, 0.85f, Palette.TEXT_PRIMARY) }
        incomingRejectRects.forEach { (r, _) -> drawCentered("REJECT", r.x + r.width / 2f, r.y + r.height / 2f, 0.85f, Palette.TEXT_PRIMARY) }
    }

    private fun drawIncomingCounterShapes(w: Float, contentTop: Float) {
        val offer = activeIncomingCounter ?: return
        val pad = 16f; val cardH = 100f; val cardY = contentTop - cardH
        Ui.roundedRectBordered(game.shapes, margin, cardY, w - margin * 2f, cardH, 14f, Palette.SURFACE, Palette.BORDER, 2f)
        val rowY = cardY - 88f; val btnSize = 58f
        editPriceMinusBig.set(margin + pad, rowY, btnSize * 1.3f, btnSize)
        editPriceMinus.set(margin + pad + btnSize * 1.3f + 8f, rowY, btnSize, btnSize)
        editPricePlus.set(w - margin - pad - btnSize * 2.3f - 8f, rowY, btnSize, btnSize)
        editPricePlusBig.set(w - margin - pad - btnSize * 1.3f, rowY, btnSize * 1.3f, btnSize)
        drawMiniButton(editPriceMinusBig, pressedKey == "cMinusBig")
        drawMiniButton(editPriceMinus, pressedKey == "cMinus")
        drawMiniButton(editPricePlus, pressedKey == "cPlus")
        drawMiniButton(editPricePlusBig, pressedKey == "cPlusBig")
        counterSwapCycleBtn.set(margin + pad, rowY - 78f, w - margin * 2f - pad * 2f, 54f)
        Ui.roundedRectBordered(game.shapes, counterSwapCycleBtn.x, counterSwapCycleBtn.y, counterSwapCycleBtn.width, 54f, 10f, Color(0.18f, 0.28f, 0.44f, 1f), Palette.ACCENT_GOLD, 1.5f)
        counterSendBtn.set(margin + pad, counterSwapCycleBtn.y - 74f, (w - margin * 2f - pad * 3f) / 2f, 58f)
        counterCancelBtn.set(counterSendBtn.x + counterSendBtn.width + pad, counterSendBtn.y, counterSendBtn.width, 58f)
        Ui.roundedRectBordered(game.shapes, counterSendBtn.x, counterSendBtn.y, counterSendBtn.width, 58f, 10f, Color(0.24f, 0.76f, 0.34f, 1f), Palette.BORDER, 1.5f)
        Ui.roundedRectBordered(game.shapes, counterCancelBtn.x, counterCancelBtn.y, counterCancelBtn.width, 58f, 10f, Color(0.55f, 0.20f, 0.20f, 1f), Palette.BORDER, 1.5f)
    }

    private fun drawIncomingCounterText(w: Float, contentTop: Float) {
        val offer = activeIncomingCounter ?: return
        val cardH = 100f; val cardY = contentTop - cardH; val rowY = cardY - 88f
        drawLeft("COUNTER ${offer.fromTeam.name} FOR ${offer.player.name}", margin + 24f, cardY + 60f, 1.15f, Palette.TEXT_PRIMARY)
        drawCentered("$${"%,d".format(draftAskingPrice)}", w / 2f, rowY + 29f, 1.3f, Palette.ACCENT_GOLD)
        val swapText = if (counterSwapIndex in counterSwapCandidates.indices) "SWAP PLAYER: ${counterSwapCandidates[counterSwapIndex]}" else "SWAP PLAYER: NONE (TAP TO SELECT)"
        drawCentered(fitText(swapText, w - 80f, 0.9f), counterSwapCycleBtn.x + counterSwapCycleBtn.width / 2f, counterSwapCycleBtn.y + 27f, 0.9f, Palette.ACCENT_GOLD)
        drawCentered("QUEUE COUNTER (2D)", counterSendBtn.x + counterSendBtn.width / 2f, counterSendBtn.y + 29f, 1.0f, Palette.TEXT_PRIMARY)
        drawCentered("CANCEL", counterCancelBtn.x + counterCancelBtn.width / 2f, counterCancelBtn.y + 29f, 1.0f, Palette.TEXT_PRIMARY)
    }

    private fun drawOffersShapes(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        val queued = MasterLeagueCalendarOps.stateFor(ml).negotiations.asReversed()
        if (queued.isNotEmpty()) {
            queued.forEachIndexed { i, neg ->
                val y = contentTop - 100f - i * 100f + scroll.offset
                if (y + 96f < contentBottom || y > contentTop) return@forEachIndexed
                Ui.roundedRectBordered(game.shapes, margin, y, w - margin * 2f, 96f, 12f, Palette.SURFACE, Palette.BORDER, 1.5f)
                if (neg.status == CalendarNegStatus.ACCEPTED && neg.kind != CalendarNegKind.SELL_PLAYER) {
                    val commitRect = Rectangle(w - margin - 176f, y + 26f, 160f, 44f)
                    queuedCommitRects.add(commitRect to neg)
                    Ui.roundedRectBordered(game.shapes, commitRect.x, commitRect.y, commitRect.width, commitRect.height, 8f,
                        Color(0.24f, 0.76f, 0.34f, 1f), Palette.ACCENT_GOLD, 1.4f)
                }
            }
            return
        }
        val offers = ml.activeOffers()
        offers.forEachIndexed { i, offer ->
            val y = contentTop - 100f - i * 100f + scroll.offset
            if (y + 96f < contentBottom || y > contentTop) return@forEachIndexed
            offerRects.add(Rectangle(margin, y, w - margin * 2f, 96f) to offer)
            Ui.roundedRectBordered(game.shapes, margin, y, w - margin * 2f, 96f, 12f, Palette.SURFACE, Palette.BORDER, 1.5f)
        }
    }

    private fun drawOffersText(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        val queued = MasterLeagueCalendarOps.stateFor(ml).negotiations.asReversed()
        if (queued.isNotEmpty()) {
            queued.forEachIndexed { i, neg ->
                val y = contentTop - 100f - i * 100f + scroll.offset
                if (y + 96f < contentBottom || y > contentTop) return@forEachIndexed
                val statusLabel = if (neg.status == CalendarNegStatus.PENDING) {
                    "PENDING · ${neg.daysRemaining}d left"
                } else {
                    "${neg.status.name} · ${neg.resolutionNote}"
                }
                val col = when (neg.status) {
                    CalendarNegStatus.PENDING -> Palette.ACCENT_GOLD
                    CalendarNegStatus.ACCEPTED -> Color(0.35f, 0.85f, 0.45f, 1f)
                    else -> Color(0.92f, 0.35f, 0.35f, 1f)
                }
                drawLeft(fitText("${neg.playerName} (${neg.kind.name})", w - 420f, 1.05f), margin + 22f, y + 66f, 1.05f, Palette.TEXT_PRIMARY)
                drawLeft(fitText(statusLabel, w - 260f, 0.85f), margin + 22f, y + 32f, 0.85f, col)
                if (neg.status == CalendarNegStatus.ACCEPTED && neg.kind != CalendarNegKind.SELL_PLAYER) {
                    drawCentered("SIGN TO SQUAD", w - margin - 96f, y + 48f, 0.78f, Palette.TEXT_PRIMARY)
                }
            }
            return
        }
        val offers = ml.activeOffers()
        if (offers.isEmpty()) { drawCentered("NO OPEN NEGOTIATIONS", w / 2f, contentTop - 100f, 1.1f, Palette.TEXT_MUTED); return }
        offers.forEachIndexed { i, offer ->
            val y = contentTop - 100f - i * 100f + scroll.offset
            if (y + 96f < contentBottom || y > contentTop) return@forEachIndexed
            drawLeft(fitText(offer.player.name, w - 400f, 1.1f), margin + 22f, y + 66f, 1.1f, Palette.TEXT_PRIMARY)
            drawLeft("${offer.fromTeam.name}  ·  ${offer.status.label}", margin + 22f, y + 32f, 0.85f, Palette.ACCENT_GOLD)
        }
    }

    private fun drawContractsShapes(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        ml.playerTeam.players.sortedBy { ml.contractYears[it.name] ?: 99 }.forEachIndexed { i, p ->
            val y = contentTop - 68f - i * 68f + scroll.offset
            if (y + 64f < contentBottom || y > contentTop) return@forEachIndexed
            contractRects.add(Rectangle(margin, y, w - margin * 2f, 64f) to p)
            Ui.roundedRectBordered(game.shapes, margin, y, w - margin * 2f, 64f, 10f, Palette.SURFACE, Palette.BORDER, 1.5f)
        }
    }

    private fun drawContractsText(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        ml.playerTeam.players.sortedBy { ml.contractYears[it.name] ?: 99 }.forEachIndexed { i, p ->
            val y = contentTop - 68f - i * 68f + scroll.offset
            if (y + 64f < contentBottom || y > contentTop) return@forEachIndexed
            drawLeft(fitText(p.name, w - 400f, 1.05f), margin + 20f, y + 32f, 1.05f, Palette.TEXT_PRIMARY)
            drawRight("${ml.contractYears[p.name] ?: 2} yr · TAP TO RENEW", w - margin - 20f, y + 32f, 0.85f, Palette.ACCENT_GOLD)
        }
    }

    private fun drawRenewalShapes(w: Float, contentTop: Float, contentBottom: Float) {
        val player = renewPlayer ?: return
        val pad = 16f; val cardH = 110f; val cardY = contentTop - cardH
        Ui.roundedRectBordered(game.shapes, margin, cardY, w - margin * 2f, cardH, 14f, Palette.SURFACE, Palette.BORDER, 2f)
        var y = cardY - 76f; val btnSize = 56f
        renewWageMinus.set(margin + pad, y, btnSize, btnSize); renewWagePlus.set(w - margin - pad - btnSize, y, btnSize, btnSize)
        drawMiniButton(renewWageMinus, pressedKey == "wMinus"); drawMiniButton(renewWagePlus, pressedKey == "wPlus")
        y -= 74f
        renewYearsMinus.set(margin + pad, y, btnSize, btnSize); renewYearsPlus.set(w - margin - pad - btnSize, y, btnSize, btnSize)
        drawMiniButton(renewYearsMinus, pressedKey == "yMinus"); drawMiniButton(renewYearsPlus, pressedKey == "yPlus")
        y -= 82f
        renewSubmitBtn.set(margin + pad, y, w - margin * 2f - pad * 2f, 64f)
        Ui.roundedRectBordered(game.shapes, renewSubmitBtn.x, renewSubmitBtn.y, renewSubmitBtn.width, renewSubmitBtn.height, 12f, Color(0.24f, 0.76f, 0.34f, 1f), Palette.BORDER, 2f)
        renewCancelBtn.set(margin + pad, contentBottom + 12f, w - margin * 2f - pad * 2f, 52f)
        Ui.roundedRectBordered(game.shapes, renewCancelBtn.x, renewCancelBtn.y, renewCancelBtn.width, renewCancelBtn.height, 12f, Color(0.55f, 0.20f, 0.20f, 1f), Palette.BORDER, 2f)
    }

    private fun drawRenewalText(w: Float, contentTop: Float, contentBottom: Float) {
        val player = renewPlayer ?: return
        val cardH = 110f; val cardY = contentTop - cardH
        drawLeft(fitText(player.name, w - 300f, 1.35f), margin + 26f, cardY + 60f, 1.35f, Palette.TEXT_PRIMARY)
        var y = cardY - 76f
        drawCentered("WAGE $${"%,d".format(renewDraftWage)}/wk", w / 2f, y + 28f, 1.15f, Palette.ACCENT_GOLD)
        y -= 74f
        drawCentered("YEARS $renewDraftYears", w / 2f, y + 28f, 1.15f, Palette.TEXT_PRIMARY)
        drawCentered("SUBMIT RENEWAL", w / 2f, renewSubmitBtn.y + 32f, 1.15f, Palette.TEXT_PRIMARY)
        drawCentered("CANCEL", w / 2f, renewCancelBtn.y + 26f, 1.0f, Palette.TEXT_PRIMARY)
    }

    private fun drawLogShapes(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        ml.transferLog.reversed().forEachIndexed { i, _ ->
            val y = contentTop - 60f - i * 60f + scroll.offset
            if (y + 56f < contentBottom || y > contentTop) return@forEachIndexed
            Ui.roundedRectBordered(game.shapes, margin, y, w - margin * 2f, 56f, 10f, Palette.SURFACE, Palette.BORDER, 1.5f)
        }
    }

    private fun drawLogText(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        val log = ml.transferLog.reversed()
        if (log.isEmpty()) { drawCentered("NO TRANSFERS YET", w / 2f, contentTop - 100f, 1.1f, Palette.TEXT_MUTED); return }
        log.forEachIndexed { i, rec ->
            val y = contentTop - 60f - i * 60f + scroll.offset
            if (y + 56f < contentBottom || y > contentTop) return@forEachIndexed
            drawLeft(fitText("${rec.playerName} (${rec.fromTeam} -> ${rec.toTeam})", w - 260f, 0.95f), margin + 16f, y + 28f, 0.95f, Palette.TEXT_PRIMARY)
            drawRight("$${"%,d".format(rec.fee)}", w - margin - 16f, y + 28f, 0.95f, Palette.ACCENT_GOLD)
        }
    }

    private fun drawMiniButton(rect: Rectangle, pressed: Boolean) {
        Ui.roundedRectBordered(game.shapes, rect.x, rect.y, rect.width, rect.height, 10f,
            if (pressed) Color(0.14f, 0.42f, 0.62f, 1f) else Color(0.20f, 0.55f, 0.82f, 1f), Color(1f, 1f, 1f, 0.4f), 2f)
    }

    private fun drawRatingPill(x: Float, y: Float, rating: Int) {
        val c = when { rating >= 85 -> Color(1f, 0.84f, 0.25f, 1f); rating >= 75 -> Color(0.78f, 0.85f, 0.9f, 1f); else -> Color(0.82f, 0.58f, 0.36f, 1f) }
        Ui.roundedRectFilled(game.shapes, x, y, 52f, 28f, 8f, c)
    }

    private fun posColor(pos: String): Color = when (pos) {
        "GK" -> Color(1f, 0.82f, 0.25f, 1f)
        "CB", "RB", "LB", "LWB", "RWB" -> Color(0.3f, 0.62f, 1f, 1f)
        "CDM", "CM", "CAM", "LM", "RM" -> Color(0.3f, 0.85f, 0.45f, 1f)
        else -> Color(1f, 0.35f, 0.35f, 1f)
    }

    private fun fitText(str: String, maxW: Float, scale: Float): String {
        game.font.data.setScale(scale); layout.setText(game.font, str)
        if (layout.width <= maxW) { game.font.data.setScale(1f); return str }
        var s = str
        while (s.length > 3) { s = s.dropLast(1); layout.setText(game.font, "$s.."); if (layout.width <= maxW) { game.font.data.setScale(1f); return "$s.." } }
        game.font.data.setScale(1f); return "$s.."
    }

    private fun drawCentered(str: String, cx: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale); game.font.color.set(color); layout.setText(game.font, str)
        game.font.draw(game.batch, layout, cx - layout.width / 2f, centerY + layout.height / 2f); game.font.data.setScale(1f)
    }

    private fun drawLeft(str: String, x: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale); game.font.color.set(color); layout.setText(game.font, str)
        game.font.draw(game.batch, layout, x, centerY + layout.height / 2f); game.font.data.setScale(1f)
    }

    private fun drawRight(str: String, rightX: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale); game.font.color.set(color); layout.setText(game.font, str)
        game.font.draw(game.batch, layout, rightX - layout.width, centerY + layout.height / 2f); game.font.data.setScale(1f)
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
