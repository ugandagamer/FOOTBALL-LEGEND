package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.Screen
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.ExtendViewport
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

class TransferScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val scroll = ScrollState()

    private val backRect = Rectangle()
    private val marketTabRect = Rectangle()
    private val squadTabRect = Rectangle()
    private val searchRect = Rectangle()
    private val teamBarRect = Rectangle()
    private val sortRect = Rectangle()
    private val modalCardRect = Rectangle()
    private val modalBuyRect = Rectangle()
    private val modalCloseRect = Rectangle()
    private val posChipRects = mutableListOf<Pair<Rectangle, Int>>()
    private val teamCards = mutableListOf<TeamCard>()
    private val playerCards = mutableListOf<PlayerCard>()
    private val squadCards = mutableListOf<PlayerCard>()

    private var tab = 0 // 0 = market, 1 = my squad
    private var selectedTeam: Team? = null
    private var searchQuery = ""
    private var posFilter = 0
    private var sortIndex = 0
    private var modalPlayer: Player? = null
    private var modalFromTeam: Team? = null
    private var feedback = ""
    private var feedbackTimer = 0f

    private var downX = 0f
    private var downY = 0f
    private var downAction: (() -> Unit)? = null
    private var touchMoved = false

    private val buyerTeam: Team? get() = game.masterLeague?.playerTeam ?: game.playerTeam
    private val budget: Int get() = game.masterLeague?.budget ?: 0

    private data class PosGroup(val label: String, val positions: Set<String>)
    private val posGroups = listOf(
        PosGroup("ALL", emptySet()),
        PosGroup("GK", setOf("GK")),
        PosGroup("DEF", setOf("CB", "RB", "LB", "LWB", "RWB")),
        PosGroup("MID", setOf("CDM", "CM", "CAM", "LM", "RM")),
        PosGroup("ATT", setOf("LW", "RW", "ST", "CF"))
    )
    private val sorts = listOf("RATING", "CHEAPEST", "EXPENSIVE", "A-Z")

    private data class TeamCard(val team: Team, val x: Float, val y: Float, val w: Float, val h: Float)
    private data class PlayerCard(
        val player: Player, val team: Team,
        val x: Float, val y: Float, val w: Float, val h: Float,
        val actionRect: Rectangle
    )

    // Shared layout constants
    private val headerH = 70f
    private val tabsH = 48f
    private val margin = 20f
    private val searchH = 44f
    private val teamBarH = 44f
    private val chipsH = 38f
    private val teamCardH = 72f
    private val cardH = 74f
    private val cardGap = 10f
    private val listBottom = 16f

    override fun show() {
        scroll.reset()
        selectedTeam = null
        modalPlayer = null
        modalFromTeam = null
        feedback = ""
        feedbackTimer = 0f
        posFilter = 0
        sortIndex = 0
        searchQuery = ""

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x
                downY = tmp.y
                touchMoved = false
                downAction = null

                if (modalPlayer != null) {
                    if (modalBuyRect.contains(tmp.x, tmp.y)) { downAction = { confirmBuy() }; return true }
                    if (modalCloseRect.contains(tmp.x, tmp.y)) { downAction = { closeModal() }; return true }
                    if (!modalCardRect.contains(tmp.x, tmp.y)) { downAction = { closeModal() } }
                    return true
                }

                scroll.touchDown(tmp.y)

                if (backRect.contains(tmp.x, tmp.y)) { downAction = { handleBack() }; return true }
                if (marketTabRect.contains(tmp.x, tmp.y)) { downAction = { switchTab(0) }; return true }
                if (squadTabRect.contains(tmp.x, tmp.y)) { downAction = { switchTab(1) }; return true }

                when {
                    tab == 0 && selectedTeam == null -> {
                        if (searchRect.contains(tmp.x, tmp.y)) { downAction = { openSearch() }; return true }
                        teamCards.firstOrNull { it.x <= tmp.x && tmp.x <= it.x + it.w && it.y <= tmp.y && tmp.y <= it.y + it.h }?.let {
                            val t = it.team
                            downAction = { selectedTeam = t; posFilter = 0; sortIndex = 0; scroll.reset() }
                            return true
                        }
                    }
                    tab == 0 -> {
                        if (teamBarRect.contains(tmp.x, tmp.y)) {
                            downAction = { selectedTeam = null; scroll.reset() }
                            return true
                        }
                        if (sortRect.contains(tmp.x, tmp.y)) {
                            downAction = { sortIndex = (sortIndex + 1) % sorts.size; scroll.reset() }
                            return true
                        }
                        posChipRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                            val idx = it.second
                            downAction = { posFilter = idx; scroll.reset() }
                            return true
                        }
                        playerCards.firstOrNull { it.actionRect.contains(tmp.x, tmp.y) }?.let {
                            downAction = { openModal(it.team, it.player) }
                            return true
                        }
                        playerCards.firstOrNull { it.x <= tmp.x && tmp.x <= it.x + it.w && it.y <= tmp.y && tmp.y <= it.y + it.h }?.let {
                            downAction = { openModal(it.team, it.player) }
                            return true
                        }
                    }
                    else -> {
                        squadCards.firstOrNull { it.actionRect.contains(tmp.x, tmp.y) }?.let {
                            downAction = { sellPlayer(it.player) }
                            return true
                        }
                    }
                }
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                if (modalPlayer == null) scroll.touchDragged(tmp.y)
                if (abs(tmp.x - downX) > 10f || abs(tmp.y - downY) > 10f) touchMoved = true
                return true
            }

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                scroll.touchUp()
                if (!touchMoved) downAction?.invoke()
                downAction = null
                return true
            }
        }
    }

    private fun handleBack() {
        when {
            tab == 1 -> { tab = 0; scroll.reset() }
            selectedTeam != null -> { selectedTeam = null; scroll.reset() }
            else -> {
                if (game.masterLeague != null) game.setScreen(MasterLeagueScreen(game))
                else game.setScreen(MenuScreen(game))
            }
        }
    }

    private fun switchTab(t: Int) {
        if (tab == t) return
        tab = t
        selectedTeam = null
        scroll.reset()
    }

    private fun openSearch() {
        Gdx.input.getTextInput(object : Input.TextInputListener {
            override fun input(text: String) {
                searchQuery = text ?: ""
                scroll.reset()
            }
            override fun canceled() {}
        }, "Search teams", searchQuery, "Team, short or league")
    }

    private fun openModal(team: Team, player: Player) {
        modalPlayer = player
        modalFromTeam = team
    }

    private fun closeModal() {
        modalPlayer = null
        modalFromTeam = null
    }

    private fun confirmBuy() {
        val p = modalPlayer ?: return
        val from = modalFromTeam ?: return
        val ml = game.masterLeague
        val buyer = buyerTeam
        when {
            ml == null -> { toast("MASTER LEAGUE REQUIRED"); closeModal(); return }
            buyer == null -> { toast("NO TEAM SELECTED"); closeModal(); return }
            buyer == from -> { toast("CANNOT BUY FROM YOUR OWN TEAM"); closeModal(); return }
            p.price > ml.budget -> { toast("NOT ENOUGH BUDGET"); closeModal(); return }
            !from.players.remove(p) -> { toast("PLAYER UNAVAILABLE"); closeModal(); return }
        }
        buyer.players.add(p)
        ml.budget -= p.price
        toast("SIGNED ${p.name.uppercase()} - ${formatPrice(p.price)}")
        closeModal()
    }

    private fun sellPlayer(p: Player) {
        val ml = game.masterLeague ?: run { toast("MASTER LEAGUE REQUIRED"); return }
        val buyer = buyerTeam ?: return
        if (buyer.players.size <= 11) { toast("MIN 11 PLAYERS REQUIRED"); return }
        if (buyer.players.remove(p)) {
            val refund = (p.price * 0.7f).toInt()
            ml.budget += refund
            toast("SOLD ${p.name.uppercase()} - ${formatPrice(refund)}")
        }
    }

    private fun toast(msg: String) {
        feedback = msg
        feedbackTimer = 2.6f
    }

    private fun formatPrice(v: Int): String = "\$" + "%,d".format(v)

    private fun ratingTierColor(r: Int): Color = when {
        r >= 85 -> Color(1f, 0.84f, 0.25f, 1f)
        r >= 75 -> Color(0.78f, 0.85f, 0.9f, 1f)
        else -> Color(0.82f, 0.58f, 0.36f, 1f)
    }

    private fun posColor(pos: String): Color = when (pos) {
        "GK" -> Color(1f, 0.82f, 0.25f, 1f)
        "CB", "RB", "LB", "LWB", "RWB" -> Color(0.3f, 0.62f, 1f, 1f)
        "CDM", "CM", "CAM", "LM", "RM" -> Color(0.3f, 0.85f, 0.45f, 1f)
        else -> Color(1f, 0.35f, 0.35f, 1f)
    }

    private fun buyButtonColor(team: Team, p: Player): Color {
        val ml = game.masterLeague
        val buyer = buyerTeam
        return when {
            ml == null -> Color(0.35f, 0.38f, 0.44f, 1f)
            buyer == team -> Color(0.55f, 0.2f, 0.2f, 1f)
            p.price > ml.budget -> Color(0.35f, 0.38f, 0.44f, 1f)
            else -> Color(0.16f, 0.65f, 0.32f, 1f)
        }
    }

    private fun buyButtonLabel(team: Team, p: Player): String {
        val ml = game.masterLeague
        val buyer = buyerTeam
        return when {
            ml == null -> "LOCKED"
            buyer == team -> "OWN"
            else -> "BUY"
        }
    }

    private fun sellButtonColor(): Color {
        val ml = game.masterLeague ?: return Color(0.35f, 0.38f, 0.44f, 1f)
        val buyer = buyerTeam ?: return Color(0.35f, 0.38f, 0.44f, 1f)
        if (buyer.players.size <= 11) return Color(0.35f, 0.38f, 0.44f, 1f)
        return Color(0.85f, 0.5f, 0.12f, 1f)
    }

    private fun sellButtonLabel(): String {
        val ml = game.masterLeague ?: return "LOCKED"
        val buyer = buyerTeam ?: return "LOCKED"
        if (buyer.players.size <= 11) return "MIN 11"
        return "SELL"
    }

    override fun render(delta: Float) {
        if (feedbackTimer > 0f) feedbackTimer -= delta
        scroll.update(delta)

        Gdx.gl.glClearColor(0.05f, 0.08f, 0.12f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()

        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val contentTop = h - headerH - tabsH - 12f

        // ---------- data ----------
        val teamsFiltered: List<Team> = if (tab == 0 && selectedTeam == null) {
            val q = searchQuery.trim()
            Db.allTeams()
                .filter {
                    q.isEmpty() ||
                        it.name.contains(q, true) ||
                        it.short.contains(q, true) ||
                        it.league.contains(q, true)
                }
                .sortedWith(compareBy<Team> { it.league }.thenBy { it.name })
        } else emptyList()

        val playersFiltered: List<Player> = if (tab == 0 && selectedTeam != null) {
            val grp = posGroups[posFilter]
            val base = selectedTeam!!.players.filter { grp.positions.isEmpty() || it.position in grp.positions }
            when (sortIndex) {
                0 -> base.sortedByDescending { it.rating }
                1 -> base.sortedBy { it.price }
                2 -> base.sortedByDescending { it.price }
                else -> base.sortedBy { it.name }
            }
        } else emptyList()

        val squadPlayers: List<Player> = if (tab == 1) {
            (buyerTeam?.players ?: emptyList()).sortedByDescending { it.rating }
        } else emptyList()

        // ---------- layout rects ----------
        backRect.set(16f, h - headerH + 10f, 52f, 50f)
        val tabY = h - headerH - tabsH
        val tabW = (w - margin * 2f - 8f) / 2f
        marketTabRect.set(margin, tabY + 4f, tabW, tabsH - 8f)
        squadTabRect.set(margin + tabW + 8f, tabY + 4f, tabW, tabsH - 8f)

        val budgetPillW = 220f
        val budgetPillH = 44f
        val budgetPillX = w - 16f - budgetPillW
        val budgetPillY = h - headerH + (headerH - budgetPillH) / 2f

        // ---------- clear + rebuild cards + scroll ----------
        posChipRects.clear()
        teamCards.clear()
        playerCards.clear()
        squadCards.clear()

        var listTop = contentTop
        var contentH = 0f
        var visibleH = 1f

        when {
            tab == 0 && selectedTeam == null -> {
                searchRect.set(margin, contentTop - searchH, w - margin * 2f, searchH)
                listTop = contentTop - searchH - 10f
                visibleH = (listTop - listBottom).coerceAtLeast(1f)
                contentH = if (teamsFiltered.isEmpty()) 0f
                else teamsFiltered.size * (teamCardH + cardGap) - cardGap
                scroll.maxOffset = max(0f, contentH - visibleH)
                scroll.offset = scroll.offset.coerceIn(0f, scroll.maxOffset)

                val cw = w - margin * 2f
                teamsFiltered.forEachIndexed { i, t ->
                    val y = listTop - teamCardH - i * (teamCardH + cardGap) + scroll.offset
                    if (y + teamCardH < listBottom || y > listTop) return@forEachIndexed
                    teamCards.add(TeamCard(t, margin, y, cw, teamCardH))
                }
            }
            tab == 0 -> {
                val team = selectedTeam!!
                teamBarRect.set(margin, contentTop - teamBarH, w - margin * 2f, teamBarH)
                val chipsY = contentTop - teamBarH - 8f - chipsH
                val chipW = 92f
                val chipGap = 8f
                posGroups.forEachIndexed { i, _ ->
                    posChipRects.add(
                        Rectangle(margin + i * (chipW + chipGap), chipsY, chipW, chipsH) to i
                    )
                }
                sortRect.set(w - margin - 160f, chipsY, 160f, chipsH)
                listTop = chipsY - 10f
                visibleH = (listTop - listBottom).coerceAtLeast(1f)
                contentH = if (playersFiltered.isEmpty()) 0f
                else playersFiltered.size * (cardH + cardGap) - cardGap
                scroll.maxOffset = max(0f, contentH - visibleH)
                scroll.offset = scroll.offset.coerceIn(0f, scroll.maxOffset)

                val cw = w - margin * 2f
                playersFiltered.forEachIndexed { i, p ->
                    val y = listTop - cardH - i * (cardH + cardGap) + scroll.offset
                    if (y + cardH < listBottom || y > listTop) return@forEachIndexed
                    val actionRect = Rectangle(margin + cw - 12f - 96f, y + (cardH - 46f) / 2f, 96f, 46f)
                    playerCards.add(PlayerCard(p, team, margin, y, cw, cardH, actionRect))
                }
            }
            else -> {
                val cw = w - margin * 2f
                listTop = contentTop - 44f - 10f
                visibleH = (listTop - listBottom).coerceAtLeast(1f)
                contentH = if (squadPlayers.isEmpty()) 0f
                else squadPlayers.size * (cardH + cardGap) - cardGap
                scroll.maxOffset = max(0f, contentH - visibleH)
                scroll.offset = scroll.offset.coerceIn(0f, scroll.maxOffset)

                val team = buyerTeam ?: Db.allTeams().first()
                squadPlayers.forEachIndexed { i, p ->
                    val y = listTop - cardH - i * (cardH + cardGap) + scroll.offset
                    if (y + cardH < listBottom || y > listTop) return@forEachIndexed
                    val actionRect = Rectangle(margin + cw - 12f - 96f, y + (cardH - 46f) / 2f, 96f, 46f)
                    squadCards.add(PlayerCard(p, team, margin, y, cw, cardH, actionRect))
                }
            }
        }

        // ==================== SHAPES PASS 1 ====================
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        // Background
        roundedGradient(
            game.shapes, 0f, 0f, w, h, 0f,
            Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18
        )

        // Header
        game.shapes.setColor(0.03f, 0.05f, 0.09f, 0.96f)
        game.shapes.rect(0f, h - headerH, w, headerH)

        // Back button
        roundedRect(game.shapes, backRect.x, backRect.y, backRect.width, backRect.height, 10f,
            Color(0.16f, 0.22f, 0.32f, 1f))

        // Budget pill
        val ml = game.masterLeague
        if (ml != null) {
            roundedGradient(
                game.shapes, budgetPillX, budgetPillY, budgetPillW, budgetPillH, 22f,
                Color(1f, 0.85f, 0.3f, 1f), Color(0.82f, 0.58f, 0.08f, 1f), 12
            )
            drawCoin(game.shapes, budgetPillX + 26f, budgetPillY + budgetPillH / 2f, 13f)
        } else {
            roundedRect(
                game.shapes, budgetPillX, budgetPillY, budgetPillW, budgetPillH, 22f,
                Color(0.22f, 0.26f, 0.34f, 1f)
            )
        }

        // Tabs
        for ((i, rect) in listOf(marketTabRect, squadTabRect).withIndex()) {
            val active = i == tab
            if (active) {
                roundedGradient(
                    game.shapes, rect.x, rect.y, rect.width, rect.height, 10f,
                    Color(0.24f, 0.6f, 0.98f, 1f), Color(0.08f, 0.34f, 0.78f, 1f), 10
                )
            } else {
                roundedRect(
                    game.shapes, rect.x, rect.y, rect.width, rect.height, 10f,
                    Color(0.11f, 0.15f, 0.23f, 1f)
                )
            }
        }

        // ---------- Content shapes ----------
        when {
            tab == 0 && selectedTeam == null -> {
                // Search box
                roundedRect(game.shapes, searchRect.x, searchRect.y, searchRect.width, searchRect.height, 12f,
                    Color(0.10f, 0.14f, 0.22f, 1f))
                // magnifier icon
                val icx = searchRect.x + 26f
                val icy = searchRect.y + searchRect.height / 2f
                game.shapes.setColor(0.55f, 0.68f, 0.82f, 1f)
                game.shapes.circle(icx, icy, 7f, 16)
                game.shapes.setColor(0.10f, 0.14f, 0.22f, 1f)
                game.shapes.circle(icx, icy, 4.2f, 12)
                game.shapes.setColor(0.55f, 0.68f, 0.82f, 1f)
                game.shapes.rectLine(icx + 5f, icy - 5f, icx + 11f, icy - 11f, 2.6f)

                // Team cards
                for (c in teamCards) {
                    roundedRect(game.shapes, c.x, c.y, c.w, c.h, 12f, Color(0.11f, 0.15f, 0.23f, 1f))
                    // stripe
                    roundedRect(game.shapes, c.x, c.y, 10f, c.h, 6f, c.team.primary)
                    // OVR badge
                    val badgeW = 62f
                    val badgeH = 42f
                    val bx = c.x + c.w - 14f - badgeW
                    val by = c.y + (c.h - badgeH) / 2f
                    roundedRect(game.shapes, bx, by, badgeW, badgeH, 10f, ratingTierColor(c.team.overall))
                }

                if (teamsFiltered.isEmpty()) {
                    // nothing drawn
                }
            }
            tab == 0 -> {
                val team = selectedTeam!!
                // Team info bar
                roundedRect(game.shapes, teamBarRect.x, teamBarRect.y, teamBarRect.width, teamBarRect.height, 12f,
                    Color(0.11f, 0.15f, 0.23f, 1f))
                roundedRect(game.shapes, teamBarRect.x, teamBarRect.y, 10f, teamBarRect.height, 6f, team.primary)

                // Chips
                for ((rect, idx) in posChipRects) {
                    val active = idx == posFilter
                    if (active) {
                        roundedRect(game.shapes, rect.x, rect.y, rect.width, rect.height, rect.height / 2f,
                            Color(0.24f, 0.6f, 0.98f, 1f))
                    } else {
                        roundedRect(game.shapes, rect.x, rect.y, rect.width, rect.height, rect.height / 2f,
                            Color(0.13f, 0.18f, 0.27f, 1f))
                    }
                }
                // Sort button
                roundedRect(game.shapes, sortRect.x, sortRect.y, sortRect.width, sortRect.height, sortRect.height / 2f,
                    Color(0.2f, 0.28f, 0.4f, 1f))

                // Player cards
                for (c in playerCards) drawPlayerCardShapes(c, isMarket = true)
            }
            else -> {
                // Summary bar
                val sy = contentTop - 44f
                roundedRect(game.shapes, margin, sy, w - margin * 2f, 44f, 12f, Color(0.11f, 0.15f, 0.23f, 1f))

                for (c in squadCards) drawPlayerCardShapes(c, isMarket = false)
            }
        }

        // ---------- Scrollbar ----------
        if (scroll.maxOffset > 0f && contentH > 0f) {
            val trackX = w - 12f
            val trackW = 6f
            val trackTop = listTop
            val trackBottom = listBottom
            val trackH = (trackTop - trackBottom).coerceAtLeast(1f)
            val ratio = (visibleH / contentH).coerceIn(0.05f, 1f)
            val thumbH = (trackH * ratio).coerceAtLeast(30f)
            val travel = (trackH - thumbH).coerceAtLeast(1f)
            val scrollRatio = (scroll.offset / scroll.maxOffset).coerceIn(0f, 1f)
            val thumbY = trackTop - thumbH - travel * scrollRatio
            game.shapes.setColor(1f, 1f, 1f, 0.10f)
            game.shapes.rect(trackX, trackBottom, trackW, trackH)
            game.shapes.setColor(0.4f, 0.7f, 0.95f, 0.85f)
            game.shapes.rect(trackX, thumbY, trackW, thumbH)
        }

        // ---------- Toast pill ----------
        var toastW = 0f
        if (feedbackTimer > 0f && feedback.isNotEmpty()) {
            game.font.data.setScale(1f)
            layout.setText(game.font, feedback)
            toastW = layout.width + 64f
            val tx = w / 2f - toastW / 2f
            val ty = 24f
            roundedRect(game.shapes, tx, ty, toastW, 44f, 22f, Color(0.08f, 0.16f, 0.12f, 0.95f))
            game.shapes.setColor(0.35f, 0.9f, 0.55f, 1f)
            game.shapes.circle(tx + 24f, ty + 22f, 6f, 14)
        }

        game.shapes.end()

        // ==================== BATCH PASS 1 ====================
        game.batch.projectionMatrix = proj
        game.batch.begin()

        // Header text
        drawCentered("TRANSFERS", w / 2f, h - headerH / 2f, 1.7f, Color.WHITE)
        drawCentered("<", backRect.x + backRect.width / 2f, backRect.y + backRect.height / 2f, 1.4f, Color.WHITE)

        if (ml != null) {
            drawRight(formatPrice(ml.budget), budgetPillX + budgetPillW - 18f, budgetPillY + budgetPillH / 2f, 1.05f,
                Color(0.18f, 0.1f, 0.02f, 1f))
        } else {
            drawCentered("NO MASTER LEAGUE", budgetPillX + budgetPillW / 2f, budgetPillY + budgetPillH / 2f,
                0.85f, Color(0.7f, 0.75f, 0.82f, 1f))
        }

        // Tabs text
        drawCentered("MARKET", marketTabRect.x + marketTabRect.width / 2f,
            marketTabRect.y + marketTabRect.height / 2f, 1.15f,
            if (tab == 0) Color.WHITE else Color(0.65f, 0.72f, 0.82f, 1f))
        drawCentered("MY SQUAD", squadTabRect.x + squadTabRect.width / 2f,
            squadTabRect.y + squadTabRect.height / 2f, 1.15f,
            if (tab == 1) Color.WHITE else Color(0.65f, 0.72f, 0.82f, 1f))

        // ---------- Content text ----------
        when {
            tab == 0 && selectedTeam == null -> {
                val q = searchQuery.trim()
                val searchText = if (q.isEmpty()) "Search team or league" else q
                drawLeft(
                    fitText(searchText, searchRect.width - 60f, 1f),
                    searchRect.x + 46f, searchRect.y + searchRect.height / 2f, 1f,
                    if (q.isEmpty()) Color(0.5f, 0.6f, 0.72f, 1f) else Color.WHITE
                )

                for (c in teamCards) {
                    val t = c.team
                    drawLeft(fitText(t.name, c.w - 220f, 1.15f), c.x + 24f, c.y + c.h - 24f, 1.15f, Color.WHITE)
                    drawLeft(fitText("${t.league}  |  ${t.country}", c.w - 220f, 0.8f),
                        c.x + 24f, c.y + 20f, 0.8f, Color(0.62f, 0.72f, 0.85f, 1f))
                    val badgeW = 62f
                    val bx = c.x + c.w - 14f - badgeW
                    drawCentered(t.overall.toString(), bx + badgeW / 2f, c.y + c.h / 2f, 1.2f,
                        Color(0.08f, 0.1f, 0.14f, 1f))
                }

                if (teamsFiltered.isEmpty()) {
                    drawCentered("NO TEAMS FOUND", w / 2f, (listTop + listBottom) / 2f, 1.4f,
                        Color(0.6f, 0.68f, 0.8f, 1f))
                }
            }
            tab == 0 -> {
                val team = selectedTeam!!
                // Team bar text
                drawLeft(fitText(team.name, teamBarRect.width - 240f, 1.15f),
                    teamBarRect.x + 22f, teamBarRect.y + 27f, 1.15f, Color.WHITE)
                drawLeft(fitText("${team.league}  |  OVR ${team.overall}", teamBarRect.width - 240f, 0.75f),
                    teamBarRect.x + 22f, teamBarRect.y + 10f, 0.75f, Color(0.62f, 0.72f, 0.85f, 1f))
                drawRight("TAP TO CHANGE", teamBarRect.x + teamBarRect.width - 14f,
                    teamBarRect.y + teamBarRect.height / 2f, 0.72f, Color(0.55f, 0.66f, 0.8f, 1f))

                // Chips text
                for ((rect, idx) in posChipRects) {
                    drawCentered(posGroups[idx].label, rect.x + rect.width / 2f, rect.y + rect.height / 2f, 0.85f,
                        Color.WHITE)
                }
                drawCentered("SORT: ${sorts[sortIndex]}", sortRect.x + sortRect.width / 2f,
                    sortRect.y + sortRect.height / 2f, 0.75f, Color.WHITE)

                // Player card text
                for (c in playerCards) drawPlayerCardText(c, isMarket = true)

                if (playersFiltered.isEmpty()) {
                    drawCentered("NO PLAYERS MATCH FILTER", w / 2f, (listTop + listBottom) / 2f, 1.4f,
                        Color(0.6f, 0.68f, 0.8f, 1f))
                }
            }
            else -> {
                val buyer = buyerTeam
                val sy = contentTop - 44f
                val count = buyer?.players?.size ?: 0
                val ovr = buyer?.overall ?: 0
                val totalValue = buyer?.players?.sumOf { it.price } ?: 0
                drawLeft(
                    fitText("SQUAD $count  |  OVR $ovr  |  VALUE ${formatPrice(totalValue)}",
                        w - margin * 2f - 30f, 1f),
                    margin + 18f, sy + 22f, 1f, Color.WHITE
                )

                for (c in squadCards) drawPlayerCardText(c, isMarket = false)

                if (squadCards.isEmpty()) {
                    drawCentered("NO PLAYERS IN SQUAD", w / 2f, (listTop + listBottom) / 2f, 1.4f,
                        Color(0.6f, 0.68f, 0.8f, 1f))
                }
            }
        }

        // Toast text
        if (feedbackTimer > 0f && feedback.isNotEmpty()) {
            drawCentered(feedback, w / 2f + 10f, 24f + 22f, 0.95f, Color(0.85f, 1f, 0.9f, 1f))
        }

        game.batch.end()

        // ==================== MODAL ====================
        val mp = modalPlayer
        val mTeam = modalFromTeam
        if (mp != null && mTeam != null) {
            val mw = 600f
            val mh = 440f
            val mx = (w - mw) / 2f
            val my = (h - mh) / 2f
            modalCardRect.set(mx, my, mw, mh)
            modalBuyRect.set(mx + 30f, my + 30f, 260f, 60f)
            modalCloseRect.set(mx + 310f, my + 30f, 260f, 60f)

            // Modal shapes
            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)

            // dim
            game.shapes.setColor(0f, 0f, 0f, 0.72f)
            game.shapes.rect(0f, 0f, w, h)

            // card
            roundedRect(game.shapes, mx, my, mw, mh, 16f, Color(0.10f, 0.14f, 0.22f, 1f))

            // top band
            val tier = ratingTierColor(mp.rating)
            topRoundedBand(game.shapes, mx, my + mh - 150f, mw, 150f, 16f, tier, 10)

            // OVR circle
            val ocx = mx + 86f
            val ocy = my + mh - 75f
            game.shapes.setColor(0.06f, 0.08f, 0.12f, 0.35f)
            game.shapes.circle(ocx + 2f, ocy - 2f, 48f, 30)
            game.shapes.setColor(0.08f, 0.1f, 0.14f, 1f)
            game.shapes.circle(ocx, ocy, 46f, 30)
            game.shapes.setColor(tier)
            game.shapes.circle(ocx, ocy, 42f, 30)

            // pos pill
            val pillX = mx + 150f
            val pillY = my + mh - 118f
            roundedRect(game.shapes, pillX, pillY, 64f, 26f, 13f, posColor(mp.position))

            // divider
            game.shapes.setColor(1f, 1f, 1f, 0.08f)
            game.shapes.rect(mx + 30f, my + 240f, mw - 60f, 2f)

            // buttons
            val buyCol = when {
                game.masterLeague == null -> Color(0.35f, 0.38f, 0.44f, 1f)
                buyerTeam == mTeam -> Color(0.55f, 0.2f, 0.2f, 1f)
                mp.price > budget -> Color(0.35f, 0.38f, 0.44f, 1f)
                else -> Color(0.16f, 0.65f, 0.32f, 1f)
            }
            roundedRect(game.shapes, modalBuyRect.x, modalBuyRect.y, modalBuyRect.width, modalBuyRect.height, 14f, buyCol)
            roundedRect(game.shapes, modalCloseRect.x, modalCloseRect.y, modalCloseRect.width, modalCloseRect.height, 14f,
                Color(0.24f, 0.28f, 0.36f, 1f))

            // form stars
            val stars = Forms.stars(mTeam.short, mp.number)
            val starY = my + 205f
            for (i in 0 until 5) {
                game.shapes.setColor(if (i < stars) Color(1f, 0.84f, 0.25f, 1f) else Color(0.3f, 0.34f, 0.42f, 1f))
                drawStar(game.shapes, mx + 420f + i * 26f, starY, 9f, 4f)
            }

            game.shapes.end()

            // Modal text
            game.batch.projectionMatrix = proj
            game.batch.begin()

            drawCentered(mp.rating.toString(), ocx, ocy, 2.2f, Color(0.07f, 0.09f, 0.13f, 1f))

            drawLeft(fitText("${mp.name}", mw - 190f, 1.6f), mx + 150f, my + mh - 58f, 1.6f, Color.WHITE)
            drawCentered(mp.position, pillX + 32f, pillY + 13f, 0.85f, Color(0.06f, 0.08f, 0.12f, 1f))
            drawLeft(fitText("${mTeam.name}  |  #${mp.number}", mw - 190f, 0.9f),
                mx + 150f, my + mh - 140f, 0.9f, Color(0.15f, 0.2f, 0.3f, 1f))

            drawLeft("PRICE", mx + 30f, my + 268f, 0.9f, Color(0.6f, 0.7f, 0.84f, 1f))
            drawRight(formatPrice(mp.price), mx + mw - 30f, my + 268f, 1.2f, Color(1f, 0.86f, 0.35f, 1f))

            drawLeft("FORM", mx + 30f, starY, 0.9f, Color(0.6f, 0.7f, 0.84f, 1f))

            val buyLbl = when {
                game.masterLeague == null -> "LOCKED"
                buyerTeam == mTeam -> "OWN TEAM"
                mp.price > budget -> "NOT ENOUGH"
                else -> "SIGN - ${formatPrice(mp.price)}"
            }
            drawCentered(fitText(buyLbl, 240f, 1.05f), modalBuyRect.x + modalBuyRect.width / 2f,
                modalBuyRect.y + modalBuyRect.height / 2f, 1.05f, Color.WHITE)
            drawCentered("CANCEL", modalCloseRect.x + modalCloseRect.width / 2f,
                modalCloseRect.y + modalCloseRect.height / 2f, 1.05f, Color.WHITE)

            game.batch.end()
        }
    }

    // ====================== CARD DRAW HELPERS ======================

    private fun drawPlayerCardShapes(c: PlayerCard, isMarket: Boolean) {
        val p = c.player
        val shapes = game.shapes

        // card
        roundedRect(shapes, c.x, c.y, c.w, c.h, 12f, Color(0.11f, 0.15f, 0.23f, 1f))

        // rating badge
        val badgeS = 54f
        val bx = c.x + 10f
        val by = c.y + (c.h - badgeS) / 2f
        roundedRect(shapes, bx, by, badgeS, badgeS, 12f, ratingTierColor(p.rating))

        // pos pill
        roundedRect(shapes, c.x + 76f, c.y + 12f, 56f, 22f, 11f, posColor(p.position))

        // form stars
        val stars = Forms.stars(c.team.short, p.number)
        val starBaseX = c.x + 142f
        val starCy = c.y + 23f
        for (i in 0 until 5) {
            shapes.setColor(if (i < stars) Color(1f, 0.84f, 0.25f, 1f) else Color(0.28f, 0.32f, 0.4f, 1f))
            drawStar(shapes, starBaseX + i * 14f, starCy, 5f, 2.2f)
        }

        // action button
        val btnCol = if (isMarket) buyButtonColor(c.team, p) else sellButtonColor()
        roundedRect(shapes, c.actionRect.x, c.actionRect.y, c.actionRect.width, c.actionRect.height, 14f, btnCol)

        // price + coin
        val priceText = if (isMarket) formatPrice(p.price) else formatPrice((p.price * 0.7f).toInt())
        game.font.data.setScale(0.95f)
        layout.setText(game.font, priceText)
        val priceRight = c.actionRect.x - 14f
        val coinCx = priceRight - layout.width - 18f
        val coinCy = c.y + c.h / 2f
        drawCoin(shapes, coinCx, coinCy, 9f)
    }

    private fun drawPlayerCardText(c: PlayerCard, isMarket: Boolean) {
        val p = c.player

        // OVR
        drawCentered(p.rating.toString(), c.x + 10f + 27f, c.y + c.h / 2f, 1.35f, Color(0.07f, 0.09f, 0.13f, 1f))

        // name
        drawLeft(fitText(p.name, c.w - 420f, 1.05f), c.x + 76f, c.y + c.h - 22f, 1.05f, Color.WHITE)

        // pos text
        drawCentered(p.position, c.x + 76f + 28f, c.y + 23f, 0.75f, Color(0.06f, 0.08f, 0.12f, 1f))

        // price text
        val priceText = if (isMarket) formatPrice(p.price) else formatPrice((p.price * 0.7f).toInt())
        drawRight(priceText, c.actionRect.x - 14f, c.y + c.h / 2f, 0.95f, Color(1f, 0.9f, 0.55f, 1f))

        // button label
        val lbl = if (isMarket) buyButtonLabel(c.team, p) else sellButtonLabel()
        drawCentered(fitText(lbl, c.actionRect.width - 16f, 0.9f),
            c.actionRect.x + c.actionRect.width / 2f, c.actionRect.y + c.actionRect.height / 2f,
            0.9f, Color.WHITE)
    }

    // ====================== TEXT HELPERS ======================

    private fun fitText(text: String, maxW: Float, scale: Float): String {
        game.font.data.setScale(scale)
        layout.setText(game.font, text)
        if (layout.width <= maxW) return text
        var s = text
        while (s.length > 3) {
            s = s.dropLast(1)
            layout.setText(game.font, "$s..")
            if (layout.width <= maxW) return "$s.."
        }
        return "$s.."
    }

    private fun drawCentered(str: String, cx: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color = color
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, cx - layout.width / 2f, centerY + layout.height / 2f)
    }

    private fun drawRight(str: String, rightX: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color = color
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, rightX - layout.width, centerY + layout.height / 2f)
    }

    private fun drawLeft(str: String, x: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color = color
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, x, centerY + layout.height / 2f)
    }

    // ====================== SHAPE HELPERS ======================

    private fun roundedRect(
        shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float, r: Float, color: Color
    ) {
        val rr = r.coerceAtMost(min(w, h) / 2f)
        shapes.setColor(color)
        shapes.rect(x + rr, y, w - rr * 2f, h)
        shapes.rect(x, y + rr, rr, h - rr * 2f)
        shapes.rect(x + w - rr, y + rr, rr, h - rr * 2f)
        shapes.circle(x + rr, y + rr, rr, 16)
        shapes.circle(x + w - rr, y + rr, rr, 16)
        shapes.circle(x + rr, y + h - rr, rr, 16)
        shapes.circle(x + w - rr, y + h - rr, rr, 16)
    }

    private fun roundedGradient(
        shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float,
        radius: Float, topColor: Color, bottomColor: Color, steps: Int
    ) {
        val r = radius.coerceAtMost(min(w, h) / 2f)
        val sh = h / steps
        for (i in 0 until steps) {
            val ys = y + i * sh
            val sc = ys + sh / 2f
            val t = ((sc - y) / h).coerceIn(0f, 1f)
            val cr = bottomColor.r + (topColor.r - bottomColor.r) * t
            val cg = bottomColor.g + (topColor.g - bottomColor.g) * t
            val cb = bottomColor.b + (topColor.b - bottomColor.b) * t
            val ca = bottomColor.a + (topColor.a - bottomColor.a) * t
            var inset = 0f
            if (r > 0f) {
                val distBottom = sc - y
                val distTop = (y + h) - sc
                if (distBottom < r) {
                    val d = r - distBottom
                    inset = max(inset, r - sqrt(max(0f, r * r - d * d)))
                }
                if (distTop < r) {
                    val d = r - distTop
                    inset = max(inset, r - sqrt(max(0f, r * r - d * d)))
                }
            }
            shapes.setColor(cr, cg, cb, ca)
            shapes.rect(x + inset, ys - 0.5f, w - inset * 2f, sh + 1f)
        }
    }

    private fun topRoundedBand(
        shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float,
        r: Float, color: Color, steps: Int
    ) {
        val rr = r.coerceAtMost(min(w, h))
        val sh = h / steps
        for (i in 0 until steps) {
            val ys = y + i * sh
            val sc = ys + sh / 2f
            val distTop = (y + h) - sc
            var inset = 0f
            if (distTop < rr) {
                val d = rr - distTop
                inset = rr - sqrt(max(0f, rr * rr - d * d))
            }
            shapes.setColor(color)
            shapes.rect(x + inset, ys - 0.5f, w - inset * 2f, sh + 1f)
        }
    }

    private fun drawCoin(shapes: ShapeRenderer, cx: Float, cy: Float, r: Float) {
        shapes.setColor(1f, 0.86f, 0.28f, 1f)
        shapes.circle(cx, cy, r, 16)
        shapes.setColor(0.85f, 0.62f, 0.1f, 1f)
        shapes.circle(cx, cy, r * 0.55f, 12)
    }

    private fun drawStar(shapes: ShapeRenderer, cx: Float, cy: Float, rOuter: Float, rInner: Float) {
        val pts = FloatArray(20)
        for (i in 0 until 10) {
            val rad = if (i % 2 == 0) rOuter else rInner
            val a = (-90.0 + i * 36.0) * PI / 180.0
            pts[i * 2] = cx + (rad * cos(a)).toFloat()
            pts[i * 2 + 1] = cy + (rad * sin(a)).toFloat()
        }
        for (i in 0 until 10) {
            val j = (i + 1) % 10
            shapes.triangle(cx, cy, pts[i * 2], pts[i * 2 + 1], pts[j * 2], pts[j * 2 + 1])
        }
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
