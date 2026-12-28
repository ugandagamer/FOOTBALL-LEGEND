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

class TransferScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val backRect = Rectangle()
    private val scroll = ScrollState()
    private val playerRects = mutableListOf<Pair<Rectangle, Player>>()
    private var team: Team = Db.allTeams().first()
    private var message = ""
    private var messageTimer = 0f

    private var downX = 0f
    private var downY = 0f
    private var downPlayer: Player? = null
    private var touchMoved = false

    override fun show() {
        team = game.playerTeam ?: Db.allTeams().first()
        scroll.reset()
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x; downY = tmp.y; touchMoved = false
                scroll.touchDown(tmp.y)
                if (backRect.contains(tmp.x, tmp.y)) { game.setScreen(MenuScreen(game)); return true }
                downPlayer = playerRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.second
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
                if (!touchMoved && downPlayer != null) {
                    buyPlayer(downPlayer!!)
                }
                downPlayer = null
                return true
            }
        }
    }

    private fun buyPlayer(p: Player) {
        val cost = Budgets.cost(p)
        if (!Budgets.deduct(team.short, cost)) {
            message = "Not enough budget! Need ${Budgets.format(cost)}"
            messageTimer = 2f
            return
        }
        SquadExtras.add(team.short, p)
        message = "Signed ${p.name} for ${Budgets.format(cost)}"
        messageTimer = 2f
    }

    override fun render(delta: Float) {
        scroll.update(delta)
        if (messageTimer > 0f) messageTimer -= delta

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

        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color.WHITE
        game.font.data.setScale(1.8f)
        layout.setText(game.font, "TRANSFER MARKET")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - headerH / 2f + layout.height / 2f)
        game.font.data.setScale(1.4f)
        layout.setText(game.font, "<")
        game.font.draw(game.batch, layout, backRect.x + backRect.width / 2f - layout.width / 2f, backRect.y + backRect.height / 2f + layout.height / 2f)

        game.font.data.setScale(1.2f)
        game.font.color = Color(0.9f, 0.7f, 0.1f, 1f)
        layout.setText(game.font, "Budget: ${Budgets.format(Budgets.get(team.short))}")
        game.font.draw(game.batch, layout, w - 24f - layout.width, h - headerH / 2f + layout.height / 2f)
        game.batch.end()

        // Available players = same league, different team
        val available = Db.teamsInLeague(team.league)
            .filter { it.short != team.short }
            .flatMap { it.players.take(11) }
            .sortedByDescending { it.rating }

        val rowH = 66f
        val gap = 10f
        val margin = 40f
        val rowW = w - margin * 2
        val contentH = available.size * (rowH + gap) + margin * 2
        scroll.maxOffset = maxOf(0f, contentH - (h - headerH - 60f))

        val scrollOffset = scroll.offset
        playerRects.clear()

        game.batch.projectionMatrix = proj
        available.forEachIndexed { i, p ->
            val y = h - headerH - 20f - rowH - i * (rowH + gap) + scrollOffset
            val rect = Rectangle(margin, y, rowW, rowH)
            playerRects.add(rect to p)
            if (y + rowH < 0f || y > h - headerH) return@forEachIndexed

            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0.12f, 0.16f, 0.22f, 1f)
            game.shapes.rect(rect.x, rect.y, rect.width, rect.height)
            game.shapes.setColor(0.5f, 0.4f, 0.1f, 1f)
            game.shapes.rect(rect.x, rect.y, 8f, rect.height)
            game.shapes.end()

            game.batch.projectionMatrix = proj
            game.batch.begin()
            game.font.color = Color.WHITE
            game.font.data.setScale(1.1f)
            layout.setText(game.font, "${p.position} ${p.name}")
            game.font.draw(game.batch, layout, rect.x + 20f, rect.y + rowH - 22f)
            game.font.color = Color(0.7f, 0.85f, 0.95f, 1f)
            game.font.data.setScale(0.9f)
            layout.setText(game.font, "OVR ${p.rating}")
            game.font.draw(game.batch, layout, rect.x + 20f, rect.y + 20f)

            game.font.color = Color(0.9f, 0.7f, 0.1f, 1f)
            game.font.data.setScale(1.2f)
            layout.setText(game.font, Budgets.format(Budgets.cost(p)))
            game.font.draw(game.batch, layout, rect.x + rect.width - layout.width - 20f, rect.y + rowH / 2f + layout.height / 2f)
            game.batch.end()
        }

        if (messageTimer > 0f) {
            game.batch.projectionMatrix = proj
            game.batch.begin()
            game.font.color = Color(1f, 0.9f, 0.2f, 1f)
            game.font.data.setScale(1.4f)
            layout.setText(game.font, message)
            game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, 30f)
            game.batch.end()
        }
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
