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
import kotlin.random.Random

class LeagueScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val backRect = Rectangle()
    private val playRect = Rectangle()
    private var seasonComplete = false

    // Table scrolling
    private var scrollY = 0f
    private var maxScrollY = 0f
    private var downX = 0f
    private var downY = 0f
    private var downScrollY = 0f
    private var touchMoved = false
    private var downAction: (() -> Unit)? = null

    override fun show() {
        val league = game.leagueState ?: run {
            game.setScreen(MenuScreen(game))
            return
        }

        scrollY = 0f
        maxScrollY = 0f
        touchMoved = false
        downAction = null

        // Apply pending result
        game.lastResult?.let { result ->
            applyResult(league, result)
            game.lastResult = null
        }

        // Check completion
        if (league.isComplete()) {
            seasonComplete = true
            val sorted = league.standings.sortedWith(
                compareByDescending<StandingsRow> { it.points }
                    .thenByDescending { it.gd }
                    .thenByDescending { it.gf }
            )
            if (sorted.firstOrNull()?.teamIdx == league.playerTeamIdx) {
                game.career.leagueTitles++
            }
            val champion = sorted.firstOrNull()?.team?.name ?: "Unknown"
            game.setScreen(SeasonEndScreen(game, sorted.map { it.team.name }, champion, league.name))
            return
        }
        seasonComplete = false

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x
                downY = tmp.y
                downScrollY = scrollY
                touchMoved = false
                downAction = null

                if (backRect.contains(tmp.x, tmp.y)) {
                    downAction = { game.setScreen(MenuScreen(game)) }
                    return true
                }
                if (playRect.contains(tmp.x, tmp.y)) {
                    downAction = { startNextMatch() }
                    return true
                }
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                val dx = abs(tmp.x - downX)
                val dy = abs(tmp.y - downY)
                if (dx > 8f || dy > 8f) touchMoved = true

                // Drag finger up => scroll down list (increase scrollY)
                if (dy > dx && maxScrollY > 0f) {
                    scrollY = (downScrollY + (tmp.y - downY)).coerceIn(0f, maxScrollY)
                }
                return true
            }

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (!touchMoved) downAction?.invoke()
                downAction = null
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

    private fun calcMaxScroll(h: Float, rowCount: Int): Float {
        val headerH = 70f
        val listTop = h - headerH - 65f
        val listBottom = 175f
        val rowH = 34f
        val visibleH = (listTop - listBottom).coerceAtLeast(1f)
        val totalH = rowCount * rowH
        return (totalH - visibleH).coerceAtLeast(0f)
    }

    override fun render(delta: Float) {
        Gdx.gl.glClearColor(0.04f, 0.06f, 0.10f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val league = game.leagueState ?: return

        playRect.set(0f, 0f, 0f, 0f)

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
        game.font.draw(
            game.batch, layout,
            backRect.x + backRect.width / 2f - layout.width / 2f,
            backRect.y + backRect.height / 2f + layout.height / 2f
        )

        // Round indicator
        game.font.data.setScale(1f)
        game.font.color = Color(0.85f, 0.7f, 0.15f, 1f)
        val roundText = "ROUND ${league.currentRound + 1} / ${league.fixtures.size}"
        layout.setText(game.font, roundText)
        game.font.draw(game.batch, layout, w - 40f - layout.width, h - headerH / 2f + layout.height / 2f)
        game.batch.end()

        // Standings table
        val sorted = league.standings.sortedWith(
            compareByDescending<StandingsRow> { it.points }
                .thenByDescending { it.gd }
                .thenByDescending { it.gf }
        )

        val colHeaderY = h - headerH - 28f
        val dividerY = colHeaderY - 14f
        val listTop = dividerY - 6f
        val listBottom = 175f
        val rowH = 34f
        val visibleH = (listTop - listBottom).coerceAtLeast(1f)
        val totalH = sorted.size * rowH
        maxScrollY = (totalH - visibleH).coerceAtLeast(0f)
        scrollY = scrollY.coerceIn(0f, maxScrollY)

        val colX = listOf(30f, 80f, 400f, 500f, 560f, 620f, 680f, 740f, 800f, 870f)

        // Header row
        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color(0.6f, 0.7f, 0.8f, 1f)
        game.font.data.setScale(0.9f)
        val headers = listOf("#", "TEAM", "P", "W", "D", "L", "GF", "GA", "GD", "PTS")
        headers.forEachIndexed { i, hdr ->
            layout.setText(game.font, hdr)
            game.font.draw(game.batch, layout, colX[i], colHeaderY)
        }
        if (maxScrollY > 0f) {
            game.font.color = Color(0.6f, 0.75f, 0.85f, 1f)
            game.font.data.setScale(0.85f)
            layout.setText(game.font, "Drag up/down to scroll")
            game.font.draw(game.batch, layout, w - 40f - layout.width, colHeaderY - 4f)
        }
        game.batch.end()

        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Line)
        game.shapes.setColor(1f, 1f, 1f, 0.2f)
        game.shapes.line(20f, dividerY, w - 20f, dividerY)
        game.shapes.end()

        // Rows
        sorted.forEachIndexed { i, row ->
            val rowBottom = listTop - (i + 1) * rowH + scrollY
            val rowTop = rowBottom + rowH - 2f

            if (rowTop <= listBottom || rowBottom >= listTop) return@forEachIndexed

            val isPlayer = row.teamIdx == league.playerTeamIdx
            if (isPlayer) {
                val rectBottom = maxOf(rowBottom, listBottom)
                val rectTop = minOf(rowTop, listTop)
                if (rectTop > rectBottom) {
                    game.shapes.projectionMatrix = proj
                    game.shapes.begin(ShapeRenderer.ShapeType.Filled)
                    game.shapes.setColor(0.2f, 0.35f, 0.55f, 0.6f)
                    game.shapes.rect(10f, rectBottom, w - 20f, rectTop - rectBottom)
                    game.shapes.end()
                }
            }

            val textY = rowBottom + 10f
            if (textY >= listBottom + 6f && textY <= listTop - 4f) {
                game.batch.projectionMatrix = proj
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
                    game.font.draw(game.batch, layout, colX[j], textY)
                }
                game.batch.end()
            }
        }

        // Scrollbar
        if (maxScrollY > 0f && totalH > visibleH) {
            val trackX = w - 20f
            val trackW = 6f
            val trackBottom = listBottom
            val trackTop = listTop
            val trackH = trackTop - trackBottom
            val thumbH = (trackH * (visibleH / totalH)).coerceAtLeast(30f)
            val thumbTravel = (trackH - thumbH).coerceAtLeast(1f)
            val thumbBottom = trackTop - thumbH - thumbTravel * (scrollY / maxScrollY)

            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(1f, 1f, 1f, 0.12f)
            game.shapes.rect(trackX, trackBottom, trackW, trackH)
            game.shapes.setColor(0.4f, 0.7f, 0.95f, 0.8f)
            game.shapes.rect(trackX, thumbBottom, trackW, thumbH)
            game.shapes.end()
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
            game.font.data.setScale(1.25f)
            val vsText = Ui.fit(game.font, "Next: ${playerTeam.name} vs ${oppTeam.name}", w - 80f)
            layout.setText(game.font, vsText)
            game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, 130f)

            playRect.set(w / 2f - 200f, 40f, 400f, 70f)
            Ui.button(
                game.batch, game.shapes, game.font, layout, "PLAY MATCH",
                playRect.x, playRect.y, playRect.width, playRect.height,
                Color(0.2f, 0.7f, 0.3f, 1f), Color.WHITE
            )
            game.batch.end()
        }
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}

