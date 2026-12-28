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

    private var mode = 0  // 0=start (pick team), 1=hub
    private var selectedLeague: String? = null

    private var downX = 0f
    private var downY = 0f
    private var downAction: (() -> Unit)? = null
    private var touchMoved = false

    private val headerH = 70f
    private val margin = 40f
    private val tileH = 90f
    private val tileGap = 14f
    private val cols = 2
    private val rowH = 30f
    private val tableBottom = 130f

    override fun show() {
        scroll.reset()
        val ml = game.masterLeague
        if (ml != null) {
            mode = 1
            selectedLeague = null

            // Apply pending match result FIRST
            game.lastResult?.let { result ->
                applyResult(ml.league, result)
                game.lastResult = null
            }

            // Then roll over the season if complete
            if (ml.league.isComplete()) {
                val sorted = ml.league.standings.sortedWith(
                    compareByDescending<StandingsRow> { it.points }
                        .thenByDescending { it.gd }
                        .thenByDescending { it.gf }
                )
                if (sorted.firstOrNull()?.teamIdx == ml.league.playerTeamIdx) {
                    game.career.leagueTitles++
                }
                val teams = ml.league.teams
                ml.league = Db.generateLeague(ml.league.name, teams, ml.league.playerTeamIdx)
                ml.seasonNumber++
                scroll.reset()
            }
        } else {
            mode = 0
            selectedLeague = null
        }

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x
                downY = tmp.y
                touchMoved = false
                downAction = null
                scroll.touchDown(tmp.y)

                if (backRect.contains(tmp.x, tmp.y)) {
                    downAction = { handleBack() }
                    return true
                }

                if (mode == 1) {
                    if (transfersRect.contains(tmp.x, tmp.y)) {
                        downAction = { game.setScreen(TransferScreen(game)) }
                        return true
                    }
                    if (playRect.contains(tmp.x, tmp.y)) {
                        downAction = { startNextMatch() }
                        return true
                    }
                } else {
                    leagueRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                        val lg = it.second
                        downAction = { selectedLeague = lg; scroll.reset() }
                        return true
                    }
                    teamRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                        val team = it.second
                        downAction = { startMasterLeague(team) }
                        return true
                    }
                }
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                scroll.touchDragged(tmp.y)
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
            mode == 1 -> game.setScreen(MenuScreen(game))
            selectedLeague != null -> {
                selectedLeague = null
                scroll.reset()
            }
            else -> game.setScreen(MenuScreen(game))
        }
    }

    private fun startMasterLeague(team: Team) {
        val lg = selectedLeague ?: "Premier League"
        val teams = Db.leagueTeams(lg, Int.MAX_VALUE)
        val playerIdx = teams.indexOf(team)
        if (playerIdx < 0) return
        val league = Db.generateLeague(lg, teams, playerIdx)
        val ml = MasterLeagueState(league, budget = 50_000_000, playerTeam = team)
        game.masterLeague = ml
        game.playerTeam = team
        game.playerSquad = null
        game.matchContext = MatchContext.MASTER_LEAGUE
        mode = 1
        selectedLeague = null
        scroll.reset()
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
        val homeIdx = fixture.first
        val awayIdx = fixture.second
        val playerIdx = league.playerTeamIdx
        val playerScore = result.homeScore
        val oppScore = result.awayScore

        if (playerIdx == homeIdx) {
            applyToStanding(league.standings[homeIdx], playerScore, oppScore)
            applyToStanding(league.standings[awayIdx], oppScore, playerScore)
        } else {
            applyToStanding(league.standings[awayIdx], playerScore, oppScore)
            applyToStanding(league.standings[homeIdx], oppScore, playerScore)
        }

        val roundFixtures = league.fixtures[league.currentRound]
        for ((a, b) in roundFixtures) {
            if ((a == homeIdx && b == awayIdx) || (a == awayIdx && b == homeIdx)) continue
            val sa = kotlin.random.Random.nextInt(0, 4)
            val sb = kotlin.random.Random.nextInt(0, 4)
            applyToStanding(league.standings[a], sa, sb)
            applyToStanding(league.standings[b], sb, sa)
        }
        league.currentRound++
    }

    private fun applyToStanding(row: StandingsRow, gf: Int, ga: Int) {
        row.played++
        row.gf += gf
        row.ga += ga
        when {
            gf > ga -> row.won++
            gf < ga -> row.lost++
            else -> row.drawn++
        }
    }

    override fun render(delta: Float) {
        scroll.update(delta)
        Gdx.gl.glClearColor(0.04f, 0.06f, 0.10f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()

        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight

        // --- Scroll bounds (computed before shapes so scrollbar matches) ---
        var contentH = 0f
        var visibleH = 1f
        var trackBottom = 0f
        var trackTop = 0f
        var showScroll = false

        if (mode == 0 && selectedLeague != null) {
            val listTop = h - headerH - 20f
            val teamsCount = Db.teamsInLeague(selectedLeague!!).size
            val rows = (teamsCount + cols - 1) / cols
            contentH = rows * tileH + (rows - 1) * tileGap
            visibleH = (listTop - 20f).coerceAtLeast(1f)
            scroll.maxOffset = maxOf(0f, contentH - visibleH)
            scroll.offset = scroll.offset.coerceIn(0f, scroll.maxOffset)
            trackBottom = 20f
            trackTop = listTop
            showScroll = scroll.maxOffset > 0f
        } else if (mode == 1 && game.masterLeague != null) {
            val tableTop = h - headerH - 110f
            val rows = game.masterLeague!!.league.standings.size
            contentH = rows * rowH
            visibleH = (tableTop - tableBottom).coerceAtLeast(1f)
            scroll.maxOffset = maxOf(0f, contentH - visibleH)
            scroll.offset = scroll.offset.coerceIn(0f, scroll.maxOffset)
            trackBottom = tableBottom
            trackTop = tableTop
            showScroll = scroll.maxOffset > 0f
        } else {
            scroll.maxOffset = 0f
            scroll.offset = 0f
        }

        leagueRects.clear()
        teamRects.clear()
        playRect.set(0f, 0f, 0f, 0f)

        // ============================ SHAPES PASS ============================
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        // Background
        game.shapes.setColor(0.04f, 0.06f, 0.10f, 1f)
        game.shapes.rect(0f, 0f, w, h)

        // ---- Content shapes ----
        if (mode == 0) {
            if (selectedLeague == null) {
                var y = h - headerH - 20f - 80f + scroll.offset
                Db.clubLeagues.forEach { lg ->
                    val rect = Rectangle(margin, y, w - margin * 2, 80f)
                    if (rect.y + rect.height > 0f && rect.y < h - headerH) {
                        leagueRects.add(rect to lg)
                        game.shapes.setColor(0.2f, 0.3f, 0.45f, 1f)
                        game.shapes.rect(rect.x - 2f, rect.y - 2f, rect.width + 4f, rect.height + 4f)
                        game.shapes.setColor(0.10f, 0.14f, 0.22f, 1f)
                        game.shapes.rect(rect.x, rect.y, rect.width, rect.height)
                        game.shapes.setColor(0.9f, 0.55f, 0.1f, 1f)
                        game.shapes.rect(rect.x, rect.y, 8f, rect.height)
                    }
                    y -= 90f
                }
            } else {
                val listTop = h - headerH - 20f
                val teams = Db.leagueTeams(selectedLeague!!, Int.MAX_VALUE)
                val tileW = (w - margin * 2 - tileGap * (cols - 1)) / cols
                teams.forEachIndexed { i, team ->
                    val row = i / cols
                    val col = i % cols
                    val x = margin + col * (tileW + tileGap)
                    val y = listTop - tileH - row * (tileH + tileGap) + scroll.offset
                    if (y + tileH > 20f && y < listTop) {
                        val rect = Rectangle(x, y, tileW, tileH)
                        teamRects.add(rect to team)
                        game.shapes.setColor(0.2f, 0.3f, 0.45f, 1f)
                        game.shapes.rect(x - 2f, y - 2f, tileW + 4f, tileH + 4f)
                        game.shapes.setColor(0.10f, 0.14f, 0.22f, 1f)
                        game.shapes.rect(x, y, tileW, tileH)
                        game.shapes.setColor(team.primary)
                        game.shapes.rect(x, y, 10f, tileH)
                    }
                }
            }
        } else {
            val ml = game.masterLeague
            if (ml != null) {
                val tableTop = h - headerH - 110f
                val sorted = ml.league.standings.sortedWith(
                    compareByDescending<StandingsRow> { it.points }
                        .thenByDescending { it.gd }
                        .thenByDescending { it.gf }
                )
                sorted.forEachIndexed { i, row ->
                    val rowTopY = tableTop + scroll.offset - i * rowH
                    val rectY = rowTopY - rowH
                    if (rectY >= tableBottom - 0.1f && rowTopY <= tableTop + 0.1f) {
                        if (row.teamIdx == ml.league.playerTeamIdx) {
                            game.shapes.setColor(0.2f, 0.35f, 0.55f, 0.6f)
                            game.shapes.rect(30f, rectY + 2f, w - 60f, rowH - 4f)
                        }
                    }
                }

                // Bottom buttons
                transfersRect.set(40f, 40f, 280f, 70f)
                game.shapes.setColor(0.3f, 0.7f, 0.7f, 1f)
                game.shapes.rect(
                    transfersRect.x - 2f, transfersRect.y - 2f,
                    transfersRect.width + 4f, transfersRect.height + 4f
                )
                game.shapes.setColor(0.2f, 0.55f, 0.55f, 1f)
                game.shapes.rect(
                    transfersRect.x, transfersRect.y,
                    transfersRect.width, transfersRect.height
                )

                if (ml.league.playerFixture() != null) {
                    playRect.set(w - 340f, 40f, 300f, 70f)
                    game.shapes.setColor(0.4f, 0.85f, 0.5f, 1f)
                    game.shapes.rect(
                        playRect.x - 2f, playRect.y - 2f,
                        playRect.width + 4f, playRect.height + 4f
                    )
                    game.shapes.setColor(0.2f, 0.7f, 0.3f, 1f)
                    game.shapes.rect(playRect.x, playRect.y, playRect.width, playRect.height)
                }
            }
        }

        // ---- Scrollbar ----
        if (showScroll) {
            val trackX = w - 14f
            val trackW = 6f
            val trackH = (trackTop - trackBottom).coerceAtLeast(1f)
            val ratio = (visibleH / contentH).coerceIn(0.05f, 1f)
            val thumbH = (trackH * ratio).coerceAtLeast(30f)
            val travel = (trackH - thumbH).coerceAtLeast(1f)
            val scrollRatio = if (scroll.maxOffset > 0f) scroll.offset / scroll.maxOffset else 0f
            val thumbY = trackTop - thumbH - travel * scrollRatio.coerceIn(0f, 1f)

            game.shapes.setColor(1f, 1f, 1f, 0.10f)
            game.shapes.rect(trackX, trackBottom, trackW, trackH)
            game.shapes.setColor(0.4f, 0.7f, 0.95f, 0.85f)
            game.shapes.rect(trackX, thumbY, trackW, thumbH)
        }

        // ---- Header bar + back button (drawn on top of scrolled content) ----
        game.shapes.setColor(0.02f, 0.03f, 0.06f, 0.98f)
        game.shapes.rect(0f, h - headerH, w, headerH)

        backRect.set(18f, h - headerH + 7f, 56f, 56f)
        game.shapes.setColor(0.2f, 0.4f, 0.6f, 1f)
        game.shapes.rect(backRect.x, backRect.y, backRect.width, backRect.height)

        game.shapes.end()

        // ============================ BATCH PASS ============================
        game.batch.projectionMatrix = proj
        game.batch.begin()

        if (mode == 0) {
            if (selectedLeague == null) {
                game.font.color = Color.WHITE
                game.font.data.setScale(1.6f)
                leagueRects.forEach { (rect, lg) ->
                    layout.setText(game.font, lg)
                    game.font.draw(
                        game.batch, layout,
                        rect.x + 30f,
                        rect.y + rect.height / 2f + layout.height / 2f
                    )
                }
            } else {
                game.font.data.setScale(1.2f)
                teamRects.forEach { (rect, team) ->
                    game.font.color = Color.WHITE
                    layout.setText(game.font, Ui.fit(game.font, team.name, rect.width - 30f))
                    game.font.draw(
                        game.batch, layout,
                        rect.x + 20f,
                        rect.y + rect.height / 2f + layout.height / 2f
                    )
                }
            }
        } else {
            val ml = game.masterLeague
            if (ml != null) {
                // Hub info
                game.font.data.setScale(1.2f)
                game.font.color = Color(0.9f, 0.7f, 0.1f, 1f)
                layout.setText(game.font, "BUDGET: $${"%,d".format(ml.budget)}")
                game.font.draw(game.batch, layout, 40f, h - headerH - 30f)

                game.font.color = Color.WHITE
                layout.setText(game.font, "SEASON ${ml.seasonNumber}")
                game.font.draw(game.batch, layout, w - 40f - layout.width, h - headerH - 30f)

                game.font.color = Color(0.8f, 0.85f, 0.95f, 1f)
                game.font.data.setScale(1.4f)
                layout.setText(game.font, Ui.fit(game.font, ml.playerTeam.name, w - 80f))
                game.font.draw(game.batch, layout, 40f, h - headerH - 70f)

                // Standings rows
                game.font.data.setScale(1f)
                val tableTop = h - headerH - 110f
                val sorted = ml.league.standings.sortedWith(
                    compareByDescending<StandingsRow> { it.points }
                        .thenByDescending { it.gd }
                        .thenByDescending { it.gf }
                )
                sorted.forEachIndexed { i, row ->
                    val rowTopY = tableTop + scroll.offset - i * rowH
                    val rectY = rowTopY - rowH
                    if (rectY >= tableBottom - 0.1f && rowTopY <= tableTop + 0.1f) {
                        val isPlayer = row.teamIdx == ml.league.playerTeamIdx
                        game.font.color = if (isPlayer) Color.WHITE else Color(0.85f, 0.9f, 0.95f, 1f)
                        val line = "${i + 1}. ${Ui.fit(game.font, row.team.name, 250f)}  " +
                            "${row.played}  ${row.won}-${row.drawn}-${row.lost}  ${row.gd}  ${row.points}pts"
                        layout.setText(game.font, line)
                        game.font.draw(game.batch, layout, 45f, rectY + 20f)
                    }
                }

                // Button labels
                game.font.color = Color.WHITE
                game.font.data.setScale(1.2f)
                layout.setText(game.font, Ui.fit(game.font, "TRANSFERS", transfersRect.width - 20f))
                game.font.draw(
                    game.batch, layout,
                    transfersRect.x + transfersRect.width / 2f - layout.width / 2f,
                    transfersRect.y + transfersRect.height / 2f + layout.height / 2f
                )

                if (playRect.width > 0f) {
                    game.font.data.setScale(1.15f)
                    layout.setText(game.font, Ui.fit(game.font, "PLAY NEXT MATCH", playRect.width - 20f))
                    game.font.draw(
                        game.batch, layout,
                        playRect.x + playRect.width / 2f - layout.width / 2f,
                        playRect.y + playRect.height / 2f + layout.height / 2f
                    )
                }
            }
        }

        // Header text (drawn last)
        game.font.color = Color.WHITE
        game.font.data.setScale(1.8f)
        layout.setText(game.font, "MASTER LEAGUE")
        game.font.draw(
            game.batch, layout,
            w / 2f - layout.width / 2f,
            h - headerH / 2f + layout.height / 2f
        )

        game.font.data.setScale(1.4f)
        layout.setText(game.font, "<")
        game.font.draw(
            game.batch, layout,
            backRect.x + backRect.width / 2f - layout.width / 2f,
            backRect.y + backRect.height / 2f + layout.height / 2f
        )

        game.batch.end()
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
