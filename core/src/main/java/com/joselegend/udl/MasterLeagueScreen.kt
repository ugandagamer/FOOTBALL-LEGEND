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

class MasterLeagueScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val backRect = Rectangle()
    private val transfersRect = Rectangle()
    private val playRect = Rectangle()
    private val teamRects = mutableListOf<Pair<Rectangle, Team>>()
    private val leagueRects = mutableListOf<Pair<Rectangle, String>>()

    private var mode = 0  // 0=start (pick team), 1=hub
    private var selectedLeague: String? = null

    private var downX = 0f; private var downY = 0f
    private var downAction: (() -> Unit)? = null
    private var touchMoved = false

    override fun show() {
        val ml = game.masterLeague
        if (ml != null) {
            mode = 1
            // Check if season complete
            if (ml.league.isComplete()) {
                val sorted = ml.league.standings.sortedWith(compareByDescending<StandingsRow> { it.points }.thenByDescending { it.gd }.thenByDescending { it.gf })
                if (sorted.firstOrNull()?.teamIdx == ml.league.playerTeamIdx) {
                    game.career.leagueTitles++
                }
                // New season
                val teams = ml.league.teams
                ml.league = Db.generateLeague(ml.league.name, teams, ml.league.playerTeamIdx)
                ml.seasonNumber++
            }
            game.lastResult?.let { result ->
                applyResult(ml.league, result)
                game.lastResult = null
            }
        } else {
            mode = 0
        }
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x; downY = tmp.y; touchMoved = false
                downAction = null
                if (backRect.contains(tmp.x, tmp.y)) { downAction = { game.setScreen(MenuScreen(game)) }; return true }
                if (mode == 1) {
                    if (transfersRect.contains(tmp.x, tmp.y)) { downAction = { game.setScreen(TransferScreen(game)) }; return true }
                    if (playRect.contains(tmp.x, tmp.y)) { downAction = { startNextMatch() }; return true }
                } else {
                    leagueRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                        val lg = it.second
                        downAction = { selectedLeague = lg; showTeamsForLeague(lg) }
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
                if (kotlin.math.abs(tmp.x - downX) > 10f || kotlin.math.abs(tmp.y - downY) > 10f) touchMoved = true
                return true
            }
            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (!touchMoved) downAction?.invoke()
                downAction = null
                return true
            }
        }
    }

    private fun showTeamsForLeague(lg: String) {
        mode = 0
    }

    private fun startMasterLeague(team: Team) {
        val lg = selectedLeague ?: "Premier League"
        val teams = Db.leagueTeams(lg)
        if (team !in teams) return
        val playerIdx = teams.indexOf(team)
        val league = Db.generateLeague(lg, teams, playerIdx)
        val ml = MasterLeagueState(league, budget = 50_000_000, playerTeam = team)
        game.masterLeague = ml
        game.playerTeam = team
        game.matchContext = MatchContext.MASTER_LEAGUE
        mode = 1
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
        row.gf += gf; row.ga += ga
        when { gf > ga -> row.won++; gf < ga -> row.lost++; else -> row.drawn++ }
    }

    override fun render(delta: Float) {
        Gdx.gl.glClearColor(0.04f, 0.06f, 0.10f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight

        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.04f, 0.06f, 0.10f, 1f)
        game.shapes.rect(0f, 0f, w, h)
        game.shapes.end()

        val headerH = 70f
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.02f, 0.03f, 0.06f, 0.95f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        game.shapes.end()

        backRect.set(18f, h - headerH + 7f, 56f, 56f)
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.2f, 0.4f, 0.6f, 1f)
        game.shapes.rect(backRect.x, backRect.y, backRect.width, backRect.height)
        game.shapes.end()

        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color.WHITE
        game.font.data.setScale(1.8f)
        layout.setText(game.font, "MASTER LEAGUE")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - headerH / 2f + layout.height / 2f)
        game.font.data.setScale(1.4f)
        layout.setText(game.font, "<")
        game.font.draw(game.batch, layout, backRect.x + backRect.width / 2f - layout.width / 2f, backRect.y + backRect.height / 2f + layout.height / 2f)
        game.batch.end()

        leagueRects.clear(); teamRects.clear()

        if (mode == 0) {
            val margin = 40f
            if (selectedLeague == null) {
                var y = h - headerH - 30f - 80f
                Db.clubLeagues.forEach { lg ->
                    val rect = Rectangle(margin, y, w - margin * 2, 80f)
                    leagueRects.add(rect to lg)
                    game.shapes.begin(ShapeRenderer.ShapeType.Filled)
                    game.shapes.setColor(0.10f, 0.14f, 0.22f, 1f)
                    game.shapes.rect(rect.x, rect.y, rect.width, rect.height)
                    game.shapes.setColor(0.9f, 0.55f, 0.1f, 1f)
                    game.shapes.rect(rect.x, rect.y, 8f, rect.height)
                    game.shapes.end()
                    game.batch.begin()
                    game.font.color = Color.WHITE
                    game.font.data.setScale(1.6f)
                    layout.setText(game.font, lg)
                    game.font.draw(game.batch, layout, rect.x + 30f, rect.y + rect.height / 2f + layout.height / 2f)
                    game.batch.end()
                    y -= 90f
                }
            } else {
                val teams = Db.leagueTeams(selectedLeague!!)
                val cols = 2
                val gap = 16f
                val tileW = (w - margin * 2 - gap) / cols
                val tileH = 90f
                var y = h - headerH - 30f - tileH
                teams.forEachIndexed { i, team ->
                    val col = i % cols
                    if (col == 0 && i > 0) y -= tileH + gap
                    val x = margin + col * (tileW + gap)
                    val rect = Rectangle(x, y, tileW, tileH)
                    teamRects.add(rect to team)
                    game.shapes.begin(ShapeRenderer.ShapeType.Filled)
                    game.shapes.setColor(0.10f, 0.14f, 0.22f, 1f)
                    game.shapes.rect(x, y, tileW, tileH)
                    game.shapes.setColor(team.primary)
                    game.shapes.rect(x, y, 10f, tileH)
                    game.shapes.end()
                    game.batch.begin()
                    game.font.color = Color.WHITE
                    game.font.data.setScale(1.2f)
                    layout.setText(game.font, Ui.fit(game.font, team.name, tileW - 30f))
                    game.font.draw(game.batch, layout, x + 20f, y + tileH / 2f + layout.height / 2f)
                    game.batch.end()
                }
            }
            return
        }

        // Hub mode
        val ml = game.masterLeague ?: return
        game.batch.begin()
        game.font.data.setScale(1.2f)
        game.font.color = Color(0.9f, 0.7f, 0.1f, 1f)
        layout.setText(game.font, "BUDGET: $${"%,d".format(ml.budget)}")
        game.font.draw(game.batch, layout, 40f, h - headerH - 30f)

        game.font.color = Color.WHITE
        layout.setText(game.font, "SEASON ${ml.seasonNumber}")
        game.font.draw(game.batch, layout, w - 40f - layout.width, h - headerH - 30f)

        game.font.color = Color(0.8f, 0.85f, 0.95f, 1f)
        game.font.data.setScale(1.4f)
        layout.setText(game.font, ml.playerTeam.name)
        game.font.draw(game.batch, layout, 40f, h - headerH - 70f)

        // Standings
        val sorted = ml.league.standings.sortedWith(compareByDescending<StandingsRow> { it.points }.thenByDescending { it.gd }.thenByDescending { it.gf })
        var y = h - headerH - 130f
        sorted.forEachIndexed { i, row ->
            val isPlayer = row.teamIdx == ml.league.playerTeamIdx
            if (isPlayer) {
                game.shapes.begin(ShapeRenderer.ShapeType.Filled)
                game.shapes.setColor(0.2f, 0.35f, 0.55f, 0.6f)
                game.shapes.rect(30f, y - 20f, w - 60f, 32f)
                game.shapes.end()
            }
            game.batch.begin()
            game.font.color = Color.WHITE
            game.font.data.setScale(1f)
            val line = "${i + 1}. ${Ui.fit(game.font, row.team.name, 250f)}  ${row.played}  ${row.won}-${row.drawn}-${row.lost}  ${row.gd}  ${row.points}pts"
            layout.setText(game.font, line)
            game.font.draw(game.batch, layout, 45f, y)
            game.batch.end()
            y -= 32f
        }

        // Buttons
        transfersRect.set(40f, 40f, 280f, 70f)
        game.batch.begin()
        Ui.button(game.batch, game.shapes, game.font, layout, "TRANSFERS",
            transfersRect.x, transfersRect.y, transfersRect.width, transfersRect.height,
            Color(0.2f, 0.55f, 0.55f, 1f), Color.WHITE)
        game.batch.end()

        if (ml.league.playerFixture() != null) {
            playRect.set(w - 340f, 40f, 300f, 70f)
            game.batch.begin()
            Ui.button(game.batch, game.shapes, game.font, layout, "PLAY NEXT MATCH",
                playRect.x, playRect.y, playRect.width, playRect.height,
                Color(0.2f, 0.7f, 0.3f, 1f), Color.WHITE)
            game.batch.end()
        }
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
