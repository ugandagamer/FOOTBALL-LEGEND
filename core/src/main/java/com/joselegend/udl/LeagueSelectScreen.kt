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

class LeagueSelectScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val scroll = ScrollState()
    private val backRect = Rectangle()
    private val leagueRects = mutableListOf<Pair<Rectangle, String>>()
    private val teamRects = mutableListOf<Pair<Rectangle, Team>>()

    private var step = 0  // 0=league, 1=team
    private var selectedLeague: String? = null

    private var downX = 0f
    private var downY = 0f
    private var downAction: (() -> Unit)? = null
    private var touchMoved = false

    override fun show() {
        scroll.reset()
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x
                downY = tmp.y
                touchMoved = false
                scroll.touchDown(tmp.y)
                downAction = null

                if (backRect.contains(tmp.x, tmp.y)) {
                    downAction = { handleBack() }
                    return true
                }

                // Header area: only back button is interactive
                val headerH = 70f
                if (tmp.y > viewport.worldHeight - headerH) {
                    return true
                }

                leagueRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    val lg = it.second
                    downAction = { selectedLeague = lg; step = 1; scroll.reset(); refreshScroll() }
                    return true
                }

                teamRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    val team = it.second
                    downAction = { startLeague(team) }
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
        if (step == 1) {
            step = 0
            selectedLeague = null
            scroll.reset()
            refreshScroll()
        } else {
            game.setScreen(MenuScreen(game))
        }
    }

    private fun refreshScroll() {
        val h = viewport.worldHeight
        val headerH = 70f
        if (step == 0) {
            val contentH = Db.clubLeagues.size * 90f + 100f
            scroll.maxOffset = maxOf(0f, contentH - (h - headerH - 40f))
        } else {
            val lg = selectedLeague ?: return
            val teams = Db.leagueTeams(lg, Int.MAX_VALUE)
            val rows = (teams.size + 1) / 2
            val tileH = 90f
            val gap = 16f
            val contentH = rows * (tileH + gap) + 40f
            scroll.maxOffset = maxOf(0f, contentH - (h - headerH - 40f))
        }
    }

    private fun startLeague(team: Team) {
        val lg = selectedLeague ?: return
        val teams = Db.leagueTeams(lg, Int.MAX_VALUE)
        val playerIdx = teams.indexOf(team)
        val league = Db.generateLeague(lg, teams, playerIdx)
        game.leagueState = league
        game.playerTeam = team
        game.matchContext = MatchContext.LEAGUE
        game.setScreen(LeagueScreen(game))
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
        leagueRects.clear()
        teamRects.clear()
        val margin = 40f
        val scrollOffset = scroll.offset

        if (step == 0) {
            var y = h - headerH - 30f - 80f + scrollOffset
            Db.clubLeagues.forEach { lg ->
                val rect = Rectangle(margin, y, w - margin * 2, 80f)
                leagueRects.add(rect to lg)

                game.shapes.projectionMatrix = proj
                game.shapes.begin(ShapeRenderer.ShapeType.Filled)
                game.shapes.setColor(0.10f, 0.14f, 0.22f, 1f)
                game.shapes.rect(rect.x, rect.y, rect.width, rect.height)
                game.shapes.setColor(0.15f, 0.6f, 0.3f, 1f)
                game.shapes.rect(rect.x, rect.y, 8f, rect.height)
                game.shapes.end()

                game.batch.projectionMatrix = proj
                game.batch.begin()
                game.font.color = Color.WHITE
                game.font.data.setScale(1.6f)
                layout.setText(game.font, lg)
                game.font.draw(game.batch, layout, rect.x + 30f, rect.y + rect.height / 2f + layout.height / 2f)
                game.batch.end()

                y -= 90f
            }
        } else {
            val teams = Db.leagueTeams(selectedLeague ?: "", Int.MAX_VALUE)
            val cols = 2
            val gap = 16f
            val tileW = (w - margin * 2 - gap) / cols
            val tileH = 90f
            var y = h - headerH - 30f - tileH + scrollOffset

            teams.forEachIndexed { i, team ->
                val col = i % cols
                if (col == 0 && i > 0) y -= tileH + gap
                val x = margin + col * (tileW + gap)
                val rect = Rectangle(x, y, tileW, tileH)
                teamRects.add(rect to team)

                game.shapes.projectionMatrix = proj
                game.shapes.begin(ShapeRenderer.ShapeType.Filled)
                game.shapes.setColor(0.10f, 0.14f, 0.22f, 1f)
                game.shapes.rect(x, y, tileW, tileH)
                game.shapes.setColor(team.primary)
                game.shapes.rect(x, y, 10f, tileH)
                game.shapes.setColor(0.9f, 0.7f, 0.1f, 1f)
                game.shapes.rect(x + tileW - 55f, y + tileH / 2f - 20f, 45f, 40f)
                game.shapes.end()

                game.batch.projectionMatrix = proj
                game.batch.begin()
                game.font.color = Color.WHITE
                game.font.data.setScale(1.2f)
                layout.setText(game.font, Ui.fit(game.font, team.name, tileW - 90f))
                game.font.draw(game.batch, layout, x + 22f, y + tileH - 32f)

                game.font.color = Color.BLACK
                game.font.data.setScale(1.3f)
                layout.setText(game.font, team.overall.toString())
                game.font.draw(
                    game.batch, layout,
                    x + tileW - 55f + 22f - layout.width / 2f,
                    y + tileH / 2f + layout.height / 2f
                )
                game.batch.end()
            }
        }

        // Header drawn after content so scrolled tiles cannot cover it
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.02f, 0.03f, 0.06f, 0.95f)
        game.shapes.rect(0f, h - headerH, w, headerH)

        backRect.set(18f, h - headerH + 7f, 56f, 56f)
        game.shapes.setColor(0.2f, 0.4f, 0.6f, 1f)
        game.shapes.rect(backRect.x, backRect.y, backRect.width, backRect.height)
        game.shapes.end()

        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color.WHITE
        game.font.data.setScale(1.8f)
        val title = if (step == 0) "SELECT LEAGUE" else "SELECT TEAM"
        layout.setText(game.font, title)
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - headerH / 2f + layout.height / 2f)

        game.font.data.setScale(1.4f)
        layout.setText(game.font, "<")
        game.font.draw(
            game.batch, layout,
            backRect.x + backRect.width / 2f - layout.width / 2f,
            backRect.y + backRect.height / 2f + layout.height / 2f
        )
        game.batch.end()
    }

    override fun resize(width: Int, height: Int) {
        viewport.update(width, height, true)
        refreshScroll()
    }

    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