class SeasonEndScreen(
    private val game: UdlGame,
    private val finalOrder: List<String>,
    private val champion: String,
    private val compName: String
) : Screen {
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
        game.font.data.setScale(2.4f)
        layout.setText(game.font, "$compName COMPLETE")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - 80f)

        game.font.color = Color.WHITE
        game.font.data.setScale(1.8f)
        layout.setText(game.font, Ui.fit(game.font, "CHAMPIONS: $champion", w - 100f))
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - 170f)

        game.font.data.setScale(1.2f)
        game.font.color = Color(0.75f, 0.85f, 0.95f, 1f)
        layout.setText(game.font, "FINAL STANDINGS")
        game.font.draw(game.batch, layout, 60f, h - 240f)

        game.font.data.setScale(1f)
        game.font.color = Color.WHITE

        val twoCols = finalOrder.size > 12
        val half = if (twoCols) (finalOrder.size + 1) / 2 else finalOrder.size
        val startY = h - 280f
        val rowStep = if (finalOrder.size > 20) 25f else 28f
        val leftX = 60f
        val rightX = w / 2f + 20f

        finalOrder.forEachIndexed { i, name ->
            val col = if (twoCols && i >= half) 1 else 0
            val rowInCol = if (col == 0) i else i - half
            val x = if (col == 0) leftX else rightX
            val y = startY - rowInCol * rowStep
            val txt = Ui.fit(game.font, "${i + 1}. $name", w / 2f - 90f)
            layout.setText(game.font, txt)
            game.font.draw(game.batch, layout, x, y)
        }

        continueRect.set(w / 2f - 200f, 30f, 400f, 70f)
        Ui.button(
            game.batch, game.shapes, game.font, layout, "CONTINUE",
            continueRect.x, continueRect.y, continueRect.width, continueRect.height,
            Color(0.2f, 0.7f, 0.3f, 1f), Color.WHITE
        )
        game.batch.end()
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
