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
import kotlin.math.min
import kotlin.math.sqrt

class LeagueSelectScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val scroll = ScrollState()
    private val backRect = Rectangle()
    private val leagueRects = mutableListOf<Pair<Rectangle, String>>()
    private val teamRects = mutableListOf<Pair<Rectangle, Team>>()

    private var step = 0
    private var selectedLeague: String? = null

    private var downX = 0f
    private var downY = 0f
    private var downAction: (() -> Unit)? = null
    private var pressedKey: String? = null
    private var touchMoved = false

    private val headerH = 70f
    private val margin = 30f
    private val cardH = 96f
    private val cardGap = 12f
    private val cardStep = cardH + cardGap

    private fun ratingTier(r: Int): Color = when {
        r >= 85 -> Color(1f, 0.84f, 0.25f, 1f)
        r >= 75 -> Color(0.78f, 0.85f, 0.9f, 1f)
        else -> Color(0.82f, 0.58f, 0.36f, 1f)
    }

    private fun contrastText(bg: Color): Color {
        val lum = 0.299f * bg.r + 0.587f * bg.g + 0.114f * bg.b
        return if (lum > 0.55f) Color(0.06f, 0.08f, 0.12f, 1f) else Color.WHITE
    }

    override fun show() {
        scroll.reset()
        pressedKey = null
        downAction = null

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x
                downY = tmp.y
                touchMoved = false
                scroll.touchDown(tmp.y)
                downAction = null
                pressedKey = null

                if (backRect.contains(tmp.x, tmp.y)) {
                    downAction = { handleBack() }
                    pressedKey = "back"
                    return true
                }

                if (tmp.y > viewport.worldHeight - headerH) {
                    return true
                }

                leagueRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    val lg = it.second
                    downAction = { selectedLeague = lg; step = 1; scroll.reset(); refreshScroll() }
                    pressedKey = "lg:$lg"
                    return true
                }

                teamRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    val team = it.second
                    downAction = { startLeague(team) }
                    pressedKey = "team:${team.name}"
                    return true
                }
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                scroll.touchDragged(tmp.y)
                if (abs(tmp.x - downX) > 10f || abs(tmp.y - downY) > 10f) {
                    touchMoved = true
                    pressedKey = null
                }
                return true
            }

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                scroll.touchUp()
                if (!touchMoved) downAction?.invoke()
                downAction = null
                pressedKey = null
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
        val visibleH = (h - headerH - 40f).coerceAtLeast(1f)
        if (step == 0) {
            val contentH = Db.clubLeagues.size * cardStep
            scroll.maxOffset = maxOf(0f, contentH - visibleH)
        } else {
            val lg = selectedLeague ?: return
            val teams = Db.leagueTeams(lg, Int.MAX_VALUE)
            val rows = (teams.size + 1) / 2
            val contentH = rows * cardStep
            scroll.maxOffset = maxOf(0f, contentH - visibleH)
        }
        scroll.offset = scroll.offset.coerceIn(0f, scroll.maxOffset)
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
        Gdx.gl.glClearColor(Palette.BG_DARK.r, Palette.BG_DARK.g, Palette.BG_DARK.b, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val scrollOffset = scroll.offset
        val badgeW = 58f
        val badgeH = 38f
        val crestR = 22f
        val crestPad = 46f

        leagueRects.clear()
        teamRects.clear()

        val backPressed = pressedKey == "back"
        val backYOff = if (backPressed) -2f else 0f
        backRect.set(16f, h - headerH + 8f, 56f, 54f)

        // ============ SHAPES (single pass) ============
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        // Gradient background
        roundedGradient(
            game.shapes, 0f, 0f, w, h, 0f,
            Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18
        )

        if (step == 0) {
            var y = h - headerH - 20f - cardH + scrollOffset
            Db.clubLeagues.forEach { lg ->
                val rect = Rectangle(margin, y, w - margin * 2f, cardH)
                leagueRects.add(rect to lg)

                val isPressed = pressedKey == "lg:$lg"
                val bg = if (isPressed) Palette.SURFACE.cpy().lerp(Color.BLACK, 0.2f)
                         else Palette.SURFACE

                Ui.shadow(game.shapes, rect.x, rect.y, rect.width, rect.height, 14f,
                    if (isPressed) 0.14f else 0.32f)
                Ui.roundedRectBordered(game.shapes, rect.x, rect.y, rect.width, rect.height,
                    14f, bg, Palette.BORDER, 2f)
                Ui.roundedRectFilled(game.shapes, rect.x + 6f, rect.y + 12f,
                    8f, rect.height - 24f, 4f, Palette.ACCENT_GOLD)

                // League badge circle
                val badgeCx = rect.x + 62f
                val badgeCy = rect.y + rect.height / 2f
                game.shapes.color = Color(1f, 1f, 1f, 0.16f)
                game.shapes.circle(badgeCx, badgeCy, 28f, 26)
                game.shapes.color = Color(0.24f, 0.60f, 0.98f, 1f)
                game.shapes.circle(badgeCx, badgeCy, 25f, 26)

                y -= cardStep
            }
        } else {
            val teams = Db.leagueTeams(selectedLeague ?: "", Int.MAX_VALUE)
            val cols = 2
            val gap = cardGap
            val tileW = (w - margin * 2f - gap) / cols
            var rowY = h - headerH - 20f - cardH + scrollOffset
            teams.forEachIndexed { i, team ->
                val col = i % cols
                if (col == 0 && i > 0) rowY -= cardStep
                val x = margin + col * (tileW + gap)
                val rect = Rectangle(x, rowY, tileW, cardH)
                teamRects.add(rect to team)

                val isPressed = pressedKey == "team:${team.name}"
                val bg = if (isPressed) Palette.SURFACE.cpy().lerp(Color.BLACK, 0.2f)
                         else Palette.SURFACE

                Ui.shadow(game.shapes, x, rowY, tileW, cardH, 14f,
                    if (isPressed) 0.14f else 0.30f)
                Ui.roundedRectBordered(game.shapes, x, rowY, tileW, cardH, 14f, bg, Palette.BORDER, 2f)
                Ui.roundedRectFilled(game.shapes, x + 6f, rowY + 12f, 8f, cardH - 24f, 4f, team.primary)

                // Crest circle with short code
                val crestCx = x + 6f + 8f + 12f + crestR
                val crestCy = rowY + cardH / 2f
                game.shapes.color = Color(1f, 1f, 1f, 0.22f)
                game.shapes.circle(crestCx, crestCy, crestR + 3f, 26)
                game.shapes.color = team.primary
                game.shapes.circle(crestCx, crestCy, crestR, 26)

                // Rating badge
                val bx = x + tileW - 14f - badgeW
                val by = rowY + (cardH - badgeH) / 2f
                Ui.roundedRectFilled(game.shapes, bx, by, badgeW, badgeH, 10f, ratingTier(team.overall))
            }
        }

        // Scrollbar
        if (scroll.maxOffset > 0f) {
            val trackX = w - 12f
            val trackW = 5f
            val trackTop = h - headerH - 10f
            val trackBottom = 20f
            val trackH = (trackTop - trackBottom).coerceAtLeast(1f)
            val visibleH = trackH
            val contentH = visibleH + scroll.maxOffset
            val ratio = (visibleH / contentH).coerceIn(0.05f, 1f)
            val thumbH = (trackH * ratio).coerceAtLeast(28f)
            val travel = (trackH - thumbH).coerceAtLeast(1f)
            val scrollRatio = (scrollOffset / scroll.maxOffset).coerceIn(0f, 1f)
            val thumbY = trackTop - thumbH - travel * scrollRatio
            Ui.roundedRectFilled(game.shapes, trackX, trackBottom, trackW, trackH, trackW / 2f,
                Color(1f, 1f, 1f, 0.10f))
            Ui.roundedRectFilled(game.shapes, trackX, thumbY, trackW, thumbH, trackW / 2f,
                Color(0.4f, 0.7f, 0.95f, 0.85f))
        }

        // Header bar (drawn last so it overlays any content that scrolled into the header zone)
        game.shapes.color = Color(0.03f, 0.05f, 0.09f, 0.96f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        game.shapes.color = Palette.ACCENT_GOLD
        game.shapes.rect(0f, h - headerH - 2f, w, 2f)

        val backBg = if (backPressed) Palette.SURFACE_HI.cpy().lerp(Color.BLACK, 0.2f)
                     else Palette.SURFACE
        Ui.roundedRectBordered(game.shapes, backRect.x, backRect.y + backYOff,
            backRect.width, backRect.height, 10f, backBg, Palette.BORDER, 2f)

        game.shapes.end()

        // ============ TEXT (single pass) ============
        game.batch.projectionMatrix = proj
        game.batch.begin()

        if (step == 0) {
            leagueRects.forEach { (rect, lg) ->
                val teamCount = Db.teamsInLeague(lg).size
                // Badge initials
                drawCentered(leagueInitials(lg), rect.x + 62f, rect.y + rect.height / 2f,
                    1.0f, Color.WHITE)
                // League name + sub
                drawLeft(fitText(lg, rect.width - 220f, 1.35f),
                    rect.x + 106f, rect.y + rect.height - 34f, 1.35f, Palette.TEXT_PRIMARY)
                drawLeft("$teamCount clubs  ·  $teamCount-team league",
                    rect.x + 106f, rect.y + 30f, 0.78f, Palette.TEXT_MUTED)
                drawRight(">>", rect.x + rect.width - 20f, rect.y + rect.height / 2f, 1.6f,
                    Color(1f, 1f, 1f, 0.5f))
            }
        } else {
            teamRects.forEach { (rect, team) ->
                val tileW = rect.width
                val cx = rect.x + 6f + 8f + 12f + crestR
                val cy = rect.y + rect.height / 2f
                val bx = rect.x + tileW - 14f - badgeW

                // Crest short code
                drawCentered(team.short, cx, cy, 0.62f, contrastText(team.primary))

                // Team name + stats sub
                val nameStart = cx + crestR + 14f
                val nameMaxW = (bx - nameStart - 12f).coerceAtLeast(80f)
                drawLeft(fitText(team.name, nameMaxW, 1.05f),
                    nameStart, rect.y + rect.height - 32f, 1.05f, Palette.TEXT_PRIMARY)
                drawLeft("ATK ${team.attack}   MID ${team.midfield}   DEF ${team.defense}",
                    nameStart, rect.y + 28f, 0.72f, Palette.TEXT_MUTED)

                // Rating
                drawCentered("${team.overall}", bx + badgeW / 2f, cy,
                    1.05f, Color(0.08f, 0.10f, 0.14f, 1f))
            }
        }

        // Header text
        val title = if (step == 0) "PLAY LEAGUE" else "SELECT CLUB"
        drawCentered(title, w / 2f, h - headerH / 2f, 1.7f, Palette.TEXT_PRIMARY)
        drawCentered("<", backRect.x + backRect.width / 2f,
            backRect.y + backYOff + backRect.height / 2f, 1.4f, Palette.TEXT_PRIMARY)

        if (step == 1 && selectedLeague != null) {
            drawRight(fitText(selectedLeague!!, 320f, 1.0f),
                w - 40f, h - headerH / 2f, 1.0f, Palette.ACCENT_GOLD)
        }

        game.font.data.setScale(1f)
        game.font.color.set(Color.WHITE)

        game.batch.end()
        Gdx.gl.glDisable(GL20.GL_BLEND)
    }

    private fun leagueInitials(lg: String): String = when (lg) {
        "Premier League" -> "PL"
        "La Liga" -> "LL"
        "Bundesliga" -> "BL"
        "Serie A" -> "SA"
        "Ligue 1" -> "L1"
        else -> lg.take(2).uppercase()
    }

    // -------- helpers --------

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
                if (distBottom < r) {
                    val d = r - distBottom
                    inset = maxOf(inset, r - sqrt(maxOf(0f, r * r - d * d)))
                }
                if (distTop < r) {
                    val d = r - distTop
                    inset = maxOf(inset, r - sqrt(maxOf(0f, r * r - d * d)))
                }
            }
            shapes.setColor(cr, cg, cb, ca)
            shapes.rect(x + inset, ys - 0.5f, w - inset * 2f, sh + 1f)
        }
    }

    private fun fitText(str: String, maxW: Float, scale: Float): String {
        game.font.data.setScale(scale)
        layout.setText(game.font, str)
        if (layout.width <= maxW) {
            game.font.data.setScale(1f)
            return str
        }
        var s = str
        while (s.length > 3) {
            s = s.dropLast(1)
            layout.setText(game.font, "$s..")
            if (layout.width <= maxW) {
                game.font.data.setScale(1f)
                return "$s.."
            }
        }
        game.font.data.setScale(1f)
        return "$s.."
    }

    private fun drawCentered(str: String, cx: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color.set(color)
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, cx - layout.width / 2f, centerY + layout.height / 2f)
        game.font.data.setScale(1f)
    }

    private fun drawLeft(str: String, x: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color.set(color)
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, x, centerY + layout.height / 2f)
        game.font.data.setScale(1f)
    }

    private fun drawRight(str: String, rightX: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color.set(color)
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, rightX - layout.width, centerY + layout.height / 2f)
        game.font.data.setScale(1f)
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
