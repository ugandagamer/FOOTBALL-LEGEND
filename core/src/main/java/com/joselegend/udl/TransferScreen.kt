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
    private var downX = 0f
    private var downY = 0f
    private var downAction: (() -> Unit)? = null
    private var touchMoved = false
    private var feedback = ""

    private val buyerTeam: Team? get() = game.masterLeague?.playerTeam ?: game.playerTeam
    private val budget: Int get() = game.masterLeague?.budget ?: 0

    override fun show() {
        scroll.reset()
        feedback = ""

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
        if (selectedTeam != null) {
            selectedTeam = null; scroll.reset(); refreshScroll()
        } else {
            if (game.masterLeague != null) game.setScreen(MasterLeagueScreen(game))
            else game.setScreen(MenuScreen(game))
        }
    }

    private fun refreshScroll() {
        val h = viewport.worldHeight
        val headerH = 70f
        val visibleH = (h - headerH - 40f).coerceAtLeast(1f)
        if (selectedTeam == null) {
            val contentH = Db.allTeams().size * 60f + 100f
            scroll.maxOffset = maxOf(0f, contentH - visibleH)
        } else {
            val players = selectedTeam?.players?.size ?: 0
            val contentH = players * 70f + 100f
            scroll.maxOffset = maxOf(0f, contentH - visibleH)
        }
    }

    private fun buyPlayer(fromTeam: Team, player: Player) {
        val ml = game.masterLeague
        val buyer = buyerTeam ?: run { feedback = "No team selected"; return }
        if (ml == null) { feedback = "Master League mode required"; return }
        if (player.price > ml.budget) { feedback = "Not enough budget"; return }
        if (buyer == fromTeam) { feedback = "Cannot buy from own team"; return }
        if (!fromTeam.players.remove(player)) { feedback = "Player no longer available"; return }
        buyer.players.add(player)
        ml.budget -= player.price
        feedback = "Bought ${player.name} for \$${"%,d".format(player.price)}"
    }

    private fun formatPrice(v: Int): String = "\$" + "%,d".format(v)

    override fun render(delta: Float) {
        scroll.update(delta)
        Gdx.gl.glClearColor(0.04f, 0.06f, 0.10f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()

        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val headerH = 70f
        val margin = 40f
        val scrollOffset = scroll.offset

        backRect.set(18f, h - headerH + 7f, 56f, 56f)

        // ------------------------------------------------------------
        // 1) Full-screen background
        // ------------------------------------------------------------
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.04f, 0.06f, 0.10f, 1f)
        game.shapes.rect(0f, 0f, w, h)
        game.shapes.end()

        // ------------------------------------------------------------
        // 2) Scrollable content (drawn before header so header overlays it)
        // ------------------------------------------------------------
        teamRects.clear()
        buyRects.clear()

        if (selectedTeam == null) {
            drawTeamList(proj, w, h, headerH, margin, scrollOffset)
        } else {
            drawPlayerList(proj, w, h, headerH, margin, scrollOffset, selectedTeam!!)
        }

        // ------------------------------------------------------------
        // 3) Header (drawn on top of scrolled content)
        // ------------------------------------------------------------
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.02f, 0.03f, 0.06f, 0.98f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        game.shapes.setColor(0.2f, 0.4f, 0.6f, 1f)
        game.shapes.rect(backRect.x, backRect.y, backRect.width, backRect.height)
        game.shapes.end()

        // ------------------------------------------------------------
        // 4) Header text + feedback overlay
        // ------------------------------------------------------------
        game.batch.projectionMatrix = proj
        game.batch.begin()

        game.font.color = Color.WHITE
        game.font.data.setScale(1.8f)
        layout.setText(game.font, "TRANSFER MARKET")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - headerH / 2f + layout.height / 2f)

        game.font.data.setScale(1.4f)
        layout.setText(game.font, "<")
        game.font.draw(
            game.batch, layout,
            backRect.x + backRect.width / 2f - layout.width / 2f,
            backRect.y + backRect.height / 2f + layout.height / 2f
        )

        game.font.data.setScale(1f)
        game.font.color = Color(0.9f, 0.7f, 0.1f, 1f)
        val budgetText = if (game.masterLeague != null) "Budget: ${formatPrice(budget)}" else "Master League mode only"
        layout.setText(game.font, budgetText)
        game.font.draw(game.batch, layout, w - 40f - layout.width, h - headerH / 2f + layout.height / 2f)
        game.batch.end()

        // Feedback pill overlay
        if (feedback.isNotEmpty()) {
            game.font.data.setScale(1f)
            layout.setText(game.font, feedback)
            val pillW = layout.width + 40f
            val pillH = 40f
            val pillX = w / 2f - pillW / 2f
            val pillY = h - headerH - 60f

            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0.1f, 0.25f, 0.15f, 0.92f)
            game.shapes.rect(pillX, pillY, pillW, pillH)
            game.shapes.setColor(0.4f, 0.9f, 0.5f, 1f)
            game.shapes.rect(pillX, pillY, 4f, pillH)
            game.shapes.end()

            game.batch.projectionMatrix = proj
            game.batch.begin()
            game.font.color = Color(0.75f, 1f, 0.8f, 1f)
            game.font.draw(game.batch, layout, pillX + 20f, pillY + pillH / 2f + layout.height / 2f)
            game.batch.end()
        }

        // ------------------------------------------------------------
        // 5) Scrollbar
        // ------------------------------------------------------------
        if (scroll.maxOffset > 0f) {
            val trackX = w - 14f
            val trackW = 6f
            val trackBottom = 40f
            val trackTop = h - headerH - 20f
            val trackH = trackTop - trackBottom
            val visibleH = h - headerH - 60f
            val contentH = visibleH + scroll.maxOffset
            val ratioVisible = (visibleH / contentH).coerceIn(0.05f, 1f)
            val thumbH = (trackH * ratioVisible).coerceAtLeast(30f)
            val scrollRatio = (scroll.offset / scroll.maxOffset).coerceIn(0f, 1f)
            val thumbBottom = trackTop - thumbH - (trackH - thumbH) * scrollRatio

            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(1f, 1f, 1f, 0.10f)
            game.shapes.rect(trackX, trackBottom, trackW, trackH)
            game.shapes.setColor(0.4f, 0.7f, 0.95f, 0.85f)
            game.shapes.rect(trackX, thumbBottom, trackW, thumbH)
            game.shapes.end()
        }
    }

    private fun drawTeamList(
        proj: com.badlogic.gdx.math.Matrix4,
        w: Float, h: Float, headerH: Float,
        margin: Float, scrollOffset: Float
    ) {
        val teams = Db.allTeams()
        val itemH = 55f
        val spacing = 60f

        // Shape pass
        var y = h - headerH - 30f - itemH + scrollOffset
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        teams.forEach { t ->
            if (y + itemH > 0f && y < h - headerH) {
                game.shapes.setColor(0.10f, 0.14f, 0.22f, 1f)
                game.shapes.rect(margin, y, w - margin * 2, itemH)
                game.shapes.setColor(t.primary)
                game.shapes.rect(margin, y, 8f, itemH)
            }
            y -= spacing
        }
        game.shapes.end()

        // Text pass
        y = h - headerH - 30f - itemH + scrollOffset
        game.batch.projectionMatrix = proj
        game.batch.begin()
        teams.forEach { t ->
            if (y + itemH > 0f && y < h - headerH) {
                val rect = Rectangle(margin, y, w - margin * 2, itemH)
                teamRects.add(rect to t)
                game.font.color = Color.WHITE
                game.font.data.setScale(1.1f)
                layout.setText(game.font, Ui.fit(game.font, "${t.name}  (${t.league})", w - margin * 2 - 40f))
                game.font.draw(game.batch, layout, margin + 24f, y + itemH / 2f + layout.height / 2f)
            }
            y -= spacing
        }
        game.batch.end()
    }

    private fun drawPlayerList(
        proj: com.badlogic.gdx.math.Matrix4,
        w: Float, h: Float, headerH: Float,
        margin: Float, scrollOffset: Float,
        team: Team
    ) {
        val sorted = team.players.sortedByDescending { it.rating }
        val itemH = 65f
        val spacing = 70f
        val btnW = 160f

        val canBuyGlobal = game.masterLeague != null

        // Shape pass
        var y = h - headerH - 30f - itemH + scrollOffset
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        sorted.forEach { p ->
            if (y + itemH > 0f && y < h - headerH) {
                game.shapes.setColor(0.10f, 0.14f, 0.22f, 1f)
                game.shapes.rect(margin, y, w - margin * 2 - (btnW + 20f), itemH)
                val canBuy = canBuyGlobal && p.price <= budget
                game.shapes.setColor(
                    if (canBuy) 0.2f else 0.4f,
                    if (canBuy) 0.7f else 0.4f,
                    if (canBuy) 0.3f else 0.4f,
                    1f
                )
                game.shapes.rect(w - margin - btnW, y + 5f, btnW, itemH - 10f)
            }
            y -= spacing
        }
        game.shapes.end()

        // Text pass
        y = h - headerH - 30f - itemH + scrollOffset
        game.batch.projectionMatrix = proj
        game.batch.begin()
        sorted.forEach { p ->
            if (y + itemH > 0f && y < h - headerH) {
                val rowRect = Rectangle(margin, y, w - margin * 2 - (btnW + 20f), itemH)
                val btnRect = Rectangle(w - margin - btnW, y + 5f, btnW, itemH - 10f)
                buyRects.add(btnRect to (team to p))

                game.font.color = Color.WHITE
                game.font.data.setScale(1.1f)
                layout.setText(game.font, Ui.fit(game.font, "${p.number}. ${p.name}", rowRect.width - 40f))
                game.font.draw(game.batch, layout, margin + 20f, y + itemH - 22f)

                game.font.color = Color(0.75f, 0.85f, 0.95f, 1f)
                game.font.data.setScale(0.9f)
                layout.setText(
                    game.font,
                    "${p.position}  OVR ${p.rating}  ${formatPrice(p.price)}"
                )
                game.font.draw(game.batch, layout, margin + 20f, y + 22f)

                game.font.color = Color.WHITE
                game.font.data.setScale(1f)
                layout.setText(game.font, "BUY")
                game.font.draw(
                    game.batch, layout,
                    btnRect.x + btnRect.width / 2f - layout.width / 2f,
                    btnRect.y + btnRect.height / 2f + layout.height / 2f
                )
            }
            y -= spacing
        }
        game.batch.end()
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true); refreshScroll() }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
