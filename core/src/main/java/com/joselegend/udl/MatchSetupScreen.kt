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

    private var step = 0 // 0=home team, 1=away team, 2=formation, 3=ready
    private var selectedLeague: String = Db.leagues.first()
    private var homeTeam: Team? = null
    private var awayTeam: Team? = null
    private var formation: Formation = Db.formations.first()

    private var downX = 0f
    private var downY = 0f
    private var downAction: (() -> Unit)? = null
    private var touchMoved = false

    override fun show() {
        scroll.reset()
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x; downY = tmp.y; touchMoved = false
                scroll.touchDown(tmp.y)
                downAction = null
                if (backRect.contains(tmp.x, tmp.y)) { downAction = { game.setScreen(MenuScreen(game)) }; return true }
                if (playRect.contains(tmp.x, tmp.y)) { downAction = { startMatch() }; return true }
                leagueTabs.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    downAction = { selectedLeague = it.second; scroll.reset(); refreshScroll() }
                    return true
                }
                teamRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    downAction = { pickTeam(it.second) }
                    return true
                }
                formationRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    downAction = { formation = it.second; step = 3 }
                    return true
                }
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                scroll.touchDragged(tmp.y)
                if (kotlin.math.abs(tmp.x - downX) > 10f || kotlin.math.abs(tmp.y - downY) > 10f) touchMoved = true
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

    private fun refreshScroll() {
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val tabsH = 80f
        val cols = 2
        val margin = 40f
        val gap = 14f
        val tileW = (w - margin * 2 - gap * (cols - 1)) / cols
        val tileH = 110f

        when (step) {
            0, 1 -> {
                val count = Db.teamsInLeague(selectedLeague).size
                val rows = (count + cols - 1) / cols
                val contentH = rows * (tileH + gap) + margin * 2
                scroll.maxOffset = maxOf(0f, contentH - (h - tabsH - 100f))
            }
            2 -> {
                val cols3 = 3
                val fW = (w - margin * 2 - gap * (cols3 - 1)) / cols3
                val fH = 90f
                val rows = (Db.formations.size + cols3 - 1) / cols3
                val contentH = rows * (fH + gap) + margin * 2
                scroll.maxOffset = maxOf(0f, contentH - (h - tabsH - 100f))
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
        game.setScreen(MatchScreen(game))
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

        // Header
        val headerH = 70f
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.02f, 0.05f, 0.08f, 0.95f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        game.shapes.end()

        val backSize = 56f
        backRect.set(18f, h - headerH + (headerH - backSize) / 2f, backSize, backSize)
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.2f, 0.4f, 0.6f, 1f)
        game.shapes.rect(backRect.x, backRect.y, backRect.width, backRect.height)
        game.shapes.end()

        // Title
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
        game.font.color = Color.WHITE
        layout.setText(game.font, "<")
        game.font.draw(game.batch, layout, backRect.x + backRect.width / 2f - layout.width / 2f, backRect.y + backRect.height / 2f + layout.height / 2f)

        // Home/away summary
        var sumX = backRect.x + backRect.width + 24f
        if (homeTeam != null) {
            game.font.data.setScale(1.1f)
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
        val contentBottom = 100f
        val margin = 40f

        when (step) {
            0, 1 -> renderTeamPicker(proj, w, contentTop, contentBottom, margin)
            2 -> renderFormationPicker(proj, w, contentTop, contentBottom, margin)
            else -> renderReady(proj, w, h)
        }

        // Play button
        if (step == 3) {
            val btnW = 400f
            val btnH = 80f
            playRect.set(w / 2f - btnW / 2f, 20f, btnW, btnH)
            game.batch.projectionMatrix = proj
            game.batch.begin()
            Ui.button(game.batch, game.shapes, game.font, layout, "KICK OFF",
                playRect.x, playRect.y, playRect.width, playRect.height,
                Color(0.2f, 0.7f, 0.3f, 1f), Color.WHITE)
            game.batch.end()
        } else {
            playRect.set(0f, 0f, 0f, 0f)
        }
    }

    private fun renderTeamPicker(proj: com.badlogic.gdx.math.Matrix4, w: Float, top: Float, bottom: Float, margin: Float) {
        // League tabs
        val tabsH = 56f
        val tabY = top - tabsH
        val tabW = (w - margin * 2) / Db.leagues.size
        Db.leagues.forEachIndexed { i, lg ->
            val x = margin + i * tabW
            val isSelected = lg == selectedLeague
            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(if (isSelected) Color(0.2f, 0.5f, 0.8f, 1f) else Color(0.15f, 0.2f, 0.28f, 1f))
            game.shapes.rect(x, tabY, tabW - 2f, tabsH)
            game.shapes.end()
            leagueTabs.add(Rectangle(x, tabY, tabW - 2f, tabsH))
        }

        game.batch.projectionMatrix = proj
        game.batch.begin()
        Db.leagues.forEachIndexed { i, lg ->
            val x = margin + i * tabW
            game.font.color = Color.WHITE
            game.font.data.setScale(1.1f)
            layout.setText(game.font, lg)
            game.font.draw(game.batch, layout, x + tabW / 2f - layout.width / 2f, tabY + tabsH / 2f + layout.height / 2f)
        }
        game.batch.end()

        // Team grid
        val cols = 2
        val gap = 14f
        val tileW = (w - margin * 2 - gap * (cols - 1)) / cols
        val tileH = 110f
        val teams = Db.teamsInLeague(selectedLeague)
        val listTop = tabY - 10f
        val scrollOffset = scroll.offset

        teams.forEachIndexed { i, team ->
            val row = i / cols
            val col = i % cols
            val x = margin + col * (tileW + gap)
            val y = listTop - tileH - row * (tileH + gap) + scrollOffset
            val rect = Rectangle(x, y, tileW, tileH)
            teamRects.add(rect to team)

            // Clip
            if (y + tileH < bottom || y > listTop) return@forEachIndexed

            // Card
            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0.12f, 0.16f, 0.22f, 1f)
            game.shapes.rect(x, y, tileW, tileH)
            // Color band (team primary)
            game.shapes.setColor(team.primary)
            game.shapes.rect(x, y, 12f, tileH)
            // OVR badge
            game.shapes.setColor(0.9f, 0.7f, 0.1f, 1f)
            game.shapes.rect(x + tileW - 60f, y + tileH / 2f - 22f, 50f, 44f)
            game.shapes.end()

            game.batch.projectionMatrix = proj
            game.batch.begin()
            game.font.color = Color.WHITE
            game.font.data.setScale(1.2f)
            layout.setText(game.font, Ui.fit(game.font, team.name, tileW - 100f))
            game.font.draw(game.batch, layout, x + 26f, y + tileH - 30f)
            game.font.color = Color(0.75f, 0.85f, 0.95f, 1f)
            game.font.data.setScale(0.85f)
            layout.setText(game.font, "ATK ${team.attack}  MID ${team.midfield}  DEF ${team.defense}")
            game.font.draw(game.batch, layout, x + 26f, y + 36f)
            // OVR
            game.font.color = Color.BLACK
            game.font.data.setScale(1.4f)
            layout.setText(game.font, team.overall.toString())
            game.font.draw(game.batch, layout, x + tileW - 60f + 25f - layout.width / 2f, y + tileH / 2f + layout.height / 2f)
            game.batch.end()
        }
    }

    private fun renderFormationPicker(proj: com.badlogic.gdx.math.Matrix4, w: Float, top: Float, bottom: Float, margin: Float) {
        val cols = 3
        val gap = 14f
        val fW = (w - margin * 2 - gap * (cols - 1)) / cols
        val fH = 90f
        val scrollOffset = scroll.offset

        Db.formations.forEachIndexed { i, f ->
            val row = i / cols
            val col = i % cols
            val x = margin + col * (fW + gap)
            val y = top - 20f - fH - row * (fH + gap) + scrollOffset
            val rect = Rectangle(x, y, fW, fH)
            formationRects.add(rect to f)

            if (y + fH < bottom || y > top) return@forEachIndexed

            val selected = f.name == formation.name
            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(if (selected) Color(0.2f, 0.55f, 0.85f, 1f) else Color(0.12f, 0.16f, 0.22f, 1f))
            game.shapes.rect(x, y, fW, fH)
            game.shapes.end()

            game.batch.projectionMatrix = proj
            game.batch.begin()
            game.font.color = Color.WHITE
            game.font.data.setScale(1.2f)
            layout.setText(game.font, Ui.fit(game.font, f.name, fW - 20f))
            game.font.draw(game.batch, layout, x + fW / 2f - layout.width / 2f, y + fH / 2f + layout.height / 2f)
            game.batch.end()
        }
    }

    private fun renderReady(proj: com.badlogic.gdx.math.Matrix4, w: Float, h: Float) {
        val home = homeTeam ?: return
        val away = awayTeam ?: return
        game.batch.projectionMatrix = proj
        game.batch.begin()

        game.font.color = home.primary
        game.font.data.setScale(2.4f)
        layout.setText(game.font, home.name)
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - 180f)

        game.font.color = Color.WHITE
        game.font.data.setScale(2f)
        layout.setText(game.font, "VS")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h / 2f + 20f)

        game.font.color = away.primary
        game.font.data.setScale(2.4f)
        layout.setText(game.font, away.name)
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

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true); refreshScroll() }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}

class SettingsScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val backRect = Rectangle()
    private val rows = mutableListOf<Triple<Rectangle, String, () -> Unit>>()

    override fun show() {
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                if (backRect.contains(tmp.x, tmp.y)) { game.settings.save(); game.setScreen(MenuScreen(game)); return true }
                rows.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.third?.invoke()
                return true
            }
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

        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color.WHITE
        game.font.data.setScale(1.8f)
        layout.setText(game.font, "SETTINGS")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - headerH / 2f + layout.height / 2f)
        game.font.data.setScale(1.4f)
        layout.setText(game.font, "<")
        game.font.draw(game.batch, layout, backRect.x + backRect.width / 2f - layout.width / 2f, backRect.y + backRect.height / 2f + layout.height / 2f)
        game.batch.end()

        rows.clear()
        val rowH = 74f
        val rowGap = 12f
        val margin = 80f
        val rowW = w - margin * 2
        var y = h - headerH - 40f - rowH
        val s = game.settings

        fun addRow(label: String, value: String, onClick: () -> Unit) {
            val rect = Rectangle(margin, y, rowW, rowH)
            rows.add(Triple(rect, label, onClick))

            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0.12f, 0.16f, 0.22f, 1f)
            game.shapes.rect(margin, y, rowW, rowH)
            game.shapes.setColor(0.2f, 0.5f, 0.8f, 1f)
            game.shapes.rect(margin, y, 8f, rowH)
            game.shapes.end()

            game.batch.projectionMatrix = proj
            game.batch.begin()
            game.font.color = Color.WHITE
            game.font.data.setScale(1.2f)
            layout.setText(game.font, label)
            game.font.draw(game.batch, layout, margin + 24f, y + rowH / 2f + layout.height / 2f)
            game.font.color = Color(0.9f, 0.7f, 0.1f, 1f)
            layout.setText(game.font, value)
            game.font.draw(game.batch, layout, margin + rowW - layout.width - 24f, y + rowH / 2f + layout.height / 2f)
            game.batch.end()

            y -= rowH + rowGap
        }

        addRow("Difficulty: ${s.difficulty.label}", "TAP TO CYCLE") {
            val all = Difficulty.values()
            s.difficulty = all[(s.difficulty.ordinal + 1) % all.size]
            s.save()
        }

        val durations = listOf(40, 60, 90, 180, 300, 480, 600)
        addRow("Match Duration: ${s.matchSeconds}s", "TAP TO CYCLE") {
            val idx = durations.indexOf(s.matchSeconds)
            s.matchSeconds = durations[(idx + 1) % durations.size]
            s.save()
        }

        addRow("Camera: ${s.camera.label}", "TAP TO CYCLE") {
            val all = CameraAngle.values()
            s.camera = all[(s.camera.ordinal + 1) % all.size]
            s.save()
        }

        val colors = listOf(
            "White" to Color.WHITE,
            "Yellow" to Color.YELLOW,
            "Orange" to Color.ORANGE,
            "Cyan" to Color.CYAN,
            "Pink" to Color.PINK
        )
        addRow("Ball Color: ${colors.firstOrNull { it.second == s.ballColor }?.first ?: "White"}", "TAP TO CYCLE") {
            val idx = colors.indexOfFirst { it.second == s.ballColor }
            s.ballColor = colors[(idx + 1) % colors.size].second
            s.save()
        }

        addRow("Sound: ${if (s.soundOn) "ON" else "OFF"}", "TAP TO TOGGLE") {
            s.soundOn = !s.soundOn
            s.save()
        }
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
