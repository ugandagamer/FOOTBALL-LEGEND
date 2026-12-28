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

class ResultsScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val continueRect = Rectangle()

    override fun show() {
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                if (continueRect.contains(tmp.x, tmp.y)) continueFromResults()
                return true
            }
        }
    }

    private fun continueFromResults() {
        val ctx = game.matchContext
        game.matchContext = MatchContext.QUICK
        when (ctx) {
            MatchContext.QUICK -> {
                // No consumer for a quick-match result -> discard it so it
                // doesn't leak into the next league / tournament start.
                game.lastResult = null
                game.setScreen(MenuScreen(game))
            }
            MatchContext.LEAGUE -> game.setScreen(LeagueScreen(game))
            MatchContext.MASTER_LEAGUE -> game.setScreen(MasterLeagueScreen(game))
            MatchContext.TOURNAMENT -> game.setScreen(TournamentsScreen(game))
        }
    }

    private fun readable(c: Color): Color {
        val lum = 0.299f * c.r + 0.587f * c.g + 0.114f * c.b
        return if (lum < 0.35f) Color(0.95f, 0.95f, 0.95f, 1f) else c
    }

    override fun render(delta: Float) {
        Gdx.gl.glClearColor(0.04f, 0.06f, 0.10f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val result = game.lastResult

        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.04f, 0.06f, 0.10f, 1f)
        game.shapes.rect(0f, 0f, w, h)
        game.shapes.end()

        if (result == null) {
            game.batch.projectionMatrix = proj
            game.batch.begin()
            game.font.color = Color.WHITE
            game.font.data.setScale(2f)
            layout.setText(game.font, "NO RESULT")
            game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h / 2f)
            game.batch.end()
            return
        }

        // Header
        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color.WHITE
        game.font.data.setScale(2f)
        layout.setText(game.font, "MATCH RESULT")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - 60f)
        game.batch.end()

        // Score card
        val cardY = h - 260f
        val cardH = 180f
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.08f, 0.12f, 0.18f, 1f)
        game.shapes.rect(w / 2f - 400f, cardY, 800f, cardH)
        game.shapes.end()

        game.batch.begin()
        game.font.data.setScale(1.6f)
        game.font.color = readable(result.homeTeam.primary)
        layout.setText(game.font, Ui.fit(game.font, result.homeTeam.name, 380f))
        game.font.draw(game.batch, layout, w / 2f - 200f - layout.width, cardY + cardH - 50f)

        game.font.color = readable(result.awayTeam.primary)
        layout.setText(game.font, Ui.fit(game.font, result.awayTeam.name, 380f))
        game.font.draw(game.batch, layout, w / 2f + 200f, cardY + cardH - 50f)

        game.font.color = Color.WHITE
        game.font.data.setScale(4f)
        layout.setText(game.font, "${result.homeScore} - ${result.awayScore}")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, cardY + 60f)
        game.batch.end()

        // Goals — cap lines so they can't run into the STATS block
        val goalsY = cardY - 40f
        val playerGoals = result.goals.filter { it.team == 0 }
        val oppGoals = result.goals.filter { it.team == 1 }

        val maxGoalLines = 6
        val goalLineH = 24f
        val displayedPlayerGoals = playerGoals.take(maxGoalLines)
        val displayedOppGoals = oppGoals.take(maxGoalLines)
        val extraPlayer = (playerGoals.size - displayedPlayerGoals.size).coerceAtLeast(0)
        val extraOpp = (oppGoals.size - displayedOppGoals.size).coerceAtLeast(0)
        val overflowLine = if (extraPlayer > 0 || extraOpp > 0) 1 else 0
        val linesUsed = maxOf(displayedPlayerGoals.size, displayedOppGoals.size) + overflowLine
        val statsY = goalsY - 30f - linesUsed * goalLineH - 26f

        game.batch.begin()
        game.font.data.setScale(1.2f)
        game.font.color = Color.WHITE
        layout.setText(game.font, "GOALS")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, goalsY)

        game.font.data.setScale(1f)
        game.font.color = Color(0.75f, 0.85f, 0.95f, 1f)

        var gy = goalsY - 30f
        displayedPlayerGoals.forEach { g ->
            layout.setText(game.font, "${g.minute}' ${g.scorer}")
            game.font.draw(game.batch, layout, 60f, gy)
            gy -= goalLineH
        }
        if (extraPlayer > 0) {
            layout.setText(game.font, "+$extraPlayer more")
            game.font.draw(game.batch, layout, 60f, gy)
        }

        gy = goalsY - 30f
        displayedOppGoals.forEach { g ->
            layout.setText(game.font, "${g.scorer} ${g.minute}'")
            game.font.draw(game.batch, layout, w - 60f - layout.width, gy)
            gy -= goalLineH
        }
        if (extraOpp > 0) {
            layout.setText(game.font, "+$extraOpp more")
            game.font.draw(game.batch, layout, w - 60f - layout.width, gy)
        }
        game.batch.end()

        // Stats — position depends on how many goal lines were actually drawn
        game.batch.begin()
        game.font.color = Color(0.9f, 0.7f, 0.1f, 1f)
        game.font.data.setScale(1.2f)
        layout.setText(game.font, "STATS")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, statsY)

        game.font.color = Color.WHITE
        game.font.data.setScale(1.1f)
        val homePoss = (result.homePossession * 100).toInt()
        val awayPoss = 100 - homePoss
        layout.setText(game.font, "Possession")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, statsY - 40f)

        layout.setText(game.font, "$homePoss%")
        game.font.draw(game.batch, layout, w / 2f - 200f - layout.width, statsY - 40f)

        layout.setText(game.font, "$awayPoss%")
        game.font.draw(game.batch, layout, w / 2f + 200f, statsY - 40f)

        layout.setText(game.font, "Shots")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, statsY - 80f)

        layout.setText(game.font, "${result.homeShots}")
        game.font.draw(game.batch, layout, w / 2f - 200f - layout.width, statsY - 80f)

        layout.setText(game.font, "${result.awayShots}")
        game.font.draw(game.batch, layout, w / 2f + 200f, statsY - 80f)
        game.batch.end()

        // Continue button
        continueRect.set(w / 2f - 200f, 30f, 400f, 70f)
        game.batch.begin()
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
