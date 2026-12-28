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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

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

    private val headerH = 70f
    private val contentBottom = 100f
    private val tileH = 100f
    private val tileGap = 12f
    private val tabsH = 48f
    private val formTileH = 150f
    private val formCols = 3
    private val teamCols = 2

    private fun ratingTier(r: Int): Color = when {
        r >= 85 -> Color(1f, 0.84f, 0.25f, 1f)
        r >= 75 -> Color(0.78f, 0.85f, 0.9f, 1f)
        else -> Color(0.82f, 0.58f, 0.36f, 1f)
    }

    private fun roleColor(role: String): Color = when (role) {
        "GK" -> Color(1f, 0.82f, 0.25f, 1f)
        "CB", "RB", "LB", "LWB", "RWB" -> Color(0.3f, 0.62f, 1f, 1f)
        "CDM", "CM", "CAM", "LM", "RM" -> Color(0.3f, 0.85f, 0.45f, 1f)
        else -> Color(1f, 0.35f, 0.35f, 1f)
    }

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
                    downAction = { formation = f; step = 3; scroll.reset(); refreshScroll() }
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
                scroll.maxOffset = max(0f, contentH - visible)
            }
            2 -> {
                val listTop = contentTop - 20f
                val visible = (listTop - contentBottom).coerceAtLeast(1f)
                val rows = (Db.formations.size + formCols - 1) / formCols
                val contentH = rows * formTileH + (rows - 1) * tileGap
                scroll.maxOffset = max(0f, contentH - visible)
            }
            else -> scroll.maxOffset = 0f
        }
    }

    private fun pickTeam(team: Team) {
        if (step == 0) { homeTeam = team; step = 1; scroll.reset(); refreshScroll() }
        else if (step == 1) { awayTeam = team; step = 2; scroll.reset(); refreshScroll() }
    }

    private fun startMatch() {
        val h = homeTeam ?: return
        val a = awayTeam ?: return
        game.playerTeam = h
        game.opponentTeam = a
        game.playerFormation = formation
        game.playerSquad = null
        game.currentTournament = null
        game.matchContext = MatchContext.QUICK
        game.setScreen(MatchScreen(game))
    }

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
        val contentTop = h - headerH - 10f

        backRect.set(16f, h - headerH + 8f, 56f, 54f)
        teamRects.clear(); leagueTabs.clear(); formationRects.clear()
        playRect.set(0f, 0f, 0f, 0f)

        // ============ SHAPES ============
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        roundedGradient(game.shapes, 0f, 0f, w, h, 0f,
            Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18)

        // ---- Content shapes ----
        if (step == 0 || step == 1) {
            val tabW = (w - 40f) / Db.leagues.size
            val tabY = contentTop - tabsH
            Db.leagues.forEachIndexed { i, lg ->
                val x = 20f + i * tabW
                val sel = lg == selectedLeague
                if (sel) {
                    roundedGradient(game.shapes, x, tabY, tabW - 4f, tabsH, 8f,
                        Color(0.24f, 0.6f, 0.98f, 1f), Color(0.08f, 0.34f, 0.78f, 1f), 10)
                } else {
                    roundedRect(game.shapes, x, tabY, tabW - 4f, tabsH, 8f, Color(0.11f, 0.15f, 0.23f, 1f))
                }
                leagueTabs.add(Rectangle(x, tabY, tabW - 4f, tabsH) to lg)
            }
        }

        if (step == 0 || step == 1) {
            val listTop = contentTop - tabsH - 10f
            val teams = Db.teamsInLeague(selectedLeague)
            val tileW = (w - 40f - tileGap * (teamCols - 1)) / teamCols
            teams.forEachIndexed { i, team ->
                val row = i / teamCols
                val col = i % teamCols
                val x = 20f + col * (tileW + tileGap)
                val y = listTop - tileH - row * (tileH + tileGap) + scroll.offset
                if (y + tileH < contentBottom || y > listTop) return@forEachIndexed
                teamRects.add(Rectangle(x, y, tileW, tileH) to team)
                roundedRect(game.shapes, x, y, tileW, tileH, 12f, Color(0.10f, 0.14f, 0.22f, 1f))
                roundedRect(game.shapes, x, y, 10f, tileH, 6f, team.primary)
                val bx = x + tileW - 14f - 58f
                val by = y + (tileH - 38f) / 2f
                roundedRect(game.shapes, bx, by, 58f, 38f, 10f, ratingTier(team.overall))
            }
        } else if (step == 2) {
            val fW = (w - 40f - tileGap * (formCols - 1)) / formCols
            val listTop = contentTop - 20f
            Db.formations.forEachIndexed { i, f ->
                val row = i / formCols
                val col = i % formCols
                val x = 20f + col * (fW + tileGap)
                val y = listTop - formTileH - row * (formTileH + tileGap) + scroll.offset
                if (y + formTileH < contentBottom || y > listTop) return@forEachIndexed
                formationRects.add(Rectangle(x, y, fW, formTileH) to f)
                val sel = f.name == formation.name
                roundedRect(game.shapes, x, y, fW, formTileH, 12f,
                    if (sel) Color(0.18f, 0.34f, 0.56f, 1f) else Color(0.10f, 0.14f, 0.22f, 1f))
                if (sel) {
                    roundedRect(game.shapes, x, y, fW, 5f, 3f, Color(0.24f, 0.6f, 0.98f, 1f))
                }
                // Mini pitch
                val pitchPad = 14f
                val pitchW = fW - pitchPad * 2f
                val pitchH = formTileH - 60f
                val pitchX = x + pitchPad
                val pitchY = y + 40f
                game.shapes.setColor(0.11f, 0.42f, 0.16f, 1f)
                game.shapes.rect(pitchX, pitchY, pitchW, pitchH)

                // Colored role badges instead of plain dots
                val bw = 11f
                val bh = 9f
                f.positions.forEach { pos ->
                    val cx = pitchX + 6f + (1f - pos.y) * (pitchW - 12f)
                    val cy = pitchY + 6f + pos.x * (pitchH - 12f)
                    roundedRect(game.shapes, cx - bw / 2f, cy - bh / 2f, bw, bh, 3f, roleColor(pos.role))
                    game.shapes.setColor(1f, 1f, 1f, 0.95f)
                    game.shapes.circle(cx, cy, 1.9f, 8)
                }
            }
        } else {
            val home = homeTeam
            val away = awayTeam
            if (home != null && away != null) {
                val cardW = 400f
                val cardH = 200f
                val cardY = h - headerH - 60f - cardH
                val homeCardX = w / 2f - cardW - 30f
                val awayCardX = w / 2f + 30f

                roundedGradient(game.shapes, homeCardX, cardY, cardW, cardH, 16f,
                    Color(0.18f, 0.34f, 0.56f, 1f), Color(0.08f, 0.18f, 0.34f, 1f), 14)
                roundedRect(game.shapes, homeCardX, cardY, 12f, cardH, 6f, home.primary)

                roundedGradient(game.shapes, awayCardX, cardY, cardW, cardH, 16f,
                    Color(0.56f, 0.22f, 0.22f, 1f), Color(0.30f, 0.10f, 0.10f, 1f), 14)
                roundedRect(game.shapes, awayCardX + cardW - 12f, cardY, 12f, cardH, 6f, away.primary)

                game.shapes.setColor(0.05f, 0.08f, 0.14f, 1f)
                game.shapes.circle(w / 2f, cardY + cardH / 2f, 44f, 30)

                val infoY = cardY - 40f
                val infoW = 300f
                val infoH = 44f
                val info1X = w / 2f - infoW - 10f
                val info2X = w / 2f + 10f
                roundedRect(game.shapes, info1X, infoY - infoH, infoW, infoH, 12f, Color(0.10f, 0.14f, 0.22f, 1f))
                roundedRect(game.shapes, info2X, infoY - infoH, infoW, infoH, 12f, Color(0.10f, 0.14f, 0.22f, 1f))

                playRect.set(w / 2f - 200f, 30f, 400f, 70f)
                roundedRect(game.shapes, playRect.x, playRect.y, playRect.width, playRect.height, 14f,
                    Color(0.2f, 0.7f, 0.3f, 1f))
            }
        }

        // Scrollbar
        if (scroll.maxOffset > 0f) {
            val trackX = w - 12f
            val trackW = 5f
            val trackTop = contentTop - (if (step == 2) 20f else tabsH + 10f)
            val trackBottom = contentBottom
            val trackH = (trackTop - trackBottom).coerceAtLeast(1f)
            val visibleH = trackH
            val contentH = visibleH + scroll.maxOffset
            val ratio = (visibleH / contentH).coerceIn(0.05f, 1f)
            val thumbH = (trackH * ratio).coerceAtLeast(28f)
            val travel = (trackH - thumbH).coerceAtLeast(1f)
            val scrollRatio = (scroll.offset / scroll.maxOffset).coerceIn(0f, 1f)
            val thumbY = trackTop - thumbH - travel * scrollRatio
            game.shapes.setColor(1f, 1f, 1f, 0.10f)
            game.shapes.rect(trackX, trackBottom, trackW, trackH)
            game.shapes.setColor(0.4f, 0.7f, 0.95f, 0.85f)
            game.shapes.rect(trackX, thumbY, trackW, thumbH)
        }

        // Header on top
        game.shapes.setColor(0.03f, 0.05f, 0.09f, 0.96f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        roundedRect(game.shapes, backRect.x, backRect.y, backRect.width, backRect.height, 10f,
            Color(0.16f, 0.22f, 0.32f, 1f))

        game.shapes.end()

        // ============ TEXT ============
        game.batch.projectionMatrix = proj
        game.batch.begin()

        if (step == 0 || step == 1) {
            game.font.data.setScale(0.95f)
            game.font.color = Color.WHITE
            leagueTabs.forEach { (rect, lg) ->
                layout.setText(game.font, fitText(lg, rect.width - 10f, 0.95f))
                game.font.draw(game.batch, layout, rect.x + rect.width / 2f - layout.width / 2f,
                    rect.y + rect.height / 2f + layout.height / 2f)
            }
            teamRects.forEach { (rect, team) ->
                drawLeft(fitText(team.name, rect.width - 100f, 0.95f), rect.x + 20f, rect.y + rect.height - 26f, 0.95f, Color.WHITE)
                drawLeft("ATK ${team.attack}  MID ${team.midfield}  DEF ${team.defense}",
                    rect.x + 20f, rect.y + 26f, 0.72f, Color(0.62f, 0.72f, 0.85f, 1f))
                drawCentered("${team.overall}", rect.x + rect.width - 14f - 29f,
                    rect.y + rect.height / 2f, 1.05f, Color(0.08f, 0.1f, 0.14f, 1f))
            }
        } else if (step == 2) {
            formationRects.forEach { (rect, f) ->
                drawCentered(fitText(f.name, rect.width - 20f, 1.05f),
                    rect.x + rect.width / 2f, rect.y + rect.height - 22f, 1.05f, Color.WHITE)
            }
        } else {
            val home = homeTeam
            val away = awayTeam
            if (home != null && away != null) {
                val cardW = 400f
                val cardH = 200f
                val cardY = h - headerH - 60f - cardH
                val homeCardX = w / 2f - cardW - 30f
                val awayCardX = w / 2f + 30f

                drawCentered(fitText(home.name, cardW - 80f, 1.55f),
                    homeCardX + 30f + (cardW - 30f) / 2f, cardY + cardH - 50f, 1.55f, Color.WHITE)
                drawCentered("OVR ${home.overall}", homeCardX + 30f + (cardW - 30f) / 2f,
                    cardY + 40f, 1.1f, Color(0.85f, 0.95f, 1f, 1f))

                drawCentered(fitText(away.name, cardW - 80f, 1.55f),
                    awayCardX + (cardW - 30f) / 2f, cardY + cardH - 50f, 1.55f, Color.WHITE)
                drawCentered("OVR ${away.overall}", awayCardX + (cardW - 30f) / 2f,
                    cardY + 40f, 1.1f, Color(0.85f, 0.95f, 1f, 1f))

                drawCentered("VS", w / 2f, cardY + cardH / 2f, 1.8f, Color(1f, 0.86f, 0.35f, 1f))

                val infoY = cardY - 40f
                val infoW = 300f
                val infoH = 44f
                val info1X = w / 2f - infoW - 10f
                val info2X = w / 2f + 10f
                drawCentered("FORMATION: ${formation.name}", info1X + infoW / 2f,
                    infoY - infoH / 2f, 1f, Color.WHITE)
                drawCentered("DIFFICULTY: ${game.settings.difficulty.label}  ·  ${game.settings.matchSeconds}s",
                    info2X + infoW / 2f, infoY - infoH / 2f, 0.9f, Color.WHITE)

                drawCentered("KICK OFF", playRect.x + playRect.width / 2f,
                    playRect.y + playRect.height / 2f, 1.5f, Color.WHITE)
            }
        }

        val stepTitle = when (step) {
            0 -> "PICK YOUR TEAM"
            1 -> "PICK OPPONENT"
            2 -> "PICK FORMATION"
            else -> "READY TO PLAY"
        }
        drawCentered(stepTitle, w / 2f, h - headerH / 2f, 1.7f, Color.WHITE)
        drawCentered("<", backRect.x + backRect.width / 2f,
            backRect.y + backRect.height / 2f, 1.4f, Color.WHITE)

        var sumX = backRect.x + backRect.width + 20f
        game.font.data.setScale(0.9f)
        if (homeTeam != null) {
            val txt = "YOU: ${homeTeam!!.short}"
            game.font.color = Color(0.6f, 0.9f, 0.6f, 1f)
            layout.setText(game.font, txt)
            game.font.draw(game.batch, layout, sumX, h - headerH / 2f + layout.height / 2f)
            sumX += layout.width + 20f
        }
        if (awayTeam != null) {
            val txt = "OPP: ${awayTeam!!.short}"
            game.font.color = Color(0.95f, 0.6f, 0.6f, 1f)
            layout.setText(game.font, txt)
            game.font.draw(game.batch, layout, sumX, h - headerH / 2f + layout.height / 2f)
        }

        game.batch.end()
    }

    // ============ HELPERS ============

    private fun roundedRect(shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float, r: Float, color: Color) {
        val rr = r.coerceAtMost(min(w, h) / 2f)
        shapes.setColor(color)
        shapes.rect(x + rr, y, w - rr * 2f, h)
        shapes.rect(x, y + rr, rr, h - rr * 2f)
        shapes.rect(x + w - rr, y + rr, rr, h - rr * 2f)
        shapes.circle(x + rr, y + rr, rr, 16)
        shapes.circle(x + w - rr, y + rr, rr, 16)
        shapes.circle(x + rr, y + h - rr, rr, 16)
        shapes.circle(x + w - rr, y + h - rr, rr, 16)
    }

    private fun roundedGradient(
        shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float,
        radius: Float, topColor: Color, bottomColor: Color, steps: Int
    ) {
        val r = radius.coerceAtMost(min(w, h) / 2f)
        val sh = h / steps
        for (i in 0 until steps) {
            val ys = y + i * sh
            val sc = ys + sh / 2f
            val t = ((sc - y) / h).coerceIn(0f, 1f)
            val cr = bottomColor.r + (topColor.r - bottomColor.r) * t
            val cg = bottomColor.g + (topColor.g - bottomColor.g) * t
            val cb = bottomColor.b + (topColor.b - bottomColor.b) * t
            val ca = bottomColor.a + (topColor.a - bottomColor.a) * t
            var inset = 0f
            if (r > 0f) {
                val distBottom = sc - y
                val distTop = (y + h) - sc
                if (distBottom < r) { val d = r - distBottom; inset = max(inset, r - sqrt(max(0f, r * r - d * d))) }
                if (distTop < r) { val d = r - distTop; inset = max(inset, r - sqrt(max(0f, r * r - d * d))) }
            }
            shapes.setColor(cr, cg, cb, ca)
            shapes.rect(x + inset, ys - 0.5f, w - inset * 2f, sh + 1f)
        }
    }

    private fun fitText(str: String, maxW: Float, scale: Float): String {
        game.font.data.setScale(scale)
        layout.setText(game.font, str)
        if (layout.width <= maxW) return str
        var s = str
        while (s.length > 3) {
            s = s.dropLast(1)
            layout.setText(game.font, "$s..")
            if (layout.width <= maxW) return "$s.."
        }
        return "$s.."
    }

    private fun drawCentered(str: String, cx: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color = color
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, cx - layout.width / 2f, centerY + layout.height / 2f)
    }

    private fun drawLeft(str: String, x: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color = color
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, x, centerY + layout.height / 2f)
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true); refreshScroll() }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
