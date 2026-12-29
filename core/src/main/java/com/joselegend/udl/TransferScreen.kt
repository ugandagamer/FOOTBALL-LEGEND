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

class TransferScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val scroll = ScrollState()

    private val backRect = Rectangle()
    private val tabRects = mutableListOf<Pair<Rectangle, Int>>()
    private val chipRects = mutableListOf<Pair<Rectangle, String>>()
    private val playerRects = mutableListOf<Pair<Rectangle, Pair<Player, Team>>>()
    private val offerRects = mutableListOf<Pair<Rectangle, TransferOffer>>()
    private val incomingRects = mutableListOf<Pair<Rectangle, IncomingOffer>>()
    private val incomingAcceptRects = mutableListOf<Pair<Rectangle, IncomingOffer>>()
    private val incomingRejectRects = mutableListOf<Pair<Rectangle, IncomingOffer>>()
    private val contractRects = mutableListOf<Pair<Rectangle, Player>>()

    private val feeMinusBig = Rectangle()
    private val feeMinus = Rectangle()
    private val feePlus = Rectangle()
    private val feePlusBig = Rectangle()
    private val bidBtn = Rectangle()
    private val acceptCounterBtn = Rectangle()
    private val loanToggleBtn = Rectangle()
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

    // modes: 0 browse, 1 negotiate, 2 incoming, 3 contracts, 4 log, 5 renewal, 6 offers list
    private var mode = 0
    private var negotiationReturnMode = 0
    private var selectedLeague = "All"
    private var selectedPos = "All"
    private var activeOffer: TransferOffer? = null
    private var renewPlayer: Player? = null
    private var draftFee = 0
    private var draftWage = 0
    private var draftYears = 3
    private var renewDraftWage = 0
    private var renewDraftYears = 3
    private var isLoanMode = false

    private var downX = 0f
    private var downY = 0f
    private var downAction: (() -> Unit)? = null
    private var pressedKey: String? = null
    private var touchMoved = false

    private val headerH = 70f
    private val margin = 20f
    private val tabNames = listOf("BROWSE", "OFFERS", "INCOMING", "CONTRACTS", "LOG")

    private fun tabForMode(m: Int): Int = when (m) {
        0 -> 0
        1, 6 -> 1
        2 -> 2
        3, 5 -> 3
        4 -> 4
        else -> 0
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
        if (game.masterLeague == null) {
            game.setScreen(MasterLeagueScreen(game))
            return
        }
        scroll.reset()
        mode = 0
        negotiationReturnMode = 0
        selectedLeague = "All"
        selectedPos = "All"
        activeOffer = null
        renewPlayer = null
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
                            1 -> 6
                            else -> idx
                        }
                        activeOffer = null
                        renewPlayer = null
                        scroll.reset()
                    }
                    return true
                }

                if (mode == 0) {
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
                        downAction = { openNegotiation(player, team, TransferType.PERMANENT) }
                        return true
                    }
                } else if (mode == 1) {
                    handleNegotiationTap(tmp.x, tmp.y)
                } else if (mode == 2) {
                    incomingAcceptRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                        val offer = it.second
                        pressedKey = "inAccept:${offer.id}"
                        downAction = { game.masterLeague?.acceptIncomingOffer(offer) }
                        return true
                    }
                    incomingRejectRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                        val offer = it.second
                        pressedKey = "inReject:${offer.id}"
                        downAction = { game.masterLeague?.rejectIncomingOffer(offer) }
                        return true
                    }
                } else if (mode == 3) {
                    contractRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                        val player = it.second
                        pressedKey = "renew:${player.name}"
                        downAction = { openRenewal(player) }
                        return true
                    }
                } else if (mode == 5) {
                    handleRenewalTap(tmp.x, tmp.y)
                } else if (mode == 6) {
                    offerRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                        val offer = it.second
                        pressedKey = "offer:${offer.id}"
                        downAction = { openNegotiationFromOffer(offer) }
                        return true
                    }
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
            val feeStepSmall = 100_000
            val feeStepBig = 1_000_000
            val wageStep = 5_000
            when (hitting) {
                "feeMinusBig" -> draftFee = (draftFee - feeStepBig).coerceAtLeast(0)
                "feeMinus" -> draftFee = (draftFee - feeStepSmall).coerceAtLeast(0)
                "feePlus" -> draftFee = (draftFee + feeStepSmall).coerceAtMost(ml.budget)
                "feePlusBig" -> draftFee = (draftFee + feeStepBig).coerceAtMost(ml.budget)
                "bid" -> ml.placeBid(offer, draftFee)
                "acceptCounter" -> ml.acceptCounter(offer)
                "loanToggle" -> {
                    isLoanMode = !isLoanMode
                    offer.type = if (isLoanMode) TransferType.LOAN else TransferType.PERMANENT
                    offer.status = NegotiationStatus.PENDING
                    offer.message = if (isLoanMode) "Loan mode: press REQUEST LOAN" else "Permanent: press MAKE BID"
                }
                "wageMinus" -> draftWage = (draftWage - wageStep).coerceAtLeast(0)
                "wagePlus" -> draftWage = (draftWage + wageStep).coerceAtMost(500_000)
                "yearsMinus" -> draftYears = (draftYears - 1).coerceAtLeast(1)
                "yearsPlus" -> draftYears = (draftYears + 1).coerceAtMost(6)
                "submitContract" -> ml.placeContractOffer(offer, draftWage, draftYears)
                "finalize" -> {
                    // Route LOAN offers to loan logic, everything else to permanent
                    if (offer.type == TransferType.LOAN) ml.finalizeLoan(offer)
                    else ml.finalizeTransfer(offer)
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
                "wMinus" -> renewDraftWage = (renewDraftWage - 5_000).coerceAtLeast(0)
                "wPlus" -> renewDraftWage = (renewDraftWage + 5_000).coerceAtMost(500_000)
                "yMinus" -> renewDraftYears = (renewDraftYears - 1).coerceAtLeast(1)
                "yPlus" -> renewDraftYears = (renewDraftYears + 1).coerceAtMost(6)
                "submit" -> {
                    if (ml.renewContract(player, renewDraftYears, renewDraftWage)) {
                        mode = 3
                        renewPlayer = null
                    }
                }
                "cancel" -> {
                    mode = 3
                    renewPlayer = null
                }
            }
        }
    }

    private fun openNegotiation(player: Player, fromTeam: Team, type: TransferType) {
        val ml = game.masterLeague ?: return
        val offer = ml.startNegotiation(player, fromTeam, type) ?: return
        activeOffer = offer
        isLoanMode = type == TransferType.LOAN
        draftFee = if (offer.fee > 0) offer.fee else
            (ml.playerAskingPrice(player, fromTeam) * 0.85f).toInt()
        draftWage = if (offer.wage > 0) offer.wage else
            ml.playerDemandedWage(player, ml.playerTeam, fromTeam)
        draftYears = if (offer.years > 0) offer.years else 3
        negotiationReturnMode = 0
        mode = 1
        scroll.reset()
    }

    private fun openNegotiationFromOffer(offer: TransferOffer) {
        val ml = game.masterLeague ?: return
        activeOffer = offer
        isLoanMode = offer.type == TransferType.LOAN
        draftFee = if (offer.fee > 0) offer.fee else
            ml.playerAskingPrice(offer.player, offer.fromTeam)
        draftWage = if (offer.wage > 0) offer.wage else
            ml.playerDemandedWage(offer.player, offer.toTeam, offer.fromTeam)
        draftYears = if (offer.years > 0) offer.years else 3
        negotiationReturnMode = 6
        mode = 1
        scroll.reset()
    }

    private fun openRenewal(player: Player) {
        val ml = game.masterLeague ?: return
        renewPlayer = player
        renewDraftWage = ml.playerWage(player)
        renewDraftYears = (ml.contractYears[player.name] ?: 2).coerceAtLeast(2)
        mode = 5
        scroll.reset()
    }

    private fun handleBack() {
        when (mode) {
            1 -> { mode = negotiationReturnMode; activeOffer = null; scroll.reset() }
            5 -> { mode = 3; renewPlayer = null; scroll.reset() }
            6 -> { mode = 0; scroll.reset() }
            else -> {
                game.masterLeague?.saveToFile()
                game.setScreen(MasterLeagueScreen(game))
            }
        }
    }

    override fun render(delta: Float) {
        scroll.update(delta)
        Gdx.gl.glClearColor(Palette.BG_DARK.r, Palette.BG_DARK.g, Palette.BG_DARK.b, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight

        val ml = game.masterLeague
        if (ml == null) {
            game.setScreen(MasterLeagueScreen(game))
            return
        }

        tabRects.clear(); chipRects.clear(); playerRects.clear(); offerRects.clear()
        incomingRects.clear(); incomingAcceptRects.clear(); incomingRejectRects.clear()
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
        var trackBottom = contentBottom
        var showScroll = false

        if (mode == 0) {
            val listTop = contentTop - 32f - 8f - 32f - 8f
            contentH = allPlayers().size * 68f
            visibleH = (listTop - contentBottom).coerceAtLeast(1f)
            trackTop = listTop
        } else if (mode == 2) {
            contentH = ml.pendingIncomingOffers().size * 110f
            visibleH = (contentTop - contentBottom).coerceAtLeast(1f)
            trackTop = contentTop
        } else if (mode == 3) {
            contentH = ml.playerTeam.players.size * 68f
            visibleH = (contentTop - contentBottom).coerceAtLeast(1f)
            trackTop = contentTop
        } else if (mode == 4) {
            contentH = ml.transferLog.size * 60f
            visibleH = (contentTop - contentBottom).coerceAtLeast(1f)
            trackTop = contentTop
        } else if (mode == 6) {
            contentH = ml.activeOffers().size * 100f
            visibleH = (contentTop - contentBottom).coerceAtLeast(1f)
            trackTop = contentTop
        }
        trackBottom = contentBottom
        scroll.maxOffset = max(0f, contentH - visibleH)
        scroll.offset = scroll.offset.coerceIn(0f, scroll.maxOffset)
        showScroll = scroll.maxOffset > 0f

        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        game.shapes.color = Palette.BG_DARK
        game.shapes.rect(0f, 0f, w, h)

        Ui.roundedRectBordered(game.shapes, margin, infoY, w - margin * 2f, infoH, 10f,
            Palette.SURFACE, Palette.BORDER, 2f)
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
            0 -> drawBrowseShapes(ml, w, contentTop, contentBottom)
            1 -> drawNegotiationShapes(ml, w, contentTop, contentBottom)
            2 -> drawIncomingShapes(ml, w, contentTop, contentBottom)
            3 -> drawContractsShapes(ml, w, contentTop, contentBottom)
            4 -> drawLogShapes(ml, w, contentTop, contentBottom)
            5 -> drawRenewalShapes(ml, w, contentTop, contentBottom)
            6 -> drawOffersShapes(ml, w, contentTop, contentBottom)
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

        game.shapes.color = Color(0.03f, 0.05f, 0.09f, 0.96f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        game.shapes.color = Palette.ACCENT_GOLD
        game.shapes.rect(0f, h - headerH - 2f, w, 2f)
        val backBg = if (pressedKey == "back") Palette.SURFACE_HI.cpy().lerp(Color.BLACK, 0.2f) else Palette.SURFACE
        Ui.roundedRectBordered(game.shapes, backRect.x, backRect.y, backRect.width, backRect.height, 10f,
            backBg, Palette.BORDER, 2f)

        game.shapes.end()

        game.batch.projectionMatrix = proj
        game.batch.begin()

        drawCentered("TRANSFERS", w / 2f, h - headerH / 2f, 1.7f, Palette.TEXT_PRIMARY)
        drawCentered("<", backRect.x + backRect.width / 2f, backRect.y + backRect.height / 2f, 1.4f, Palette.TEXT_PRIMARY)

        drawLeft("BUDGET: $${"%,d".format(ml.budget)}", margin + 22f, infoY + infoH / 2f, 0.9f, Palette.TEXT_PRIMARY)
        drawCentered("WAGES: $${"%,d".format(ml.weeklyWageBill())} / $${"%,d".format(ml.wageBudget)}",
            w / 2f, infoY + infoH / 2f, 0.85f, Palette.TEXT_PRIMARY)
        val winLabel = ml.currentWindow.label.uppercase()
        val winColor = when (ml.currentWindow) {
            TransferWindow.SUMMER -> Color(0.35f, 0.85f, 0.45f, 1f)
            TransferWindow.WINTER -> Color(0.28f, 0.62f, 1f, 1f)
            TransferWindow.CLOSED -> Color(0.9f, 0.35f, 0.35f, 1f)
        }
        drawRight(winLabel, w - margin - 20f, infoY + infoH / 2f, 0.9f, winColor)

        tabRects.forEach { (rect, idx) ->
            val label = tabNames[idx]
            val count = when (idx) {
                1 -> ml.activeOffers().size
                2 -> ml.pendingIncomingOffers().size
                3 -> ml.expiringContracts().size
                else -> 0
            }
            val finalLabel = if (count > 0) "$label ($count)" else label
            drawCentered(fitText(finalLabel, rect.width - 8f, 0.78f),
                rect.x + rect.width / 2f, rect.y + rect.height / 2f, 0.78f, Palette.TEXT_PRIMARY)
        }

        when (mode) {
            0 -> drawBrowseText(ml, w, contentTop, contentBottom)
            1 -> drawNegotiationText(ml, w, contentTop, contentBottom)
            2 -> drawIncomingText(ml, w, contentTop, contentBottom)
            3 -> drawContractsText(ml, w, contentTop, contentBottom)
            4 -> drawLogText(ml, w, contentTop, contentBottom)
            5 -> drawRenewalText(ml, w, contentTop, contentBottom)
            6 -> drawOffersText(ml, w, contentTop, contentBottom)
        }

        game.font.data.setScale(1f)
        game.font.color.set(Color.WHITE)
        game.batch.end()
        Gdx.gl.glDisable(GL20.GL_BLEND)
    }

    // ============ BROWSE ============

    private fun drawBrowseShapes(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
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
            val bg = if (sel) Color(0.24f, 0.60f, 0.98f, 1f) else Palette.SURFACE
            val bd = if (sel) Color(1f, 1f, 1f, 0.5f) else Palette.BORDER
            Ui.roundedRectBordered(game.shapes, x, chipRow1Y, lChipW, 32f, 8f, bg, bd, 1.5f)
        }

        val pChipW = (w - margin * 2f - chipGap * (pos.size - 1)) / pos.size
        pos.forEachIndexed { i, pg ->
            val x = margin + i * (pChipW + chipGap)
            val rect = Rectangle(x, chipRow2Y, pChipW, 32f)
            chipRects.add(rect to "P:$pg")
            val sel = pg == selectedPos
            val bg = if (sel) Color(0.24f, 0.60f, 0.98f, 1f) else Palette.SURFACE
            val bd = if (sel) Color(1f, 1f, 1f, 0.5f) else Palette.BORDER
            Ui.roundedRectBordered(game.shapes, x, chipRow2Y, pChipW, 32f, 8f, bg, bd, 1.5f)
        }

        val listTop = chipRow2Y - 8f
        val players = allPlayers()
        players.forEachIndexed { i, pair ->
            val y = listTop - 68f - i * 68f + scroll.offset
            if (y + 64f < contentBottom || y > listTop) return@forEachIndexed
            val (p, t) = pair
            val rect = Rectangle(margin, y, w - margin * 2f, 64f)
            playerRects.add(rect to (p to t))
            val isPressed = pressedKey == "player:${p.name}"
            val bg = if (isPressed) Palette.SURFACE.cpy().lerp(Color.BLACK, 0.2f) else Palette.SURFACE
            Ui.roundedRectBordered(game.shapes, margin, y, w - margin * 2f, 64f, 10f, bg, Palette.BORDER, 1.5f)
            Ui.roundedRectFilled(game.shapes, margin + 4f, y + 6f, 6f, 52f, 3f, posColor(p.position))
            drawRatingPill(w - margin - 24f - 52f, y + 18f, p.rating)
        }
    }

    private fun drawBrowseText(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        val chipRow1Y = contentTop - 32f
        val chipRow2Y = chipRow1Y - 8f - 32f
        chipRects.forEach { (rect, chip) ->
            val label = chip.removePrefix("L:").removePrefix("P:")
            drawCentered(fitText(label, rect.width - 6f, 0.78f),
                rect.x + rect.width / 2f, rect.y + rect.height / 2f, 0.78f, Palette.TEXT_PRIMARY)
        }
        val listTop = chipRow2Y - 8f
        val players = allPlayers()
        players.forEachIndexed { i, pair ->
            val y = listTop - 68f - i * 68f + scroll.offset
            if (y + 64f < contentBottom || y > listTop) return@forEachIndexed
            val (p, t) = pair
            val cy = y + 32f

            drawLeft(fitText(p.name, w - 520f, 1.05f), margin + 20f, cy + 12f, 1.05f, Palette.TEXT_PRIMARY)
            drawLeft("${p.position}  ·  Age ${p.age}  ·  ${t.short}  ·  ${t.name}",
                margin + 20f, cy - 14f, 0.72f, Palette.TEXT_MUTED)

            val asking = ml.playerAskingPrice(p, t)
            val wage = ml.playerDemandedWage(p, ml.playerTeam, t)
            drawRight("$${"%,d".format(asking)}", w - margin - 90f, cy + 10f, 0.95f, Palette.ACCENT_GOLD)
            drawRight("$${"%,d".format(wage)}/wk", w - margin - 90f, cy - 14f, 0.72f, Palette.TEXT_MUTED)

            drawCentered("${p.rating}", w - margin - 24f - 26f, cy, 1.0f, Color.WHITE)
        }
    }

    // ============ OFFERS LIST ============

    private fun drawOffersShapes(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        val offers = ml.activeOffers()
        offers.forEachIndexed { i, offer ->
            val y = contentTop - 100f - i * 100f + scroll.offset
            if (y + 96f < contentBottom || y > contentTop) return@forEachIndexed
            val rect = Rectangle(margin, y, w - margin * 2f, 96f)
            offerRects.add(rect to offer)
            val isPressed = pressedKey == "offer:${offer.id}"
            val bg = if (isPressed) Palette.SURFACE.cpy().lerp(Color.BLACK, 0.2f) else Palette.SURFACE
            Ui.roundedRectBordered(game.shapes, margin, y, w - margin * 2f, 96f, 12f, bg, Palette.BORDER, 1.5f)
            val statusCol = when (offer.status) {
                NegotiationStatus.CLUB_COUNTER, NegotiationStatus.PLAYER_COUNTER -> Palette.ACCENT_GOLD
                NegotiationStatus.READY_TO_SIGN -> Color(0.35f, 0.85f, 0.45f, 1f)
                NegotiationStatus.CLUB_REJECTED, NegotiationStatus.PLAYER_REJECTED,
                NegotiationStatus.WINDOW_CLOSED -> Color(0.9f, 0.35f, 0.35f, 1f)
                else -> Color(0.35f, 0.42f, 0.55f, 1f)
            }
            Ui.roundedRectFilled(game.shapes, margin + 4f, y + 8f, 6f, 80f, 3f, statusCol)
        }
    }

    private fun drawOffersText(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        val offers = ml.activeOffers()
        if (offers.isEmpty()) {
            drawCentered("NO OPEN NEGOTIATIONS", w / 2f, contentTop - 100f, 1.1f, Palette.TEXT_MUTED)
            drawCentered("Tap a player in BROWSE to start one", w / 2f, contentTop - 130f, 0.82f, Palette.TEXT_MUTED)
            return
        }
        offers.forEachIndexed { i, offer ->
            val y = contentTop - 100f - i * 100f + scroll.offset
            if (y + 96f < contentBottom || y > contentTop) return@forEachIndexed
            val statusCol = when (offer.status) {
                NegotiationStatus.CLUB_COUNTER, NegotiationStatus.PLAYER_COUNTER -> Palette.ACCENT_GOLD
                NegotiationStatus.READY_TO_SIGN -> Color(0.35f, 0.85f, 0.45f, 1f)
                NegotiationStatus.CLUB_REJECTED, NegotiationStatus.PLAYER_REJECTED,
                NegotiationStatus.WINDOW_CLOSED -> Color(0.9f, 0.35f, 0.35f, 1f)
                else -> Color(0.35f, 0.42f, 0.55f, 1f)
            }
            drawLeft(fitText(offer.player.name, w - 500f, 1.1f), margin + 22f, y + 72f, 1.1f, Palette.TEXT_PRIMARY)
            drawLeft("${offer.player.position}  ·  Age ${offer.player.age}  ·  ${offer.fromTeam.name}",
                margin + 22f, y + 46f, 0.78f, Palette.TEXT_MUTED)
            drawLeft(offer.status.label, margin + 22f, y + 20f, 0.85f, statusCol)

            if (offer.fee > 0) {
                drawRight("$${"%,d".format(offer.fee)}", w - margin - 20f, y + 72f, 1.05f, Palette.ACCENT_GOLD)
            } else {
                drawRight("—", w - margin - 20f, y + 72f, 1.05f, Palette.TEXT_MUTED)
            }
            drawRight("Tap to continue", w - margin - 20f, y + 20f, 0.72f, Palette.TEXT_MUTED)
        }
    }

    // ============ NEGOTIATION ============

    private fun clearNegotiationRects() {
        feeMinusBig.set(0f, 0f, 0f, 0f); feeMinus.set(0f, 0f, 0f, 0f)
        feePlus.set(0f, 0f, 0f, 0f); feePlusBig.set(0f, 0f, 0f, 0f)
        bidBtn.set(0f, 0f, 0f, 0f); acceptCounterBtn.set(0f, 0f, 0f, 0f)
        loanToggleBtn.set(0f, 0f, 0f, 0f)
        wageMinus.set(0f, 0f, 0f, 0f); wagePlus.set(0f, 0f, 0f, 0f)
        yearsMinus.set(0f, 0f, 0f, 0f); yearsPlus.set(0f, 0f, 0f, 0f)
        submitContractBtn.set(0f, 0f, 0f, 0f); finalizeBtn.set(0f, 0f, 0f, 0f)
        cancelBtn.set(0f, 0f, 0f, 0f)
    }

    private fun drawNegotiationShapes(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        clearNegotiationRects()
        val offer = activeOffer ?: return
        val pad = 16f
        val cardH = 120f
        val cardY = contentTop - cardH

        Ui.shadow(game.shapes, margin, cardY, w - margin * 2f, cardH, 14f, 0.35f)
        Ui.roundedRectBordered(game.shapes, margin, cardY, w - margin * 2f, cardH, 14f,
            Palette.SURFACE, Palette.BORDER, 2f)
        Ui.roundedRectFilled(game.shapes, margin + 6f, cardY + 12f, 8f, cardH - 24f, 4f, offer.fromTeam.primary)

        val status = offer.status
        val isClubStage = status == NegotiationStatus.PENDING ||
            status == NegotiationStatus.CLUB_COUNTER ||
            status == NegotiationStatus.CLUB_REJECTED ||
            status == NegotiationStatus.WINDOW_CLOSED
        val isPlayerStage = status == NegotiationStatus.PLAYER_STAGE ||
            status == NegotiationStatus.PLAYER_COUNTER ||
            status == NegotiationStatus.PLAYER_REJECTED
        val isReady = status == NegotiationStatus.READY_TO_SIGN

        var y = cardY - 24f
        val btnSize = 56f

        if (offer.status != NegotiationStatus.COMPLETED && offer.status != NegotiationStatus.CANCELLED) {
            val ltW = 200f
            loanToggleBtn.set(w - margin - pad - ltW, y, ltW, 44f)
            val ltBg = if (isLoanMode) Color(0.28f, 0.62f, 1f, 1f) else Color(0.28f, 0.42f, 0.58f, 1f)
            Ui.roundedRectBordered(game.shapes, loanToggleBtn.x, loanToggleBtn.y, ltW, 44f, 8f, ltBg,
                Color(1f, 1f, 1f, 0.3f), 1.5f)
            y -= 44f + 16f
        }

        if (isClubStage) {
            val rowY = y
            feeMinusBig.set(margin + pad, rowY, btnSize * 1.4f, btnSize)
            feeMinus.set(margin + pad + btnSize * 1.4f + 8f, rowY, btnSize, btnSize)
            feePlus.set(w - margin - pad - btnSize * 2.4f - 8f, rowY, btnSize, btnSize)
            feePlusBig.set(w - margin - pad - btnSize * 1.4f, rowY, btnSize * 1.4f, btnSize)
            if (!isLoanMode) {
                drawMiniButton(feeMinusBig, pressedKey == "feeMinusBig")
                drawMiniButton(feeMinus, pressedKey == "feeMinus")
                drawMiniButton(feePlus, pressedKey == "feePlus")
                drawMiniButton(feePlusBig, pressedKey == "feePlusBig")
            } else {
                feeMinusBig.set(0f, 0f, 0f, 0f); feeMinus.set(0f, 0f, 0f, 0f)
                feePlus.set(0f, 0f, 0f, 0f); feePlusBig.set(0f, 0f, 0f, 0f)
            }
            y -= btnSize + 18f

            bidBtn.set(margin + pad, y, w - margin * 2f - pad * 2f, 64f)
            val bBg = if (pressedKey == "bid") Color(0.16f, 0.56f, 0.24f, 1f) else Color(0.24f, 0.76f, 0.34f, 1f)
            Ui.roundedRectBordered(game.shapes, bidBtn.x, bidBtn.y, bidBtn.width, bidBtn.height, 12f,
                bBg, Color(0.5f, 0.95f, 0.55f, 0.4f), 2f)
            y -= 64f + 18f

            if (status == NegotiationStatus.CLUB_COUNTER && !isLoanMode) {
                acceptCounterBtn.set(margin + pad, y, w - margin * 2f - pad * 2f, 56f)
                val acBg = if (pressedKey == "acceptCounter") Color(0.42f, 0.30f, 0.10f, 1f)
                else Color(0.55f, 0.42f, 0.14f, 1f)
                Ui.roundedRectBordered(game.shapes, acceptCounterBtn.x, acceptCounterBtn.y,
                    acceptCounterBtn.width, acceptCounterBtn.height, 12f, acBg,
                    Color(0.9f, 0.75f, 0.4f, 0.4f), 2f)
                y -= 56f + 18f
            }
        } else if (isPlayerStage) {
            val rowY = y
            wageMinus.set(margin + pad, rowY, btnSize, btnSize)
            wagePlus.set(w - margin - pad - btnSize, rowY, btnSize, btnSize)
            drawMiniButton(wageMinus, pressedKey == "wageMinus")
            drawMiniButton(wagePlus, pressedKey == "wagePlus")
            y -= btnSize + 18f

            yearsMinus.set(margin + pad, y, btnSize, btnSize)
            yearsPlus.set(w - margin - pad - btnSize, y, btnSize, btnSize)
            drawMiniButton(yearsMinus, pressedKey == "yearsMinus")
            drawMiniButton(yearsPlus, pressedKey == "yearsPlus")
            y -= btnSize + 18f

            submitContractBtn.set(margin + pad, y, w - margin * 2f - pad * 2f, 64f)
            val scBg = if (pressedKey == "submitContract") Color(0.16f, 0.56f, 0.24f, 1f)
            else Color(0.24f, 0.76f, 0.34f, 1f)
            Ui.roundedRectBordered(game.shapes, submitContractBtn.x, submitContractBtn.y,
                submitContractBtn.width, submitContractBtn.height, 12f, scBg,
                Color(0.5f, 0.95f, 0.55f, 0.4f), 2f)
            y -= 64f + 18f
        } else if (isReady) {
            finalizeBtn.set(margin + pad, y, w - margin * 2f - pad * 2f, 72f)
            val fBg = if (pressedKey == "finalize") Color(0.16f, 0.56f, 0.24f, 1f)
            else Color(0.24f, 0.76f, 0.34f, 1f)
            Ui.roundedRectBordered(game.shapes, finalizeBtn.x, finalizeBtn.y, finalizeBtn.width,
                finalizeBtn.height, 12f, fBg, Color(0.5f, 0.95f, 0.55f, 0.4f), 2f)
            y -= 72f + 18f
        }

        cancelBtn.set(margin + pad, contentBottom + 12f, w - margin * 2f - pad * 2f, 52f)
        val cBg = if (pressedKey == "cancel") Color(0.42f, 0.14f, 0.14f, 1f)
        else Color(0.55f, 0.20f, 0.20f, 1f)
        Ui.roundedRectBordered(game.shapes, cancelBtn.x, cancelBtn.y, cancelBtn.width, cancelBtn.height,
            12f, cBg, Color(0.85f, 0.4f, 0.4f, 0.4f), 2f)
    }

    private fun drawMiniButton(rect: Rectangle, pressed: Boolean) {
        val bg = if (pressed) Color(0.14f, 0.42f, 0.62f, 1f) else Color(0.20f, 0.55f, 0.82f, 1f)
        Ui.roundedRectBordered(game.shapes, rect.x, rect.y, rect.width, rect.height, 10f, bg,
            Color(1f, 1f, 1f, 0.4f), 2f)
    }

    private fun drawNegotiationText(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        val offer = activeOffer ?: return
        val cardH = 120f
        val cardY = contentTop - cardH
        val pad = 16f

        drawLeft(fitText(offer.player.name, w - 520f, 1.4f), margin + 26f, cardY + 78f, 1.4f, Palette.TEXT_PRIMARY)
        drawLeft("${offer.player.position}  ·  Age ${offer.player.age}  ·  ${offer.fromTeam.name}",
            margin + 26f, cardY + 48f, 0.82f, Palette.TEXT_MUTED)
        val clause = ml.releaseClauseFor(offer.player, offer.fromTeam)
        drawLeft("${offer.player.rating} OVR  ·  Ask $${"%,d".format(ml.playerAskingPrice(offer.player, offer.fromTeam))}  ·  Clause $${"%,d".format(clause)}",
            margin + 26f, cardY + 22f, 0.75f, Palette.ACCENT_GOLD)
        drawRight(offer.fromTeam.short, w - margin - 20f, cardY + cardH / 2f, 1.4f, contrastText(offer.fromTeam.primary))

        if (loanToggleBtn.width > 0f) {
            drawCentered(if (isLoanMode) "LOAN MODE" else "PERMANENT",
                loanToggleBtn.x + loanToggleBtn.width / 2f,
                loanToggleBtn.y + loanToggleBtn.height / 2f, 0.85f, Palette.TEXT_PRIMARY)
        }

        val status = offer.status
        val isClubStage = status == NegotiationStatus.PENDING ||
            status == NegotiationStatus.CLUB_COUNTER ||
            status == NegotiationStatus.CLUB_REJECTED ||
            status == NegotiationStatus.WINDOW_CLOSED
        val isPlayerStage = status == NegotiationStatus.PLAYER_STAGE ||
            status == NegotiationStatus.PLAYER_COUNTER ||
            status == NegotiationStatus.PLAYER_REJECTED
        val isReady = status == NegotiationStatus.READY_TO_SIGN

        var y = cardY - 24f
        if (loanToggleBtn.width > 0f) y -= 44f + 16f
        val btnSize = 56f

        if (isClubStage) {
            if (!isLoanMode) {
                drawCentered("$${"%,d".format(draftFee)}", w / 2f, y + btnSize / 2f, 1.5f, Palette.ACCENT_GOLD)
                drawCentered("<<", feeMinusBig.x + feeMinusBig.width / 2f, feeMinusBig.y + feeMinusBig.height / 2f, 0.9f, Palette.TEXT_PRIMARY)
                drawCentered("-", feeMinus.x + feeMinus.width / 2f, feeMinus.y + feeMinus.height / 2f, 1.2f, Palette.TEXT_PRIMARY)
                drawCentered("+", feePlus.x + feePlus.width / 2f, feePlus.y + feePlus.height / 2f, 1.2f, Palette.TEXT_PRIMARY)
                drawCentered(">>", feePlusBig.x + feePlusBig.width / 2f, feePlusBig.y + feePlusBig.height / 2f, 0.9f, Palette.TEXT_PRIMARY)
            } else {
                drawCentered("LOAN REQUEST (free)", w / 2f, y + btnSize / 2f, 1.2f, Palette.ACCENT_GOLD)
            }
            y -= btnSize + 18f
            drawCentered(if (isLoanMode) "REQUEST LOAN" else "MAKE BID", w / 2f,
                bidBtn.y + bidBtn.height / 2f, 1.2f, Palette.TEXT_PRIMARY)
            y -= 64f + 18f
            if (status == NegotiationStatus.CLUB_COUNTER && !isLoanMode) {
                drawCentered("ACCEPT COUNTER  $${"%,d".format(offer.counterFee)}",
                    w / 2f, acceptCounterBtn.y + acceptCounterBtn.height / 2f, 1.05f, Palette.TEXT_PRIMARY)
                y -= 56f + 18f
            }
        } else if (isPlayerStage) {
            drawCentered("WAGE  $${"%,d".format(draftWage)}/wk", w / 2f, y + btnSize / 2f, 1.1f, Palette.TEXT_PRIMARY)
            drawCentered("-", wageMinus.x + wageMinus.width / 2f, wageMinus.y + wageMinus.height / 2f, 1.2f, Palette.TEXT_PRIMARY)
            drawCentered("+", wagePlus.x + wagePlus.width / 2f, wagePlus.y + wagePlus.height / 2f, 1.2f, Palette.TEXT_PRIMARY)
            y -= btnSize + 18f
            drawCentered("CONTRACT  $draftYears YEARS", w / 2f, y + btnSize / 2f, 1.1f, Palette.TEXT_PRIMARY)
            drawCentered("-", yearsMinus.x + yearsMinus.width / 2f, yearsMinus.y + yearsMinus.height / 2f, 1.2f, Palette.TEXT_PRIMARY)
            drawCentered("+", yearsPlus.x + yearsPlus.width / 2f, yearsPlus.y + yearsPlus.height / 2f, 1.2f, Palette.TEXT_PRIMARY)
            y -= btnSize + 18f
            drawCentered("SUBMIT CONTRACT", w / 2f, submitContractBtn.y + submitContractBtn.height / 2f,
                1.15f, Palette.TEXT_PRIMARY)
            y -= 64f + 18f
        } else if (isReady) {
            drawCentered("FINALIZE  $${"%,d".format(offer.fee)}  ·  $${"%,d".format(offer.wage)}/wk  ·  ${offer.years}yr",
                w / 2f, finalizeBtn.y + finalizeBtn.height / 2f, 1.05f, Palette.TEXT_PRIMARY)
            y -= 72f + 18f
        }

        val msgColor = when (status) {
            NegotiationStatus.CLUB_COUNTER, NegotiationStatus.PLAYER_COUNTER -> Palette.ACCENT_GOLD
            NegotiationStatus.CLUB_REJECTED, NegotiationStatus.PLAYER_REJECTED -> Color(0.9f, 0.35f, 0.35f, 1f)
            NegotiationStatus.READY_TO_SIGN, NegotiationStatus.COMPLETED -> Color(0.35f, 0.85f, 0.45f, 1f)
            else -> Palette.TEXT_MUTED
        }
        if (offer.message.isNotBlank()) {
            drawCentered(fitText(offer.message, w - margin * 2f - pad * 2f, 0.95f), w / 2f, y, 0.95f, msgColor)
            y -= 28f
        }
        drawCentered(status.label, w / 2f, y, 0.85f, Palette.TEXT_MUTED)

        drawCentered(if (status == NegotiationStatus.COMPLETED) "BACK TO BROWSE" else "CANCEL OFFER",
            w / 2f, cancelBtn.y + cancelBtn.height / 2f, 1.05f, Palette.TEXT_PRIMARY)
    }

    // ============ INCOMING OFFERS ============

    private fun drawIncomingShapes(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        val offers = ml.pendingIncomingOffers()
        offers.forEachIndexed { i, offer ->
            val y = contentTop - 110f - i * 110f + scroll.offset
            if (y + 100f < contentBottom || y > contentTop) return@forEachIndexed
            Ui.roundedRectBordered(game.shapes, margin, y, w - margin * 2f, 100f, 12f,
                Palette.SURFACE, Palette.BORDER, 1.5f)
            Ui.roundedRectFilled(game.shapes, margin + 4f, y + 8f, 6f, 84f, 3f, Palette.ACCENT_GOLD)

            val btnW = 180f
            val acceptRect = Rectangle(w - margin - 12f - btnW, y + 12f, btnW, 36f)
            val rejectRect = Rectangle(w - margin - 12f - btnW, y + 52f, btnW, 36f)
            incomingAcceptRects.add(acceptRect to offer)
            incomingRejectRects.add(rejectRect to offer)

            val aBg = if (pressedKey == "inAccept:${offer.id}") Color(0.16f, 0.56f, 0.24f, 1f)
            else Color(0.24f, 0.76f, 0.34f, 1f)
            Ui.roundedRectBordered(game.shapes, acceptRect.x, acceptRect.y, acceptRect.width, acceptRect.height, 8f,
                aBg, Color(0.5f, 0.95f, 0.55f, 0.4f), 1.5f)

            val rBg = if (pressedKey == "inReject:${offer.id}") Color(0.42f, 0.14f, 0.14f, 1f)
            else Color(0.55f, 0.20f, 0.20f, 1f)
            Ui.roundedRectBordered(game.shapes, rejectRect.x, rejectRect.y, rejectRect.width, rejectRect.height, 8f,
                rBg, Color(0.85f, 0.4f, 0.4f, 0.4f), 1.5f)
        }
    }

    private fun drawIncomingText(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        val offers = ml.pendingIncomingOffers()
        if (offers.isEmpty()) {
            drawCentered("NO INCOMING OFFERS", w / 2f, contentTop - 100f, 1.1f, Palette.TEXT_MUTED)
            drawCentered("AI clubs will bid for your best players", w / 2f, contentTop - 130f, 0.82f, Palette.TEXT_MUTED)
            return
        }
        offers.forEachIndexed { i, offer ->
            val y = contentTop - 110f - i * 110f + scroll.offset
            if (y + 100f < contentBottom || y > contentTop) return@forEachIndexed

            drawLeft(fitText("${offer.fromTeam.name} want ${offer.player.name}", w - 250f, 1.05f),
                margin + 22f, y + 72f, 1.05f, Palette.TEXT_PRIMARY)
            drawLeft("${offer.player.position}  ·  ${offer.player.rating} OVR  ·  Age ${offer.player.age}",
                margin + 22f, y + 46f, 0.82f, Palette.TEXT_MUTED)
            drawLeft("Bid: $${"%,d".format(offer.fee)}", margin + 22f, y + 20f, 0.95f, Palette.ACCENT_GOLD)
        }
        incomingAcceptRects.forEach { (rect, _) ->
            drawCentered("ACCEPT", rect.x + rect.width / 2f, rect.y + rect.height / 2f, 0.95f, Palette.TEXT_PRIMARY)
        }
        incomingRejectRects.forEach { (rect, _) ->
            drawCentered("REJECT", rect.x + rect.width / 2f, rect.y + rect.height / 2f, 0.95f, Palette.TEXT_PRIMARY)
        }
    }

    // ============ CONTRACTS ============

    private fun drawContractsShapes(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        val players = ml.playerTeam.players.sortedBy { ml.contractYears[it.name] ?: 99 }
        players.forEachIndexed { i, p ->
            val y = contentTop - 68f - i * 68f + scroll.offset
            if (y + 64f < contentBottom || y > contentTop) return@forEachIndexed
            val rect = Rectangle(margin, y, w - margin * 2f, 64f)
            contractRects.add(rect to p)
            val isPressed = pressedKey == "renew:${p.name}"
            val bg = if (isPressed) Palette.SURFACE.cpy().lerp(Color.BLACK, 0.2f) else Palette.SURFACE
            Ui.roundedRectBordered(game.shapes, margin, y, w - margin * 2f, 64f, 10f, bg, Palette.BORDER, 1.5f)
            val years = ml.contractYears[p.name] ?: 2
            val col = when {
                years <= 1 -> Color(0.9f, 0.35f, 0.35f, 1f)
                years == 2 -> Palette.ACCENT_GOLD
                else -> Color(0.35f, 0.85f, 0.45f, 1f)
            }
            Ui.roundedRectFilled(game.shapes, margin + 4f, y + 6f, 6f, 52f, 3f, col)
        }
    }

    private fun drawContractsText(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        val players = ml.playerTeam.players.sortedBy { ml.contractYears[it.name] ?: 99 }
        if (players.isEmpty()) {
            drawCentered("NO PLAYERS", w / 2f, contentTop - 100f, 1.1f, Palette.TEXT_MUTED)
            return
        }
        players.forEachIndexed { i, p ->
            val y = contentTop - 68f - i * 68f + scroll.offset
            if (y + 64f < contentBottom || y > contentTop) return@forEachIndexed
            val cy = y + 32f
            val years = ml.contractYears[p.name] ?: 2
            val wage = ml.playerWage(p)

            drawLeft(fitText(p.name, w - 500f, 1.05f), margin + 20f, cy + 12f, 1.05f, Palette.TEXT_PRIMARY)
            drawLeft("${p.position}  ·  ${p.rating} OVR  ·  Age ${p.age}",
                margin + 20f, cy - 14f, 0.72f, Palette.TEXT_MUTED)

            val yearsCol = when {
                years <= 1 -> Color(0.9f, 0.35f, 0.35f, 1f)
                years == 2 -> Palette.ACCENT_GOLD
                else -> Color(0.35f, 0.85f, 0.45f, 1f)
            }
            drawRight("$years yr", w - margin - 220f, cy + 10f, 1.0f, yearsCol)
            drawRight("$${"%,d".format(wage)}/wk", w - margin - 220f, cy - 14f, 0.72f, Palette.TEXT_MUTED)

            drawRight("TAP TO RENEW", w - margin - 20f, cy, 0.85f, Palette.ACCENT_GOLD)
        }
    }

    // ============ RENEWAL ============

    private fun drawRenewalShapes(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        val player = renewPlayer ?: return
        val pad = 16f
        val cardH = 110f
        val cardY = contentTop - cardH

        Ui.shadow(game.shapes, margin, cardY, w - margin * 2f, cardH, 14f, 0.35f)
        Ui.roundedRectBordered(game.shapes, margin, cardY, w - margin * 2f, cardH, 14f,
            Palette.SURFACE, Palette.BORDER, 2f)
        Ui.roundedRectFilled(game.shapes, margin + 6f, cardY + 12f, 8f, cardH - 24f, 4f, ml.playerTeam.primary)

        var y = cardY - 24f
        val btnSize = 56f
        renewWageMinus.set(margin + pad, y, btnSize, btnSize)
        renewWagePlus.set(w - margin - pad - btnSize, y, btnSize, btnSize)
        drawMiniButton(renewWageMinus, pressedKey == "wMinus")
        drawMiniButton(renewWagePlus, pressedKey == "wPlus")
        y -= btnSize + 18f

        renewYearsMinus.set(margin + pad, y, btnSize, btnSize)
        renewYearsPlus.set(w - margin - pad - btnSize, y, btnSize, btnSize)
        drawMiniButton(renewYearsMinus, pressedKey == "yMinus")
        drawMiniButton(renewYearsPlus, pressedKey == "yPlus")
        y -= btnSize + 18f

        renewSubmitBtn.set(margin + pad, y, w - margin * 2f - pad * 2f, 64f)
        val scBg = if (pressedKey == "submit") Color(0.16f, 0.56f, 0.24f, 1f)
        else Color(0.24f, 0.76f, 0.34f, 1f)
        Ui.roundedRectBordered(game.shapes, renewSubmitBtn.x, renewSubmitBtn.y, renewSubmitBtn.width,
            renewSubmitBtn.height, 12f, scBg, Color(0.5f, 0.95f, 0.55f, 0.4f), 2f)

        renewCancelBtn.set(margin + pad, contentBottom + 12f, w - margin * 2f - pad * 2f, 52f)
        val cBg = if (pressedKey == "cancel") Color(0.42f, 0.14f, 0.14f, 1f)
        else Color(0.55f, 0.20f, 0.20f, 1f)
        Ui.roundedRectBordered(game.shapes, renewCancelBtn.x, renewCancelBtn.y, renewCancelBtn.width,
            renewCancelBtn.height, 12f, cBg, Color(0.85f, 0.4f, 0.4f, 0.4f), 2f)
    }

    private fun drawRenewalText(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        val player = renewPlayer ?: return
        val cardH = 110f
        val cardY = contentTop - cardH

        val years = ml.contractYears[player.name] ?: 2
        val wage = ml.playerWage(player)
        val demanded = ml.playerDemandedWage(player, ml.playerTeam, ml.playerTeam)

        drawLeft(fitText(player.name, w - 400f, 1.4f), margin + 26f, cardY + 78f, 1.4f, Palette.TEXT_PRIMARY)
        drawLeft("${player.position}  ·  ${player.rating} OVR  ·  Age ${player.age}  ·  Contract $years yr",
            margin + 26f, cardY + 48f, 0.82f, Palette.TEXT_MUTED)
        drawLeft("Current wage: $${"%,d".format(wage)}/wk  ·  Demands $${"%,d".format(demanded)}/wk",
            margin + 26f, cardY + 22f, 0.82f, Palette.ACCENT_GOLD)

        var y = cardY - 24f
        val btnSize = 56f
        drawCentered("WAGE  $${"%,d".format(renewDraftWage)}/wk", w / 2f, y + btnSize / 2f, 1.15f, Palette.TEXT_PRIMARY)
        drawCentered("-", renewWageMinus.x + renewWageMinus.width / 2f, renewWageMinus.y + renewWageMinus.height / 2f, 1.2f, Palette.TEXT_PRIMARY)
        drawCentered("+", renewWagePlus.x + renewWagePlus.width / 2f, renewWagePlus.y + renewWagePlus.height / 2f, 1.2f, Palette.TEXT_PRIMARY)
        y -= btnSize + 18f

        drawCentered("YEARS  $renewDraftYears", w / 2f, y + btnSize / 2f, 1.15f, Palette.TEXT_PRIMARY)
        drawCentered("-", renewYearsMinus.x + renewYearsMinus.width / 2f, renewYearsMinus.y + renewYearsMinus.height / 2f, 1.2f, Palette.TEXT_PRIMARY)
        drawCentered("+", renewYearsPlus.x + renewYearsPlus.width / 2f, renewYearsPlus.y + renewYearsPlus.height / 2f, 1.2f, Palette.TEXT_PRIMARY)
        y -= btnSize + 18f

        drawCentered("SUBMIT RENEWAL", w / 2f, renewSubmitBtn.y + renewSubmitBtn.height / 2f, 1.15f, Palette.TEXT_PRIMARY)
        drawCentered("CANCEL", w / 2f, renewCancelBtn.y + renewCancelBtn.height / 2f, 1.05f, Palette.TEXT_PRIMARY)
    }

    // ============ LOG ============

    private fun drawLogShapes(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        val log = ml.transferLog.reversed()
        log.forEachIndexed { i, _ ->
            val y = contentTop - 60f - i * 60f + scroll.offset
            if (y + 56f < contentBottom || y > contentTop) return@forEachIndexed
            Ui.roundedRectBordered(game.shapes, margin, y, w - margin * 2f, 56f, 10f,
                Palette.SURFACE, Palette.BORDER, 1.5f)
        }
    }

    private fun drawLogText(ml: MasterLeagueState, w: Float, contentTop: Float, contentBottom: Float) {
        val log = ml.transferLog.reversed()
        if (log.isEmpty()) {
            drawCentered("NO TRANSFERS YET", w / 2f, contentTop - 100f, 1.1f, Palette.TEXT_MUTED)
            return
        }
        log.forEachIndexed { i, rec ->
            val y = contentTop - 60f - i * 60f + scroll.offset
            if (y + 56f < contentBottom || y > contentTop) return@forEachIndexed
            drawLeft(fitText(rec.playerName, w - 400f, 1.0f), margin + 16f, y + 38f, 1.0f, Palette.TEXT_PRIMARY)
            drawLeft("${rec.fromTeam}  →  ${rec.toTeam}", margin + 16f, y + 16f, 0.78f, Palette.TEXT_MUTED)
            drawRight("$${"%,d".format(rec.fee)}", w - margin - 16f, y + 30f, 1.0f, Palette.ACCENT_GOLD)
            drawRight("W${rec.week} · S${rec.season}", w - margin - 16f, y + 8f, 0.7f, Palette.TEXT_MUTED)
        }
    }

    // ============ HELPERS ============

    private fun drawRatingPill(x: Float, y: Float, rating: Int) {
        val c = when {
            rating >= 85 -> Color(1f, 0.84f, 0.25f, 1f)
            rating >= 75 -> Color(0.78f, 0.85f, 0.9f, 1f)
            else -> Color(0.82f, 0.58f, 0.36f, 1f)
        }
        Ui.roundedRectFilled(game.shapes, x, y, 52f, 28f, 8f, c)
    }

    private fun posColor(pos: String): Color = when (pos) {
        "GK" -> Color(1f, 0.82f, 0.25f, 1f)
        "CB", "RB", "LB", "LWB", "RWB" -> Color(0.3f, 0.62f, 1f, 1f)
        "CDM", "CM", "CAM", "LM", "RM" -> Color(0.3f, 0.85f, 0.45f, 1f)
        else -> Color(1f, 0.35f, 0.35f, 1f)
    }

    private fun contrastText(bg: Color): Color {
        val lum = 0.299f * bg.r + 0.587f * bg.g + 0.114f * bg.b
        return if (lum > 0.55f) Color(0.06f, 0.08f, 0.12f, 1f) else Color.WHITE
    }

    private fun fitText(str: String, maxW: Float, scale: Float): String {
        game.font.data.setScale(scale)
        layout.setText(game.font, str)
        if (layout.width <= maxW) {
            game.font.data.setScale(1f)
            return str
        }
        var s = str
        while (s.length > 3) {
            s = s.dropLast(1)
            layout.setText(game.font, "$s..")
            if (layout.width <= maxW) {
                game.font.data.setScale(1f)
                return "$s.."
            }
        }
        game.font.data.setScale(1f)
        return "$s.."
    }

    private fun drawCentered(str: String, cx: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color.set(color)
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, cx - layout.width / 2f, centerY + layout.height / 2f)
        game.font.data.setScale(1f)
    }

    private fun drawLeft(str: String, x: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color.set(color)
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, x, centerY + layout.height / 2f)
        game.font.data.setScale(1f)
    }

    private fun drawRight(str: String, rightX: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color.set(color)
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, rightX - layout.width, centerY + layout.height / 2f)
        game.font.data.setScale(1f)
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
