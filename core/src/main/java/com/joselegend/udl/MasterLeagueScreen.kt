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
import kotlin.math.min
import kotlin.math.sqrt

class MasterLeagueScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val scroll = ScrollState()
    private val backRect = Rectangle()
    private val transfersRect = Rectangle()
    private val playRect = Rectangle()
    private val teamRects = mutableListOf<Pair<Rectangle, Team>>()
    private val leagueRects = mutableListOf<Pair<Rectangle, String>>()

    private var mode = 0
    private var selectedLeague: String? = null
    private var downX = 0f; private var downY = 0f
    private var downAction: (() -> Unit)? = null
    private var touchMoved = false

    private val headerH = 70f
    private val margin = 30f
    private val tileH = 80f
    private val tileGap = 12f
    private val cols = 2
    private val rowH = 34f
    private val tableBottom = 150f

    override fun show() {
        scroll.reset()
        val ml = game.masterLeague
        if (ml != null) {
            mode = 1; selectedLeague = null
            game.lastResult?.let { applyResult(ml.league, it); game.lastResult = null }
            if (ml.league.isComplete()) {
                val sorted = ml.league.standings.sortedWith(
                    compareByDescending<StandingsRow> { it.points }.thenByDescending { it.gd }.thenByDescending { it.gf }
                )
                if (sorted.firstOrNull()?.teamIdx == ml.league.playerTeamIdx) game.career.leagueTitles++
                val teams = ml.league.teams
                ml.league = Db.generateLeague(ml.league.name, teams, ml.league.playerTeamIdx)
                ml.seasonNumber++
            }
        } else { mode = 0; selectedLeague = null }

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(sx: Int, sy: Int, ptr: Int, btn: Int): Boolean {
                Ui.toWorld(viewport, sx, sy, tmp)
                downX = tmp.x; downY = tmp.y; touchMoved = false; downAction = null
                scroll.touchDown(tmp.y)
                if (backRect.contains(tmp.x, tmp.y)) { downAction = { handleBack() }; return true }
                if (mode == 1) {
                    if (transfersRect.contains(tmp.x, tmp.y)) { downAction = { game.setScreen(TransferScreen(game)) }; return true }
                    if (playRect.contains(tmp.x, tmp.y)) { downAction = { startNextMatch() }; return true }
                } else {
                    leagueRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                        val lg = it.second; downAction = { selectedLeague = lg; scroll.reset() }; return true
                    }
                    teamRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                        val team = it.second; downAction = { startMasterLeague(team) }; return true
                    }
                }
                return true
            }
            override fun touchDragged(sx: Int, sy: Int, ptr: Int): Boolean {
                Ui.toWorld(viewport, sx, sy, tmp)
                scroll.touchDragged(tmp.y)
                if (abs(tmp.x - downX) > 10f || abs(tmp.y - downY) > 10f) touchMoved = true
                return true
            }
            override fun touchUp(sx: Int, sy: Int, ptr: Int, btn: Int): Boolean {
                scroll.touchUp()
                if (!touchMoved) downAction?.invoke()
                downAction = null
                return true
            }
        }
    }

    private fun handleBack() {
        when {
            mode == 1 -> game.setScreen(MenuScreen(game))
            selectedLeague != null -> { selectedLeague = null; scroll.reset() }
            else -> game.setScreen(MenuScreen(game))
        }
    }

    private fun startMasterLeague(team: Team) {
        val lg = selectedLeague ?: "Premier League"
        val teams = Db.leagueTeams(lg, Int.MAX_VALUE)
        val playerIdx = teams.indexOf(team)
        if (playerIdx < 0) return
        val league = Db.generateLeague(lg, teams, playerIdx)
        game.masterLeague = MasterLeagueState(league, budget = 50_000_000, playerTeam = team)
        game.playerTeam = team
        game.playerSquad = null
        game.matchContext = MatchContext.MASTER_LEAGUE
        mode = 1; selectedLeague = null; scroll.reset()
    }

    private fun startNextMatch() {
        val ml = game.masterLeague ?: return
        val fixture = ml.league.playerFixture() ?: return
        val playerIdx = ml.league.playerTeamIdx
        val oppIdx = if (fixture.first == playerIdx) fixture.second else fixture.first
        game.playerTeam = ml.playerTeam
        game.opponentTeam = ml.league.teams[oppIdx]
        game.playerFormation = game.playerFormation ?: Db.formations.first()
        game.matchContext = MatchContext.MASTER_LEAGUE
        game.setScreen(MatchScreen(game))
    }

    private fun applyResult(league: LeagueState, result: MatchResult) {
        if (league.currentRound >= league.fixtures.size) return
        val fixture = league.playerFixture() ?: return
        val homeIdx = fixture.first; val awayIdx = fixture.second; val playerIdx = league.playerTeamIdx
        val pScore = result.homeScore; val oScore = result.awayScore
        if (playerIdx == homeIdx) {
            applyToStanding(league.standings[homeIdx], pScore, oScore)
            applyToStanding(league.standings[awayIdx], oScore, pScore)
        } else {
            applyToStanding(league.standings[awayIdx], pScore, oScore)
            applyToStanding(league.standings[homeIdx], oScore, pScore)
        }
        val roundFixtures = league.fixtures[league.currentRound]
        for ((a, b) in roundFixtures) {
            if ((a == homeIdx && b == awayIdx) || (a == awayIdx && b == homeIdx)) continue
            val sa = kotlin.random.Random.nextInt(0, 4); val sb = kotlin.random.Random.nextInt(0, 4)
            applyToStanding(league.standings[a], sa, sb)
            applyToStanding(league.standings[b], sb, sa)
        }
        league.currentRound++
    }

    private fun applyToStanding(row: StandingsRow, gf: Int, ga: Int) {
        row.played++; row.gf += gf; row.ga += ga
        when { gf > ga -> row.won++; gf < ga -> row.lost++; else -> row.drawn++ }
    }

    private fun zoneColor(rank: Int, total: Int): Color = when {
        rank <= 4 -> Color(0.28f, 0.62f, 1f, 1f)
        rank == 5 -> Color(1f, 0.55f, 0.15f, 1f)
        rank == 6 -> Color(0.35f, 0.85f, 0.45f, 1f)
        rank > total - 3 -> Color(0.9f, 0.25f, 0.25f, 1f)
        else -> Color(0.35f, 0.42f, 0.55f, 1f)
    }

    private fun ratingTier(r: Int): Color = when {
        r >= 85 -> Color(1f, 0.84f, 0.25f, 1f)
        r >= 75 -> Color(0.78f, 0.85f, 0.9f, 1f)
        else -> Color(0.82f, 0.58f, 0.36f, 1f)
    }

    override fun render(delta: Float) {
        scroll.update(delta)
        Gdx.gl.glClearColor(0.04f, 0.06f, 0.10f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight

        var contentH = 0f; var visibleH = 1f; var trackBottom = 0f; var trackTop = 0f; var showScroll = false

        if (mode == 0 && selectedLeague != null) {
            val listTop = h - headerH - 20f
            val teamsCount = Db.teamsInLeague(selectedLeague!!).size
            val rows = (teamsCount + cols - 1) / cols
            contentH = rows * tileH + (rows - 1) * tileGap
            visibleH = (listTop - 20f).coerceAtLeast(1f)
            scroll.maxOffset = maxOf(0f, contentH - visibleH)
            scroll.offset = scroll.offset.coerceIn(0f, scroll.maxOffset)
            trackBottom = 20f; trackTop = listTop; showScroll = scroll.maxOffset > 0f
        } else if (mode == 1 && game.masterLeague != null) {
            val tableTop = h - headerH - 130f
            val rows = game.masterLeague!!.league.standings.size
            contentH = rows * rowH
            visibleH = (tableTop - tableBottom).coerceAtLeast(1f)
            scroll.maxOffset = maxOf(0f, contentH - visibleH)
            scroll.offset = scroll.offset.coerceIn(0f, scroll.maxOffset)
            trackBottom = tableBottom; trackTop = tableTop; showScroll = scroll.maxOffset > 0f
        } else { scroll.maxOffset = 0f; scroll.offset = 0f }

        leagueRects.clear(); teamRects.clear()
        playRect.set(0f, 0f, 0f, 0f)

        // ===== SHAPES =====
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        roundedGradient(game.shapes, 0f, 0f, w, h, 0f,
            Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18)

        // Content
        if (mode == 0) {
            if (selectedLeague == null) {
                var y = h - headerH - 20f - 76f + scroll.offset
                Db.clubLeagues.forEach { lg ->
                    val rect = Rectangle(margin, y, w - margin * 2f, 76f)
                    if (rect.y + rect.height > 0f && rect.y < h - headerH) {
                        leagueRects.add(rect to lg)
                        roundedRect(game.shapes, rect.x, rect.y, rect.width, rect.height, 14f, Color(0.10f, 0.14f, 0.22f, 1f))
                        roundedRect(game.shapes, rect.x, rect.y, 10f, rect.height, 6f, Color(0.95f, 0.65f, 0.15f, 1f))
                    }
                    y -= 88f
                }
            } else {
                val listTop = h - headerH - 20f
                val teams = Db.leagueTeams(selectedLeague!!, Int.MAX_VALUE)
                val tileW = (w - margin * 2f - tileGap * (cols - 1)) / cols
                teams.forEachIndexed { i, team ->
                    val row = i / cols; val col = i % cols
                    val x = margin + col * (tileW + tileGap)
                    val y = listTop - tileH - row * (tileH + tileGap) + scroll.offset
                    if (y + tileH > 20f && y < listTop) {
                        teamRects.add(Rectangle(x, y, tileW, tileH) to team)
                        roundedRect(game.shapes, x, y, tileW, tileH, 12f, Color(0.10f, 0.14f, 0.22f, 1f))
                        roundedRect(game.shapes, x, y, 10f, tileH, 6f, team.primary)
                        // OVR badge
                        val bx = x + tileW - 14f - 60f
                        val by = y + (tileH - 40f) / 2f
                        roundedRect(game.shapes, bx, by, 60f, 40f, 10f, ratingTier(team.overall))
                    }
                }
            }
        } else {
            val ml = game.masterLeague
            if (ml != null) {
                // Top info cards
                val cardY = h - headerH - 30f - 60f
                val budgetCardW = 300f
                roundedRect(game.shapes, margin, cardY, budgetCardW, 60f, 12f, Color(0.10f, 0.14f, 0.22f, 1f))
                roundedRect(game.shapes, margin, cardY, 8f, 60f, 4f, Color(1f, 0.85f, 0.3f, 1f))
                // Season card
                val seasonCardX = margin + budgetCardW + 20f
                val seasonCardW = 220f
                roundedRect(game.shapes, seasonCardX, cardY, seasonCardW, 60f, 12f, Color(0.10f, 0.14f, 0.22f, 1f))
                roundedRect(game.shapes, seasonCardX, cardY, 8f, 60f, 4f, Color(0.28f, 0.62f, 1f, 1f))
                // Team card
                val teamCardX = seasonCardX + seasonCardW + 20f
                val teamCardW = w - margin - teamCardX
                roundedRect(game.shapes, teamCardX, cardY, teamCardW, 60f, 12f, Color(0.10f, 0.14f, 0.22f, 1f))
                roundedRect(game.shapes, teamCardX, cardY, 8f, 60f, 4f, ml.playerTeam.primary)

                // Standings rows
                val tableTop = h - headerH - 130f
                val sorted = ml.league.standings.sortedWith(
                    compareByDescending<StandingsRow> { it.points }.thenByDescending { it.gd }.thenByDescending { it.gf }
                )
                sorted.forEachIndexed { i, row ->
                    val rowBottom = tableTop - (i + 1) * rowH + scroll.offset
                    val rowTop = rowBottom + rowH
                    if (rowTop <= tableBottom || rowBottom >= tableTop) return@forEachIndexed
                    val rank = i + 1
                    val isPlayer = row.teamIdx == ml.league.playerTeamIdx
                    val clipBottom = maxOf(rowBottom, tableBottom)
                    val clipTop = minOf(rowTop, tableTop)
                    if (clipTop - clipBottom < 8f) return@forEachIndexed

                    val rowY = clipBottom + 2f
                    val rowHh = (clipTop - clipBottom) - 4f
                    if (rowHh < 8f) return@forEachIndexed
                    if (isPlayer) {
                        roundedRect(game.shapes, margin, rowY, w - margin * 2f, rowHh, 8f, Color(0.18f, 0.30f, 0.48f, 0.85f))
                    } else {
                        roundedRect(game.shapes, margin, rowY, w - margin * 2f, rowHh, 8f, Color(0.09f, 0.13f, 0.20f, 1f))
                    }
                    roundedRect(game.shapes, margin, rowY, 6f, rowHh, 3f, zoneColor(rank, sorted.size))
                }

                // Bottom buttons
                transfersRect.set(margin, 40f, 260f, 70f)
                roundedRect(game.shapes, transfersRect.x, transfersRect.y, transfersRect.width, transfersRect.height, 14f,
                    Color(0.2f, 0.55f, 0.55f, 1f))

                if (ml.league.playerFixture() != null) {
                    playRect.set(w - margin - 300f, 40f, 300f, 70f)
                    roundedRect(game.shapes, playRect.x, playRect.y, playRect.width, playRect.height, 14f,
                        Color(0.2f, 0.7f, 0.3f, 1f))
                }
            }
        }

        // Scrollbar
        if (showScroll) {
            val trackX = w - 12f; val trackW = 5f
            val trackH = (trackTop - trackBottom).coerceAtLeast(1f)
            val ratio = (visibleH / contentH).coerceIn(0.05f, 1f)
            val thumbH = (trackH * ratio).coerceAtLeast(28f)
            val travel = (trackH - thumbH).coerceAtLeast(1f)
            val scrollRatio = if (scroll.maxOffset > 0f) scroll.offset / scroll.maxOffset else 0f
            val thumbY = trackTop - thumbH - travel * scrollRatio.coerceIn(0f, 1f)
            game.shapes.setColor(1f, 1f, 1f, 0.10f)
            game.shapes.rect(trackX, trackBottom, trackW, trackH)
            game.shapes.setColor(0.4f, 0.7f, 0.95f, 0.85f)
            game.shapes.rect(trackX, thumbY, trackW, thumbH)
        }

        // Header (drawn last so it doesn't get overlapped)
        game.shapes.setColor(0.03f, 0.05f, 0.09f, 0.96f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        backRect.set(16f, h - headerH + 8f, 56f, 54f)
        roundedRect(game.shapes, backRect.x, backRect.y, backRect.width, backRect.height, 10f,
            Color(0.16f, 0.22f, 0.32f, 1f))

        game.shapes.end()

        // ===== TEXT =====
        game.batch.projectionMatrix = proj
        game.batch.begin()

        if (mode == 0) {
            if (selectedLeague == null) {
                game.font.data.setScale(1.5f)
                game.font.color = Color.WHITE
                leagueRects.forEach { (rect, lg) ->
                    layout.setText(game.font, lg)
                    game.font.draw(game.batch, layout, rect.x + 28f, rect.y + rect.height / 2f + layout.height / 2f)
                }
            } else {
                game.font.data.setScale(1.05f)
                teamRects.forEach { (rect, team) ->
                    game.font.color = Color.WHITE
                    layout.setText(game.font, fitText(team.name, rect.width - 110f, 1.05f))
                    game.font.draw(game.batch, layout, rect.x + 22f, rect.y + rect.height / 2f + layout.height / 2f)
                    // OVR badge number
                    val bx = rect.x + rect.width - 14f - 60f
                    drawCentered(team.overall.toString(), bx + 30f, rect.y + rect.height / 2f, 1.1f, Color(0.08f, 0.10f, 0.14f, 1f))
                }
            }
        } else {
            val ml = game.masterLeague
            if (ml != null) {
                val cardY = h - headerH - 30f - 60f
                val budgetCardW = 300f
                val seasonCardX = margin + budgetCardW + 20f
                val seasonCardW = 220f
                val teamCardX = seasonCardX + seasonCardW + 20f
                val teamCardW = w - margin - teamCardX

                game.font.data.setScale(0.85f)
                game.font.color = Color(0.6f, 0.72f, 0.85f, 1f)
                layout.setText(game.font, "BUDGET")
                game.font.draw(game.batch, layout, margin + 22f, cardY + 44f)
                layout.setText(game.font, "SEASON")
                game.font.draw(game.batch, layout, seasonCardX + 22f, cardY + 44f)
                layout.setText(game.font, "CLUB")
                game.font.draw(game.batch, layout, teamCardX + 22f, cardY + 44f)

                game.font.color = Color.WHITE
                game.font.data.setScale(1.15f)
                layout.setText(game.font, "\$${"%,d".format(ml.budget)}")
                game.font.draw(game.batch, layout, margin + 22f, cardY + 16f)
                layout.setText(game.font, "SEASON ${ml.seasonNumber}")
                game.font.draw(game.batch, layout, seasonCardX + 22f, cardY + 16f)
                layout.setText(game.font, fitText(ml.playerTeam.name, teamCardW - 40f, 1.15f))
                game.font.draw(game.batch, layout, teamCardX + 22f, cardY + 16f)

                // Standings header
                val tableTop = h - headerH - 130f
                game.font.data.setScale(0.85f)
                game.font.color = Color(0.6f, 0.72f, 0.85f, 1f)
                val colX = floatArrayOf(50f, 140f, 720f, 800f, 880f, 960f, 1040f, 1120f)
                val colLbls = listOf("#", "TEAM", "P", "W-D-L", "GD", "", "", "PTS")
                colLbls.forEachIndexed { i, lbl ->
                    if (lbl.isEmpty()) return@forEachIndexed
                    layout.setText(game.font, lbl)
                    game.font.draw(game.batch, layout, colX[i], tableTop + 12f)
                }

                // Standings rows
                game.font.data.setScale(1f)
                val sorted = ml.league.standings.sortedWith(
                    compareByDescending<StandingsRow> { it.points }.thenByDescending { it.gd }.thenByDescending { it.gf }
                )
                sorted.forEachIndexed { i, row ->
                    val rowBottom = tableTop - (i + 1) * rowH + scroll.offset
                    val rowTop = rowBottom + rowH
                    if (rowTop <= tableBottom || rowBottom >= tableTop) return@forEachIndexed
                    val clipBottom = maxOf(rowBottom, tableBottom)
                    val clipTop = minOf(rowTop, tableTop)
                    if (clipTop - clipBottom < 12f) return@forEachIndexed
                    val rank = i + 1
                    val isPlayer = row.teamIdx == ml.league.playerTeamIdx
                    val textY = (clipBottom + clipTop) / 2f
                    drawCentered("$rank", colX[0], textY, 1f, zoneColor(rank, sorted.size))
                    drawLeft(fitText(row.team.name, 500f, 1f), colX[1], textY, 1f,
                        if (isPlayer) Color.WHITE else Color(0.92f, 0.96f, 1f, 1f))
                    drawCentered("${row.played}", colX[2] + 30f, textY, 0.95f, Color(0.92f, 0.96f, 1f, 1f))
                    drawCentered("${row.won}-${row.drawn}-${row.lost}", colX[3] + 60f, textY, 0.95f, Color(0.92f, 0.96f, 1f, 1f))
                    drawCentered("${row.gd}", colX[4] + 30f, textY, 0.95f, Color(0.92f, 0.96f, 1f, 1f))
                    drawCentered("${row.points}", colX[7] + 30f, textY, 1.05f, Color(1f, 0.86f, 0.35f, 1f))
                }

                // Buttons
                drawCentered("TRANSFERS", transfersRect.x + transfersRect.width / 2f,
                    transfersRect.y + transfersRect.height / 2f, 1.25f, Color.WHITE)
                if (playRect.width > 0f) {
                    drawCentered("PLAY NEXT MATCH", playRect.x + playRect.width / 2f,
                        playRect.y + playRect.height / 2f, 1.25f, Color.WHITE)
                }
            }
        }

        // Header
        drawCentered("MASTER LEAGUE", w / 2f, h - headerH / 2f, 1.7f, Color.WHITE)
        drawCentered("<", backRect.x + backRect.width / 2f, backRect.y + backRect.height / 2f, 1.4f, Color.WHITE)

        game.batch.end()
    }

    // -------- helpers --------

    private fun roundedRect(shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float, r: Float, color: Color) {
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

    private fun fitText(str: String, maxW: Float, scale: Float): String {
        game.font.data.setScale(scale)
        layout.setText(game.font, str)
        if (layout.width <= maxW) return str
        var s = str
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

    private fun drawLeft(str: String, x: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color = color
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, x, centerY + layout.height / 2f)
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
