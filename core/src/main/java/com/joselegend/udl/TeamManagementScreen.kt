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

class TeamManagementScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val backRect = Rectangle()
    private val formationRect = Rectangle()

    private var team: Team? = null
    private var formationIndex = 0

    override fun show() {
        team = game.playerTeam ?: game.masterLeague?.playerTeam ?: Db.allTeams().first()
        val f = game.playerFormation ?: Db.formations.first()
        formationIndex = Db.formations.indexOfFirst { it.name == f.name }.coerceAtLeast(0)
        if (game.playerTeam == null) game.playerTeam = team

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                if (backRect.contains(tmp.x, tmp.y)) { game.setScreen(MenuScreen(game)); return true }
                if (formationRect.contains(tmp.x, tmp.y)) {
                    formationIndex = (formationIndex + 1) % Db.formations.size
                    game.playerFormation = Db.formations[formationIndex]
                    return true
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
        val t = team ?: return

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
        layout.setText(game.font, "TEAM MANAGEMENT")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - headerH / 2f + layout.height / 2f)
        game.font.data.setScale(1.4f)
        layout.setText(game.font, "<")
        game.font.draw(game.batch, layout, backRect.x + backRect.width / 2f - layout.width / 2f, backRect.y + backRect.height / 2f + layout.height / 2f)

        game.font.color = Color(0.9f, 0.7f, 0.1f, 1f)
        game.font.data.setScale(1.6f)
        layout.setText(game.font, t.name)
        game.font.draw(game.batch, layout, 40f, h - headerH - 30f)

        // Formation button
        formationRect.set(w - 320f, h - headerH - 60f, 280f, 50f)
        val f = Db.formations[formationIndex]
        game.font.color = Color.WHITE
        game.font.data.setScale(1.3f)
        Ui.button(game.batch, game.shapes, game.font, layout, "FORMATION: ${f.name}",
            formationRect.x, formationRect.y, formationRect.width, formationRect.height,
            Color(0.3f, 0.55f, 0.75f, 1f), Color.WHITE)

        // Squad list
        game.font.data.setScale(1f)
        game.font.color = Color(0.7f, 0.78f, 0.85f, 1f)
        layout.setText(game.font, "PLAYER                                    POS   OVR   FORM")
        game.font.draw(game.batch, layout, 40f, h - headerH - 90f)

        val players = t.players
        val rowH = 32f
        val startY = h - headerH - 125f
        players.forEachIndexed { i, p ->
            if (i > 16) return@forEachIndexed
            val y = startY - i * rowH
            if (y < 40f) return@forEachIndexed
            val isStarting = i < 11
            game.font.color = if (isStarting) Color.WHITE else Color(0.7f, 0.75f, 0.8f, 1f)
            val formStr = if (p.form > 0) "+${p.form}" else "${p.form}"
            val formColor = when {
                p.form > 0 -> Color(0.4f, 0.85f, 0.4f, 1f)
                p.form < 0 -> Color(0.9f, 0.35f, 0.35f, 1f)
                else -> Color(0.7f, 0.7f, 0.7f, 1f)
            }
            layout.setText(game.font, "${p.number}. ${p.name}")
            game.font.draw(game.batch, layout, 40f, y)
            layout.setText(game.font, p.position)
            game.font.draw(game.batch, layout, 720f, y)
            layout.setText(game.font, "${p.rating}")
            game.font.draw(game.batch, layout, 840f, y)
            game.font.color = formColor
            layout.setText(game.font, formStr)
            game.font.draw(game.batch, layout, 950f, y)
        }
        game.batch.end()
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
