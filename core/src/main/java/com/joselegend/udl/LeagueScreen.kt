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
import kotlin.random.Random

class LeagueScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val backRect = Rectangle()
    private val playRect = Rectangle()
    private val seasonOverRect = Rectangle()
    private var seasonComplete = false

    override fun show() {
        val league = game.leagueState ?: run { game.setScreen(MenuScreen(game)); return }
        // Apply pending result
        game.lastResult?.let { result ->
            applyResult(league, result)
            game.lastResult = null
        }
        // Check completion
        if (league.isComplete()) {
            seasonComplete = true
            // Award trophy if player won
            val sorted = league.standings.sortedWith(compareByDescending<StandingsRow> { it.points }.thenByDescending { it.gd }.thenByDescending { it.gf })
            if (sorted.firstOrNull()?.teamIdx == league.playerTeamIdx) {
                game.career.leagueTitles++
            }
            game.setScreen(SeasonEndScreen(game, sorted.map { it.team.name }, sorted.first().team.name, league.name))
            return
        }
        seasonComplete = false
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                if (backRect.contains(tmp.x, tmp.y)) { game.setScreen(MenuScreen(game)); return true }
                if (playRect.contains(tmp.x, tmp.y)) startNextMatch(); return true
                return true
            }
        }
    }

    private fun startNextMatch() {
        val league = game.leagueState ?: return
        val fixture = league.playerFixture() ?: return
        val playerIdx = league.playerTeamIdx
        val oppIdx = if (fixture.first == playerIdx) fixture.second else fixture.first
        game.playerTeam = league.teams[playerIdx]
        game.opponentTeam = league.teams[oppIdx]
        game.playerFormation = game.playerFormation ?: Db.formations.first()
        game.matchContext = MatchContext.LEAGUE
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

        // Simulate other matches in round
        val roundFixtures = league.fixtures[league.currentRound]
        for ((a, b) in roundFixtures) {
            if ((a == homeIdx && b == awayIdx) || (a == awayIdx && b == homeIdx)) continue
            val (sa, sb) = simulateMatch(league.teams[a], league.teams[b])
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

    private fun simulateMatch(a: Team, b: Team): Pair<Int, Int> {
        val aStr = a.overall + Random.nextInt(-5, 6)
        val bStr = b.overall + Random.nextInt(-5, 6)
        val ag = Random.nextInt(0, 4)
        val bg = Random.nextInt(0, 4)
        return if (ag == bg) {
            if (aStr >= bStr) (ag + 1) to bg else ag to (bg + 1)
        } else ag to bg
    }

    override fun render(delta: Float) {
        Gdx.gl.glClearColor(0.04f, 0.06f, 0.10f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val league = game.leagueState ?: return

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
        game.font.data.setScale(1.6f)
        layout.setText(game.font, league.name)
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - headerH / 2f + layout.height / 2f)
        game.font.data.setScale(1.4f)
        layout.setText(game.font, "<")
        game.font.draw(game.batch, layout, backRect.x + backRect.width / 2f - layout.width / 2f, backRect.y + backRect.height / 2f + layout.height / 2f)

        // Round indicator
        game.font.data.setScale(1f)
        game.font.color = Color(0.85f, 0.7f, 0.15f, 1f)
        val roundText = "ROUND ${league.currentRound + 1} / ${league.fixtures.size}"
        layout.setText(game.font, roundText)
        game.font.draw(game.batch, layout, w - 40f - layout.width, h - headerH / 2f + layout.height / 2f)
        game.batch.end()

        // Standings table
        val sorted = league.standings.sortedWith(compareByDescending<StandingsRow> { it.points }.thenByDescending { it.gd }.thenByDescending { it.gf })
        val tableTop = h - headerH - 40f
        val rowH = 36f
        val colX = listOf(30f, 80f, 400f, 500f, 560f, 620f, 680f, 740f, 800f, 870f)

        // Header row
        game.batch.begin()
        game.font.color = Color(0.6f, 0.7f, 0.8f, 1f)
        game.font.data.setScale(0.9f)
        val headers = listOf("#", "TEAM", "P", "W", "D", "L", "GF", "GA", "GD", "PTS")
        headers.forEachIndexed { i, hdr ->
            layout.setText(game.font, hdr)
            game.font.draw(game.batch, layout, colX[i], tableTop)
        }
        game.batch.end()

        game.shapes.begin(ShapeRenderer.ShapeType.Line)
        game.shapes.setColor(1f, 1f, 1f, 0.2f)
        game.shapes.line(20f, tableTop - 12f, w - 20f, tableTop - 12f)
        game.shapes.end()

        // Rows
        sorted.forEachIndexed { i, row ->
            val y = tableTop - 36f - i * rowH
            val isPlayer = row.teamIdx == league.playerTeamIdx
            if (isPlayer) {
                game.shapes.begin(ShapeRenderer.ShapeType.Filled)
                game.shapes.setColor(0.2f, 0.35f, 0.55f, 0.6f)
                game.shapes.rect(10f, y - 14f, w - 20f, rowH - 4f)
                game.shapes.end()
            }
            game.batch.begin()
            game.font.color = if (isPlayer) Color.WHITE else Color(0.85f, 0.9f, 0.95f, 1f)
            game.font.data.setScale(1f)

            val rowData = listOf(
                "${i + 1}", row.team.name, "${row.played}", "${row.won}",
                "${row.drawn}", "${row.lost}", "${row.gf}", "${row.ga}",
                "${row.gd}", "${row.points}"
            )
            rowData.forEachIndexed { j, txt ->
                val display = if (j == 1) Ui.fit(game.font, txt, 300f) else txt
                layout.setText(game.font, display)
                game.font.draw(game.batch, layout, colX[j], y + 6f)
            }
            game.batch.end()
        }

        // Player's next fixture button
        val fixture = league.playerFixture()
        if (fixture != null) {
            val playerIdx = league.playerTeamIdx
            val oppIdx = if (fixture.first == playerIdx) fixture.second else fixture.first
            val oppTeam = league.teams[oppIdx]
            val playerTeam = league.teams[playerIdx]

            game.batch.projectionMatrix = proj
            game.batch.begin()
            game.font.color = Color.WHITE
            game.font.data.setScale(1.3f)
            val vsText = "Next: ${playerTeam.short} vs ${oppTeam.short}"
            layout.setText(game.font, vsText)
            game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, 130f)

            playRect.set(w / 2f - 200f, 40f, 400f, 70f)
            Ui.button(game.batch, game.shapes, game.font, layout, "PLAY MATCH",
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

class SeasonEndScreen(private val game: UdlGame, private val finalOrder: List<String>, private val champion: String, private val compName: String) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val continueRect = Rectangle()

    override fun show() {
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                if (continueRect.contains(tmp.x, tmp.y)) {
                    game.leagueState = null
                    game.masterLeague = null
                    game.setScreen(MenuScreen(game))
                }
                return true
            }
        }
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

        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color(0.9f, 0.7f, 0.1f, 1f)
        game.font.data.setScale(2.6f)
        layout.setText(game.font, "$compName COMPLETE")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - 90f)

        game.font.color = Color.WHITE
        game.font.data.setScale(2f)
        layout.setText(game.font, "CHAMPIONS: $champion")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - 200f)

        game.font.data.setScale(1.2f)
        game.font.color = Color(0.75f, 0.85f, 0.95f, 1f)
        layout.setText(game.font, "FINAL STANDINGS")
        game.font.draw(game.batch, layout, 60f, h - 280f)

        game.font.data.setScale(1f)
        game.font.color = Color.WHITE
        finalOrder.forEachIndexed { i, name ->
            layout.setText(game.font, "${i + 1}. $name")
            game.font.draw(game.batch, layout, 60f, h - 320f - i * 32f)
        }

        continueRect.set(w / 2f - 200f, 30f, 400f, 70f)
        Ui.button(game.batch, game.shapes, game.font, layout, "CONTINUE",
            continueRect.x, continueRect.y, continueRect.width, continueRect.height,
            Color(0.2f, 0.7f, 0.3f, 1f), Color.WHITE)
        game.batch.end()
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
