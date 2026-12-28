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

class SquadScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val backRect = Rectangle()
    private val resetRect = Rectangle()
    private val starterRects = mutableListOf<Pair<Rectangle, Player>>()
    private val benchRects = mutableListOf<Pair<Rectangle, Player>>()

    private var selectedStarter: Player? = null
    private var team: Team = Db.allTeams().first()

    override fun show() {
        team = game.playerTeam ?: Db.allTeams().first()
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                if (backRect.contains(tmp.x, tmp.y)) { game.setScreen(MenuScreen(game)); return true }
                if (resetRect.contains(tmp.x, tmp.y)) { game.playerSquad = null; selectedStarter = null; return true }
                benchRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    val benchPlayer = it.second
                    val sel = selectedStarter
                    if (sel != null) {
                        swapPlayers(sel, benchPlayer)
                        selectedStarter = null
                    }
                    return true
                }
                starterRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    selectedStarter = it.second
                    return true
                }
                return true
            }
        }
    }

    private fun swapPlayers(starter: Player, benchPlayer: Player) {
        val currentSquad = game.playerSquad?.toMutableList() ?: run {
            val s = SquadExtras.starters(team, null).map { it.number }.toMutableList()
            s
        }
        val idx = currentSquad.indexOf(starter.number)
        if (idx >= 0) {
            currentSquad[idx] = benchPlayer.number
            game.playerSquad = currentSquad
        }
    }

    override fun render(delta: Float) {
        Gdx.gl.glClearColor(0.05f, 0.08f, 0.12f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight

        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.05f, 0.10f, 0.15f, 1f)
        game.shapes.rect(0f, 0f, w, h)
        game.shapes.end()

        val headerH = 70f
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.02f, 0.05f, 0.08f, 0.95f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        game.shapes.end()

        backRect.set(18f, h - headerH + 7f, 56f, 56f)
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.2f, 0.4f, 0.6f, 1f)
        game.shapes.rect(backRect.x, backRect.y, backRect.width, backRect.height)
        game.shapes.end()

        resetRect.set(w - 200f, h - headerH + 15f, 180f, 40f)
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.4f, 0.2f, 0.2f, 1f)
        game.shapes.rect(resetRect.x, resetRect.y, resetRect.width, resetRect.height)
        game.shapes.end()

        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color.WHITE
        game.font.data.setScale(1.8f)
        layout.setText(game.font, "MY SQUAD")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - headerH / 2f + layout.height / 2f)
        game.font.data.setScale(1.4f)
        layout.setText(game.font, "<")
        game.font.draw(game.batch, layout, backRect.x + backRect.width / 2f - layout.width / 2f, backRect.y + backRect.height / 2f + layout.height / 2f)
        game.font.data.setScale(1f)
        layout.setText(game.font, "RESET")
        game.font.draw(game.batch, layout, resetRect.x + resetRect.width / 2f - layout.width / 2f, resetRect.y + resetRect.height / 2f + layout.height / 2f)

        val starters = SquadExtras.starters(team, game.playerSquad)
        val bench = SquadExtras.bench(team, game.playerSquad)

        // Left column: Starting XI
        val margin = 40f
        val colW = w / 2f - margin * 1.5f
        val leftX = margin
        var y = h - headerH - 40f

        game.font.data.setScale(1.4f)
        game.font.color = Color(0.9f, 0.7f, 0.1f, 1f)
        layout.setText(game.font, "STARTING XI")
        game.font.draw(game.batch, layout, leftX, y)
        y -= 40f

        starterRects.clear()
        for ((i, p) in starters.withIndex()) {
            val rect = Rectangle(leftX, y - 34f, colW, 34f)
            starterRects.add(rect to p)
            val selected = selectedStarter?.number == p.number
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(if (selected) Color(0.4f, 0.3f, 0.1f, 1f) else Color(0.12f, 0.16f, 0.22f, 1f))
            game.shapes.rect(rect.x, rect.y, rect.width, rect.height)
            game.shapes.end()

            game.font.color = Color.WHITE
            game.font.data.setScale(1f)
            val stars = Forms.stars(team.short, p.number)
            val starStr = "★".repeat(stars) + "☆".repeat(5 - stars)
            layout.setText(game.font, "${i + 1}. [${p.number}] ${p.position} ${p.name}")
            game.font.draw(game.batch, layout, leftX + 8f, y - 22f)
            game.font.color = Color(0.9f, 0.8f, 0.3f, 1f)
            layout.setText(game.font, "$starStr  ${p.rating}")
            game.font.draw(game.batch, layout, leftX + colW - layout.width - 8f, y - 22f)
            y -= 38f
        }

        // Right column: Bench
        val rightX = w / 2f + margin / 2f
        y = h - headerH - 40f
        game.font.color = Color(0.9f, 0.7f, 0.1f, 1f)
        game.font.data.setScale(1.4f)
        layout.setText(game.font, "BENCH")
        game.font.draw(game.batch, layout, rightX, y)
        y -= 40f

        benchRects.clear()
        for (p in bench) {
            val rect = Rectangle(rightX, y - 34f, colW, 34f)
            benchRects.add(rect to p)

            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0.12f, 0.16f, 0.22f, 1f)
            game.shapes.rect(rect.x, rect.y, rect.width, rect.height)
            game.shapes.end()

            game.font.color = Color.WHITE
            game.font.data.setScale(1f)
            val stars = Forms.stars(team.short, p.number)
            val starStr = "★".repeat(stars) + "☆".repeat(5 - stars)
            layout.setText(game.font, "[${p.number}] ${p.position} ${p.name}")
            game.font.draw(game.batch, layout, rightX + 8f, y - 22f)
            game.font.color = Color(0.9f, 0.8f, 0.3f, 1f)
            layout.setText(game.font, "$starStr  ${p.rating}")
            game.font.draw(game.batch, layout, rightX + colW - layout.width - 8f, y - 22f)
            y -= 38f
        }

        // Hint at bottom
        if (selectedStarter != null) {
            game.font.color = Color(1f, 0.9f, 0.2f, 1f)
            game.font.data.setScale(1.2f)
            layout.setText(game.font, "TAP A BENCH PLAYER TO SWAP")
            game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, 30f)
        } else {
            game.font.color = Color(0.7f, 0.7f, 0.7f, 1f)
            game.font.data.setScale(1f)
            layout.setText(game.font, "Tap a starter, then a bench player to swap")
            game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, 30f)
        }
        game.batch.end()
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
