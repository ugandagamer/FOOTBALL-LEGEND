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

class CareerScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val backRect = Rectangle()

    private data class StatCard(val label: String, val value: String, val col: Int, val row: Int)

    override fun show() {
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                if (backRect.contains(tmp.x, tmp.y)) game.setScreen(MenuScreen(game))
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
        val c = game.career

        val headerH = 70f
        val margin = 40f
        val gap = 20f
        val cardW = (w - margin * 2 - gap) / 2f
        val cardH = 90f
        val topStart = h - headerH - 30f - cardH

        val cards = listOf(
            StatCard("MATCHES PLAYED", "${c.matches}", 0, 0),
            StatCard("WINS", "${c.wins}", 1, 0),
            StatCard("DRAWS", "${c.draws}", 0, 1),
            StatCard("LOSSES", "${c.losses}", 1, 1),
            StatCard("GOALS FOR", "${c.goalsFor}", 0, 2),
            StatCard("GOALS AGAINST", "${c.goalsAgainst}", 1, 2),
            StatCard("LEAGUE TITLES", "${c.leagueTitles}", 0, 3),
            StatCard(
                "TROPHIES",
                "${c.tournamentTitles + c.cupTitles + c.leagueTitles}",
                1, 3
            )
        )

        // 1) Background, header, back button, and card frames using ShapeRenderer
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        game.shapes.setColor(0.04f, 0.06f, 0.10f, 1f)
        game.shapes.rect(0f, 0f, w, h)

        game.shapes.setColor(0.02f, 0.03f, 0.06f, 0.95f)
        game.shapes.rect(0f, h - headerH, w, headerH)

        backRect.set(18f, h - headerH + 7f, 56f, 56f)
        game.shapes.setColor(0.2f, 0.4f, 0.6f, 1f)
        game.shapes.rect(backRect.x, backRect.y, backRect.width, backRect.height)

        for (card in cards) {
            val x = margin + card.col * (cardW + gap)
            val y = topStart - card.row * (cardH + gap)

            game.shapes.setColor(0.10f, 0.14f, 0.22f, 1f)
            game.shapes.rect(x, y, cardW, cardH)

            game.shapes.setColor(0.9f, 0.7f, 0.1f, 1f)
            game.shapes.rect(x, y, 6f, cardH)
        }
        game.shapes.end()

        // 2) All text using SpriteBatch
        game.batch.projectionMatrix = proj
        game.batch.begin()

        game.font.color = Color.WHITE
        game.font.data.setScale(1.8f)
        layout.setText(game.font, "CAREER")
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

        for (card in cards) {
            val x = margin + card.col * (cardW + gap)
            val y = topStart - card.row * (cardH + gap)

            game.font.color = Color(0.7f, 0.78f, 0.85f, 1f)
            game.font.data.setScale(1f)
            layout.setText(game.font, card.label)
            game.font.draw(game.batch, layout, x + 20f, y + cardH - 24f)

            game.font.color = Color.WHITE
            game.font.data.setScale(2.2f)
            layout.setText(game.font, card.value)
            game.font.draw(game.batch, layout, x + 20f, y + 38f)
        }

        game.batch.end()
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
