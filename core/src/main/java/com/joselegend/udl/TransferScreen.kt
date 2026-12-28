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
    private val scroll = ScrollState()
    private val backRect = Rectangle()
    private val teamRects = mutableListOf<Pair<Rectangle, Team>>()
    private val buyRects = mutableListOf<Pair<Rectangle, Pair<Team, Player>>>()

    private var selectedTeam: Team? = null
    private var downX = 0f; private var downY = 0f
    private var downAction: (() -> Unit)? = null
    private var touchMoved = false
    private var feedback = ""

    private val buyerTeam: Team? get() = game.masterLeague?.playerTeam ?: game.playerTeam
    private val budget: Int get() = game.masterLeague?.budget ?: 0

    override fun show() {
        scroll.reset()
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x; downY = tmp.y; touchMoved = false
                scroll.touchDown(tmp.y)
                downAction = null
                if (backRect.contains(tmp.x, tmp.y)) { downAction = { handleBack() }; return true }
                teamRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    val team = it.second
                    downAction = { selectedTeam = team; scroll.reset(); refreshScroll() }
                    return true
                }
                buyRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    val (team, player) = it.second
                    downAction = { buyPlayer(team, player) }
                    return true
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
        refreshScroll()
    }

    private fun handleBack() {
        if (selectedTeam != null) { selectedTeam = null; scroll.reset(); refreshScroll() }
        else {
            if (game.masterLeague != null) game.setScreen(MasterLeagueScreen(game))
            else game.setScreen(MenuScreen(game))
        }
    }

    private fun refreshScroll() {
        val h = viewport.worldHeight
        val headerH = 70f
        if (selectedTeam == null) {
            val contentH = Db.allTeams().size * 60f + 100f
            scroll.maxOffset = maxOf(0f, contentH - (h - headerH - 40f))
        } else {
            val players = selectedTeam?.players?.size ?: 0
            val contentH = players * 70f + 100f
            scroll.maxOffset = maxOf(0f, contentH - (h - headerH - 40f))
        }
    }

    private fun buyPlayer(fromTeam: Team, player: Player) {
        val ml = game.masterLeague
        val buyer = buyerTeam ?: run { feedback = "No team selected"; return }
        if (ml == null) { feedback = "Master League mode required"; return }
        if (player.price > ml.budget) { feedback = "Not enough budget"; return }
        if (buyer == fromTeam) { feedback = "Cannot buy from own team"; return }
        fromTeam.players.remove(player)
        buyer.players.add(player)
        ml.budget -= player.price
        feedback = "Bought ${player.name} for $${"%,d".format(player.price)}"
    }

    override fun render(delta: Float) {
        scroll.update(delta)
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
        layout.setText(game.font, "TRANSFER MARKET")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - headerH / 2f + layout.height / 2f)
        game.font.data.setScale(1.4f)
        layout.setText(game.font, "<")
        game.font.draw(game.batch, layout, backRect.x + backRect.width / 2f - layout.width / 2f, backRect.y + backRect.height / 2f + layout.height / 2f)

        game.font.data.setScale(1f)
        game.font.color = Color(0.9f, 0.7f, 0.1f, 1f)
        val budgetText = if (game.masterLeague != null) "Budget: $${"%,d".format(budget)}" else "Master League mode only"
        layout.setText(game.font, budgetText)
        game.font.draw(game.batch, layout, w - 40f - layout.width, h - headerH / 2f + layout.height / 2f)

        if (feedback.isNotEmpty()) {
            game.font.color = Color(0.5f, 1f, 0.5f, 1f)
            game.font.data.setScale(1f)
            layout.setText(game.font, feedback)
            game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - headerH - 20f)
        }
        game.batch.end()

        teamRects.clear(); buyRects.clear()
        val margin = 40f
        val scrollOffset = scroll.offset

        if (selectedTeam == null) {
            val teams = Db.allTeams()
            var y = h - headerH - 60f + scrollOffset
            teams.forEach { t ->
                if (y + 60f < 0f || y > h - headerH) { y -= 60f; return@forEach }
                val rect = Rectangle(margin, y, w - margin * 2, 55f)
                teamRects.add(rect to t)
                game.shapes.begin(ShapeRenderer.ShapeType.Filled)
                game.shapes.setColor(0.10f, 0.14f, 0.22f, 1f)
                game.shapes.rect(rect.x, rect.y, rect.width, rect.height)
                game.shapes.setColor(t.primary)
                game.shapes.rect(rect.x, rect.y, 8f, rect.height)
                game.shapes.end()
                game.batch.begin()
                game.font.color = Color.WHITE
                game.font.data.setScale(1.1f)
                layout.setText(game.font, "${t.name}  (${t.league})")
                game.font.draw(game.batch, layout, rect.x + 24f, rect.y + rect.height / 2f + layout.height / 2f)
                game.batch.end()
                y -= 60f
            }
        } else {
            val team = selectedTeam!!
            val sorted = team.players.sortedByDescending { it.rating }
            var y = h - headerH - 60f + scrollOffset
            sorted.forEach { p ->
                if (y + 65f < 0f || y > h - headerH) { y -= 70f; return@forEach }
                val rect = Rectangle(margin, y, w - margin * 2 - 180f, 65f)
                val btnRect = Rectangle(w - margin - 160f, y + 5f, 160f, 55f)
                buyRects.add(btnRect to (team to p))

                game.shapes.begin(ShapeRenderer.ShapeType.Filled)
                game.shapes.setColor(0.10f, 0.14f, 0.22f, 1f)
                game.shapes.rect(rect.x, rect.y, rect.width, rect.height)
                game.shapes.end()

                game.batch.begin()
                game.font.color = Color.WHITE
                game.font.data.setScale(1.1f)
                layout.setText(game.font, "${p.number}. ${p.name}")
                game.font.draw(game.batch, layout, rect.x + 20f, rect.y + rect.height - 22f)
                game.font.color = Color(0.75f, 0.85f, 0.95f, 1f)
                game.font.data.setScale(0.9f)
                layout.setText(game.font, "${p.position}  OVR ${p.rating}  $${"%,d".format(p.price)}")
                game.font.draw(game.batch, layout, rect.x + 20f, rect.y + 22f)

                val canBuy = game.masterLeague != null && p.price <= budget
                game.font.data.setScale(1f)
                Ui.button(game.batch, game.shapes, game.font, layout, "BUY",
                    btnRect.x, btnRect.y, btnRect.width, btnRect.height,
                    if (canBuy) Color(0.2f, 0.7f, 0.3f, 1f) else Color(0.4f, 0.4f, 0.4f, 1f), Color.WHITE)
                game.batch.end()
                y -= 70f
            }
        }
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true); refreshScroll() }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
