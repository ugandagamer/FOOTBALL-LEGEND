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

                if (backRect.contains(tmp.x, tmp.y)) {
                    game.setScreen(MenuScreen(game))
                    return true
                }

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

        val headerH = 70f
        val margin = 40f
        val colGap = 30f
        val colW = (w - margin * 2 - colGap) / 2f
        val leftX = margin
        val rightX = margin + colW + colGap

        val rowH = 34f
        val listTop = h - headerH - 115f

        backRect.set(18f, h - headerH + 7f, 56f, 56f)
        formationRect.set(w - 320f, h - headerH - 60f, 280f, 45f)

        val starters = SquadExtras.starters(t, game.playerSquad)
        val bench = SquadExtras.bench(t, game.playerSquad)

        // 1) Draw all shapes first
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        // Background
        game.shapes.setColor(0.04f, 0.06f, 0.10f, 1f)
        game.shapes.rect(0f, 0f, w, h)

        // Header
        game.shapes.setColor(0.02f, 0.03f, 0.06f, 0.95f)
        game.shapes.rect(0f, h - headerH, w, headerH)

        // Back button
        game.shapes.setColor(0.2f, 0.4f, 0.6f, 1f)
        game.shapes.rect(backRect.x, backRect.y, backRect.width, backRect.height)

        // Formation button
        game.shapes.setColor(0.3f, 0.55f, 0.75f, 1f)
        game.shapes.rect(formationRect.x, formationRect.y, formationRect.width, formationRect.height)

        // Column header bars
        game.shapes.setColor(0.12f, 0.16f, 0.24f, 1f)
        game.shapes.rect(leftX, listTop, colW, 28f)
        game.shapes.rect(rightX, listTop, colW, 28f)

        // Starting XI rows
        starters.forEachIndexed { i, _ ->
            val y = listTop - 32f - i * rowH
            if (y >= 30f) {
                game.shapes.setColor(0.10f, 0.15f, 0.22f, 1f)
                game.shapes.rect(leftX, y - 24f, colW, rowH - 4f)
            }
        }

        // Bench rows
        bench.forEachIndexed { i, _ ->
            val y = listTop - 32f - i * rowH
            if (y >= 30f) {
                game.shapes.setColor(0.08f, 0.11f, 0.17f, 1f)
                game.shapes.rect(rightX, y - 24f, colW, rowH - 4f)
            }
        }

        game.shapes.end()

        // 2) Draw all text with SpriteBatch
        game.batch.projectionMatrix = proj
        game.batch.begin()

        // Header title
        game.font.color = Color.WHITE
        game.font.data.setScale(1.8f)
        layout.setText(game.font, "TEAM MANAGEMENT")
        game.font.draw(
            game.batch, layout,
            w / 2f - layout.width / 2f,
            h - headerH / 2f + layout.height / 2f
        )

        // Back arrow
        game.font.data.setScale(1.4f)
        layout.setText(game.font, "<")
        game.font.draw(
            game.batch, layout,
            backRect.x + backRect.width / 2f - layout.width / 2f,
            backRect.y + backRect.height / 2f + layout.height / 2f
        )

        // Team name + stats
        game.font.color = Color(0.9f, 0.7f, 0.1f, 1f)
        game.font.data.setScale(1.6f)
        layout.setText(game.font, Ui.fit(game.font, t.name, w - 420f))
        game.font.draw(game.batch, layout, margin, h - headerH - 32f)

        game.font.color = Color(0.75f, 0.85f, 0.95f, 1f)
        game.font.data.setScale(1f)
        layout.setText(
            game.font,
            "OVR ${t.overall}  ·  ATT ${t.attack}  ·  MID ${t.midfield}  ·  DEF ${t.defense}"
        )
        game.font.draw(game.batch, layout, margin, h - headerH - 62f)

        // Formation button text
        val f = Db.formations.getOrElse(formationIndex) { Db.formations.first() }
        game.font.color = Color.WHITE
        game.font.data.setScale(1.15f)
        val formText = Ui.fit(game.font, "FORMATION: ${f.name}", formationRect.width - 20f)
        layout.setText(game.font, formText)
        game.font.draw(
            game.batch, layout,
            formationRect.x + formationRect.width / 2f - layout.width / 2f,
            formationRect.y + formationRect.height / 2f + layout.height / 2f
        )

        // Column titles
        game.font.data.setScale(1f)
        game.font.color = Color(0.95f, 0.75f, 0.15f, 1f)
        layout.setText(game.font, "STARTING XI (${starters.size})")
        game.font.draw(game.batch, layout, leftX + 10f, listTop + 20f)

        layout.setText(game.font, "BENCH / RESERVES (${bench.size})")
        game.font.draw(game.batch, layout, rightX + 10f, listTop + 20f)

        // Column sub-headers (POS / OVR / FORM)
        game.font.color = Color(0.65f, 0.75f, 0.85f, 1f)
        game.font.data.setScale(0.85f)

        layout.setText(game.font, "POS")
        game.font.draw(game.batch, layout, leftX + colW - 150f, listTop - 18f)
        layout.setText(game.font, "OVR")
        game.font.draw(game.batch, layout, leftX + colW - 95f, listTop - 18f)
        layout.setText(game.font, "FORM")
        game.font.draw(game.batch, layout, leftX + colW - 50f, listTop - 18f)

        layout.setText(game.font, "POS")
        game.font.draw(game.batch, layout, rightX + colW - 150f, listTop - 18f)
        layout.setText(game.font, "OVR")
        game.font.draw(game.batch, layout, rightX + colW - 95f, listTop - 18f)
        layout.setText(game.font, "FORM")
        game.font.draw(game.batch, layout, rightX + colW - 50f, listTop - 18f)

        // Draw one column of players
        fun drawColumn(players: List<Player>, x: Float, startNumber: Int) {
            players.forEachIndexed { i, p ->
                val y = listTop - 32f - i * rowH
                if (y < 36f) return@forEachIndexed

                game.font.color = Color.WHITE
                game.font.data.setScale(0.95f)
                val label = "${startNumber + i}. [${p.number}] ${p.name}"
                layout.setText(game.font, Ui.fit(game.font, label, colW - 210f))
                game.font.draw(game.batch, layout, x + 10f, y - 3f)

                game.font.color = Color(0.8f, 0.9f, 1f, 1f)
                layout.setText(game.font, p.position)
                game.font.draw(game.batch, layout, x + colW - 150f, y - 3f)

                game.font.color = Color(0.95f, 0.85f, 0.35f, 1f)
                layout.setText(game.font, "${p.rating}")
                game.font.draw(game.batch, layout, x + colW - 95f, y - 3f)

                val formStr = if (p.form > 0) "+${p.form}" else "${p.form}"
                game.font.color = when {
                    p.form > 0 -> Color(0.4f, 0.85f, 0.4f, 1f)
                    p.form < 0 -> Color(0.9f, 0.35f, 0.35f, 1f)
                    else -> Color(0.65f, 0.65f, 0.65f, 1f)
                }
                layout.setText(game.font, formStr)
                game.font.draw(game.batch, layout, x + colW - 50f, y - 3f)
            }
        }

        drawColumn(starters, leftX, 1)
        drawColumn(bench, rightX, starters.size + 1)

        game.batch.end()
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
