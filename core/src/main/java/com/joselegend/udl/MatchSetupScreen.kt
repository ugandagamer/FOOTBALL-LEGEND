package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.Screen
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.ExtendViewport
import kotlin.math.abs

class MatchSetupScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val scroll = ScrollState()
    private val teamRects = mutableListOf<Pair<Rectangle, Team>>()
    private val leagueTabs = mutableListOf<Pair<Rectangle, String>>()
    private val formationRects = mutableListOf<Pair<Rectangle, Formation>>()
    private val backRect = Rectangle()
    private val playRect = Rectangle()

    private var step = 0
    private var selectedLeague: String = Db.leagues.first()
    private var homeTeam: Team? = null
    private var awayTeam: Team? = null
    private var formation: Formation = Db.formations.first()

    private var downX = 0f
    private var downY = 0f
    private var downAction: (() -> Unit)? = null
    private var touchMoved = false

    // Shared layout constants (used by both render and refreshScroll)
    private val headerH = 70f
    private val contentBottom = 100f
    private val tileH = 110f
    private val tileGap = 14f
    private val tabsH = 56f
    private val formTileH = 90f
    private val formCols = 3
    private val teamCols = 2

    override fun show() {
        scroll.reset()
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x; downY = tmp.y; touchMoved = false
                scroll.touchDown(tmp.y)
                downAction = null

                if (backRect.contains(tmp.x, tmp.y)) { downAction = { handleBack() }; return true }
                if (step == 3 && playRect.contains(tmp.x, tmp.y)) { downAction = { startMatch() }; return true }

                leagueTabs.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    val lg = it.second
                    downAction = { selectedLeague = lg; scroll.reset(); refreshScroll() }
                    return true
                }
                teamRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    val team = it.second
                    downAction = { pickTeam(team) }
                    return true
                }
                formationRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    val f = it.second
                    downAction = {
                        formation = f
                        step = 3
                        scroll.reset()
                        refreshScroll()
                    }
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
        when (step) {
            0 -> game.setScreen(MenuScreen(game))
            else -> {
                step -= 1
                scroll.reset()
                refreshScroll()
            }
        }
    }

    private fun refreshScroll() {
        val h = viewport.worldHeight
        val contentTop = h - headerH - 10f

        when (step) {
            0, 1 -> {
                val listTop = contentTop - tabsH - 10f
                val visible = (listTop - contentBottom).coerceAtLeast(1f)
                val count = Db.teamsInLeague(selectedLeague).size
                val rows = (count + teamCols - 1) / teamCols
                val contentH = rows * tileH + (rows - 1) * tileGap
                scroll.maxOffset = maxOf(0f, contentH - visible)
            }
            2 -> {
                val listTop = contentTop - 20f
                val visible = (listTop - contentBottom).coerceAtLeast(1f)
                val rows = (Db.formations.size + formCols - 1) / formCols
                val contentH = rows * formTileH + (rows - 1) * tileGap
                scroll.maxOffset = maxOf(0f, contentH - visible)
            }
            else -> scroll.maxOffset = 0f
        }
    }

    private fun pickTeam(team: Team) {
        if (step == 0) {
            homeTeam = team
            step = 1
            scroll.reset()
            refreshScroll()
        } else if (step == 1) {
            awayTeam = team
            step = 2
            scroll.reset()
            refreshScroll()
        }
    }

    private fun startMatch() {
        val h = homeTeam ?: return
        val a = awayTeam ?: return
        game.playerTeam = h
        game.opponentTeam = a
        game.playerFormation = formation
        game.currentTournament = null
        game.matchContext = MatchContext.QUICK
        game.setScreen(MatchScreen(game))
    }

    /** Ensures team-colour text is visible on the dark background. */
    private fun readable(c: Color): Color {
        val lum = 0.299f * c.r + 0.587f * c.g + 0.114f * c.b
        return if (lum < 0.35f) Color(0.95f, 0.95f, 0.95f, 1f) else c
    }

    override fun render(delta: Float) {
        scroll.update(delta)
        Gdx.gl.glClearColor(0.05f, 0.08f, 0.12f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()

        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight

        // Background
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.05f, 0.10f, 0.15f, 1f)
        game.shapes.rect(0f, 0f, w, h)
        game.shapes.end()

        // Header + back button
        backRect.set(18f, h - headerH + 7f, 56f, 56f)
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.02f, 0.05f, 0.08f, 0.95f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        game.shapes.setColor(0.2f, 0.4f, 0.6f, 1f)
        game.shapes.rect(backRect.x, backRect.y, backRect.width, backRect.height)
        game.shapes.end()

        // Header text
        val stepTitle = when (step) {
            0 -> "PICK YOUR TEAM"
            1 -> "PICK OPPONENT"
            2 -> "PICK FORMATION"
            else -> "READY TO PLAY"
        }
        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color.WHITE
        game.font.data.setScale(1.8f)
        layout.setText(game.font, stepTitle)
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - headerH / 2f + layout.height / 2f)

        game.font.data.setScale(1.4f)
        layout.setText(game.font, "<")
        game.font.draw(
            game.batch, layout,
            backRect.x + backRect.width / 2f - layout.width / 2f,
            backRect.y + backRect.height / 2f + layout.height / 2f
        )

        var sumX = backRect.x + backRect.width + 24f
        game.font.data.setScale(1f)
        if (homeTeam != null) {
            game.font.color = Color(0.6f, 0.9f, 0.6f, 1f)
            layout.setText(game.font, "YOU: ${homeTeam!!.short}")
            game.font.draw(game.batch, layout, sumX, h - headerH / 2f + layout.height / 2f)
            sumX += layout.width + 24f
        }
        if (awayTeam != null) {
            game.font.color = Color(0.95f, 0.6f, 0.6f, 1f)
            layout.setText(game.font, "OPP: ${awayTeam!!.short}")
            game.font.draw(game.batch, layout, sumX, h - headerH / 2f + layout.height / 2f)
        }
        game.batch.end()

        teamRects.clear()
        leagueTabs.clear()
        formationRects.clear()

        val contentTop = h - headerH - 10f
        val margin = 40f

        when (step) {
            0, 1 -> renderTeamPicker(proj, w, contentTop, margin)
            2 -> renderFormationPicker(proj, w, contentTop, margin)
            else -> renderReady(proj, w, h)
        }

        if (step == 3) {
            val btnW = 400f
            val btnH = 80f
            playRect.set(w / 2f - btnW / 2f, 20f, btnW, btnH)
            game.batch.projectionMatrix = proj
            game.batch.begin()
            Ui.button(
                game.batch, game.shapes, game.font, layout, "KICK OFF",
                playRect.x, playRect.y, playRect.width, playRect.height,
                Color(0.2f, 0.7f, 0.3f, 1f), Color.WHITE
            )
            game.batch.end()
        } else {
            playRect.set(0f, 0f, 0f, 0f)
        }
    }

    private fun renderTeamPicker(proj: Matrix4, w: Float, top: Float, margin: Float) {
        val tabY = top - tabsH
        val tabW = (w - margin * 2) / Db.leagues.size

        // Tabs
        Db.leagues.forEachIndexed { i, lg ->
            val x = margin + i * tabW
            val sel = lg == selectedLeague
            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(if (sel) Color(0.2f, 0.5f, 0.8f, 1f) else Color(0.15f, 0.2f, 0.28f, 1f))
            game.shapes.rect(x, tabY, tabW - 2f, tabsH)
            game.shapes.end()
            leagueTabs.add(Rectangle(x, tabY, tabW - 2f, tabsH) to lg)
        }
        game.batch.projectionMatrix = proj
        game.batch.begin()
        Db.leagues.forEachIndexed { i, lg ->
            val x = margin + i * tabW
            game.font.color = Color.WHITE
            game.font.data.setScale(1f)
            layout.setText(game.font, lg)
            game.font.draw(game.batch, layout, x + tabW / 2f - layout.width / 2f, tabY + tabsH / 2f + layout.height / 2f)
        }
        game.batch.end()

        // Team tiles
        val cols = teamCols
        val tileW = (w - margin * 2 - tileGap * (cols - 1)) / cols
        val teams = Db.teamsInLeague(selectedLeague)
        val listTop = tabY - 10f
        val scrollOffset = scroll.offset

        teams.forEachIndexed { i, team ->
            val row = i / cols
            val col = i % cols
            val x = margin + col * (tileW + tileGap)
            val y = listTop - tileH - row * (tileH + tileGap) + scrollOffset

            // Skip completely off-screen tiles (also keeps rects reachable-only)
            if (y + tileH < contentBottom || y > listTop) return@forEachIndexed

            val rect = Rectangle(x, y, tileW, tileH)
            teamRects.add(rect to team)

            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0.12f, 0.16f, 0.22f, 1f)
            game.shapes.rect(x, y, tileW, tileH)
            game.shapes.setColor(team.primary)
            game.shapes.rect(x, y, 12f, tileH)
            game.shapes.setColor(0.9f, 0.7f, 0.1f, 1f)
            game.shapes.rect(x + tileW - 60f, y + tileH / 2f - 22f, 50f, 44f)
            game.shapes.end()

            game.batch.projectionMatrix = proj
            game.batch.begin()
            game.font.color = Color.WHITE
            game.font.data.setScale(1.1f)
            layout.setText(game.font, Ui.fit(game.font, team.name, tileW - 100f))
            game.font.draw(game.batch, layout, x + 26f, y + tileH - 30f)

            game.font.color = Color(0.75f, 0.85f, 0.95f, 1f)
            game.font.data.setScale(0.85f)
            layout.setText(game.font, "ATK ${team.attack}  MID ${team.midfield}  DEF ${team.defense}")
            game.font.draw(game.batch, layout, x + 26f, y + 36f)

            game.font.color = Color.BLACK
            game.font.data.setScale(1.4f)
            layout.setText(game.font, team.overall.toString())
            game.font.draw(
                game.batch, layout,
                x + tileW - 60f + 25f - layout.width / 2f,
                y + tileH / 2f + layout.height / 2f
            )
            game.batch.end()
        }
    }

    private fun renderFormationPicker(proj: Matrix4, w: Float, top: Float, margin: Float) {
        val cols = formCols
        val fW = (w - margin * 2 - tileGap * (cols - 1)) / cols
        val listTop = top - 20f
        val scrollOffset = scroll.offset

        Db.formations.forEachIndexed { i, f ->
            val row = i / cols
            val col = i % cols
            val x = margin + col * (fW + tileGap)
            val y = listTop - formTileH - row * (formTileH + tileGap) + scrollOffset

            if (y + formTileH < contentBottom || y > listTop) return@forEachIndexed

            val rect = Rectangle(x, y, fW, formTileH)
            formationRects.add(rect to f)

            val sel = f.name == formation.name
            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(if (sel) Color(0.2f, 0.55f, 0.85f, 1f) else Color(0.12f, 0.16f, 0.22f, 1f))
            game.shapes.rect(x, y, fW, formTileH)
            game.shapes.end()

            game.batch.projectionMatrix = proj
            game.batch.begin()
            game.font.color = Color.WHITE
            game.font.data.setScale(1.1f)
            layout.setText(game.font, Ui.fit(game.font, f.name, fW - 20f))
            game.font.draw(game.batch, layout, x + fW / 2f - layout.width / 2f, y + formTileH / 2f + layout.height / 2f)
            game.batch.end()
        }
    }

    private fun renderReady(proj: Matrix4, w: Float, h: Float) {
        val home = homeTeam ?: return
        val away = awayTeam ?: return

        game.batch.projectionMatrix = proj
        game.batch.begin()

        game.font.color = readable(home.primary)
        game.font.data.setScale(2.4f)
        layout.setText(game.font, Ui.fit(game.font, home.name, w - 100f))
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - 180f)

        game.font.color = Color.WHITE
        game.font.data.setScale(2f)
        layout.setText(game.font, "VS")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h / 2f + 20f)

        game.font.color = readable(away.primary)
        game.font.data.setScale(2.4f)
        layout.setText(game.font, Ui.fit(game.font, away.name, w - 100f))
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h / 2f - 50f)

        game.font.color = Color(0.8f, 0.8f, 0.8f, 1f)
        game.font.data.setScale(1.4f)
        layout.setText(game.font, "Formation: ${formation.name}")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, 260f)
        layout.setText(game.font, "Difficulty: ${game.settings.difficulty.label}")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, 220f)
        layout.setText(game.font, "Duration: ${game.settings.matchSeconds}s")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, 180f)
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
