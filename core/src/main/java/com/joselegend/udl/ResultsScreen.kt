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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class ResultsScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val continueRect = Rectangle()

    private var continuePressed = false
    private var downX = 0f
    private var downY = 0f
    private var touchMoved = false

    override fun show() {
        continuePressed = false
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x; downY = tmp.y; touchMoved = false
                continuePressed = continueRect.contains(tmp.x, tmp.y)
                return true
            }
            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                if (abs(tmp.x - downX) > 10f || abs(tmp.y - downY) > 10f) {
                    touchMoved = true
                    continuePressed = false
                }
                return true
            }
            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (continuePressed && !touchMoved) continueFromResults()
                continuePressed = false
                return true
            }
        }
    }

    private fun continueFromResults() {
        val ctx = game.matchContext
        game.matchContext = MatchContext.QUICK
        when (ctx) {
            MatchContext.QUICK -> {
                game.lastResult = null
                game.setScreen(MenuScreen(game))
            }
            MatchContext.LEAGUE -> game.setScreen(LeagueScreen(game))
            MatchContext.MASTER_LEAGUE -> game.setScreen(MasterLeagueScreen(game))
            MatchContext.TOURNAMENT -> game.setScreen(TournamentsScreen(game))
        }
    }

    private fun contrastText(bg: Color): Color {
        val lum = 0.299f * bg.r + 0.587f * bg.g + 0.114f * bg.b
        return if (lum > 0.55f) Color(0.06f, 0.08f, 0.12f, 1f) else Color.WHITE
    }

    override fun render(delta: Float) {
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val result = game.lastResult

        ScreenArt.drawScreenBackground(
            batch = game.batch,
            shapes = game.shapes,
            proj = proj,
            w = w,
            h = h,
            fileName = "results.png",
            fallbackColor = Palette.BG_DARK,
            scrimAlpha = 0.62f
        )

        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        val hasBgPng = ScreenArt.get("results.png") != null

        // ---- NO RESULT fallback ----
        if (result == null) {
            if (!hasBgPng) {
                game.shapes.projectionMatrix = proj
                game.shapes.begin(ShapeRenderer.ShapeType.Filled)
                game.shapes.color = Palette.BG_DARK
                game.shapes.rect(0f, 0f, w, h)
                game.shapes.end()
            }

            game.batch.projectionMatrix = proj
            game.batch.begin()
            drawCentered("NO RESULT", w / 2f, h / 2f, 2.5f, Palette.TEXT_MUTED)
            game.font.data.setScale(1f)
            game.font.color.set(Color.WHITE)
            game.batch.end()
            Gdx.gl.glDisable(GL20.GL_BLEND)
            return
        }

        // =============== GEOMETRY ===============
        val headerH = 55f
        val margin = 60f

        val scoreTop = h - headerH - 10f
        val scoreH = 235f
        val scoreBottom = scoreTop - scoreH

        val contentTop = scoreBottom - 15f
        val contentH = 300f
        val contentBottom = contentTop - contentH

        val btnH = 60f
        val btnW = 340f
        val btnY = 30f
        continueRect.set(w / 2f - btnW / 2f, btnY, btnW, btnH)

        val scoreCardX = margin
        val scoreCardW = w - margin * 2f

        val teamBlockW = 340f
        val leftTeamX = scoreCardX + 20f
        val rightTeamX = scoreCardX + scoreCardW - 20f - teamBlockW
        val scoreBlockX = leftTeamX + teamBlockW + 40f
        val scoreBlockW = rightTeamX - 40f - scoreBlockX

        val goalsCardX = margin
        val goalsCardW = (w - margin * 2f - 20f) / 2f
        val statsCardX = goalsCardX + goalsCardW + 20f
        val statsCardW = goalsCardW

        val homeCol = result.homeTeam.primary
        val awayCol = result.awayTeam.primary
        val crestR = 52f
        val leftCrestX = leftTeamX + teamBlockW / 2f
        val leftCrestY = scoreBottom + scoreH / 2f + 5f
        val rightCrestX = rightTeamX + teamBlockW / 2f
        val rightCrestY = scoreBottom + scoreH / 2f + 5f

        val hasHomeBadge = ScreenArt.getTeamBadge(result.homeTeam.name, result.homeTeam.short) != null
        val hasAwayBadge = ScreenArt.getTeamBadge(result.awayTeam.name, result.awayTeam.short) != null

        // =============== SHAPES ===============
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        if (!hasBgPng) {
            game.shapes.color = Palette.BG_DARK
            game.shapes.rect(0f, 0f, w, h)

            // Subtle pitch stripes
            val stripes = 14
            val sw = w / stripes
            val stripeCol = Color(0.08f, 0.12f, 0.17f, 0.55f)
            for (i in 0 until stripes step 2) {
                game.shapes.color = stripeCol
                game.shapes.rect(sw * i, 0f, sw, h)
            }
        }

        // Header bar
        game.shapes.color = Color(0.03f, 0.05f, 0.09f, 0.96f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        game.shapes.color = Palette.ACCENT_GOLD
        game.shapes.rect(0f, h - headerH - 2f, w, 2f)

        // ---- SCORE CARD ----
        Ui.shadow(game.shapes, scoreCardX, scoreBottom, scoreCardW, scoreH, 22f, 0.45f)
        Ui.roundedRectBordered(
            game.shapes, scoreCardX, scoreBottom, scoreCardW, scoreH,
            22f, Palette.SURFACE, Palette.BORDER, 2f
        )

        val homeTint = Color(homeCol.r * 0.35f, homeCol.g * 0.35f, homeCol.b * 0.35f, 1f)
        val awayTint = Color(awayCol.r * 0.35f, awayCol.g * 0.35f, awayCol.b * 0.35f, 1f)

        // Left team card
        Ui.roundedRectFilled(game.shapes, leftTeamX, scoreBottom + 15f, teamBlockW, scoreH - 30f, 18f, homeTint)
        Ui.roundedRectFilled(game.shapes, leftTeamX + 12f, scoreBottom + scoreH - 24f, teamBlockW - 24f, 5f, 2.5f, homeCol)

        // Right team card
        Ui.roundedRectFilled(game.shapes, rightTeamX, scoreBottom + 15f, teamBlockW, scoreH - 30f, 18f, awayTint)
        Ui.roundedRectFilled(game.shapes, rightTeamX + 12f, scoreBottom + scoreH - 24f, teamBlockW - 24f, 5f, 2.5f, awayCol)

        // Left crest fallback
        if (!hasHomeBadge) {
            game.shapes.color = Color(1f, 1f, 1f, 0.22f)
            game.shapes.circle(leftCrestX, leftCrestY, crestR + 3f, 44)
            game.shapes.color = homeCol
            game.shapes.circle(leftCrestX, leftCrestY, crestR, 44)
            game.shapes.color = Color(1f, 1f, 1f, 0.16f)
            game.shapes.circle(leftCrestX, leftCrestY - crestR * 0.35f, crestR * 0.75f, 30)
        }

        // Right crest fallback
        if (!hasAwayBadge) {
            game.shapes.color = Color(1f, 1f, 1f, 0.22f)
            game.shapes.circle(rightCrestX, rightCrestY, crestR + 3f, 44)
            game.shapes.color = awayCol
            game.shapes.circle(rightCrestX, rightCrestY, crestR, 44)
            game.shapes.color = Color(1f, 1f, 1f, 0.16f)
            game.shapes.circle(rightCrestX, rightCrestY - crestR * 0.35f, crestR * 0.75f, 30)
        }

        // Score box
        val scoreCx = scoreBlockX + scoreBlockW / 2f
        val scoreCy = scoreBottom + scoreH / 2f + 5f
        Ui.shadow(game.shapes, scoreCx - 120f, scoreCy - 75f, 240f, 150f, 40f, 0.42f)
        Ui.roundedRectBordered(
            game.shapes, scoreCx - 120f, scoreCy - 75f, 240f, 150f, 40f,
            Color(0.06f, 0.08f, 0.14f, 1f), Color(1f, 1f, 1f, 0.22f), 2f
        )

        // ---- GOALS CARD ----
        Ui.shadow(game.shapes, goalsCardX, contentBottom, goalsCardW, contentH, 18f, 0.4f)
        Ui.roundedRectBordered(
            game.shapes, goalsCardX, contentBottom, goalsCardW, contentH,
            18f, Palette.SURFACE, Palette.BORDER, 2f
        )
        game.shapes.color = Palette.ACCENT_GOLD
        game.shapes.rect(goalsCardX + 20f, contentTop - 50f, goalsCardW - 40f, 2f)

        // ---- STATS CARD ----
        Ui.shadow(game.shapes, statsCardX, contentBottom, statsCardW, contentH, 18f, 0.4f)
        Ui.roundedRectBordered(
            game.shapes, statsCardX, contentBottom, statsCardW, contentH,
            18f, Palette.SURFACE, Palette.BORDER, 2f
        )
        game.shapes.color = Palette.ACCENT_GOLD
        game.shapes.rect(statsCardX + 20f, contentTop - 50f, statsCardW - 40f, 2f)

        // ---- Stats bars ----
        val statBarX = statsCardX + 40f
        val statBarW = statsCardW - 80f
        val statBarH = 16f

        val possBarY = contentTop - 115f
        val homePossFrac = result.homePossession.coerceIn(0f, 1f)
        val awayPossFrac = 1f - homePossFrac

        Ui.roundedRectFilled(game.shapes, statBarX, possBarY, statBarW, statBarH, 8f, Color(0.10f, 0.14f, 0.20f, 1f))
        val homeW = statBarW * homePossFrac
        if (homeW > 4f) Ui.roundedRectFilled(game.shapes, statBarX, possBarY, homeW, statBarH, 8f, homeCol)
        val awayW = statBarW * awayPossFrac
        if (awayW > 4f) Ui.roundedRectFilled(game.shapes, statBarX + statBarW - awayW, possBarY, awayW, statBarH, 8f, awayCol)

        val shotsBarY = contentTop - 245f
        val totalShots = (result.homeShots + result.awayShots).coerceAtLeast(1)
        val homeShotFrac = result.homeShots.toFloat() / totalShots
        val awayShotFrac = 1f - homeShotFrac

        Ui.roundedRectFilled(game.shapes, statBarX, shotsBarY, statBarW, statBarH, 8f, Color(0.10f, 0.14f, 0.20f, 1f))
        val homeSh = statBarW * homeShotFrac
        if (homeSh > 4f) Ui.roundedRectFilled(game.shapes, statBarX, shotsBarY, homeSh, statBarH, 8f, homeCol)
        val awaySh = statBarW * awayShotFrac
        if (awaySh > 4f) Ui.roundedRectFilled(game.shapes, statBarX + statBarW - awaySh, shotsBarY, awaySh, statBarH, 8f, awayCol)

        // ---- CONTINUE BUTTON ----
        val btnYOff = if (continuePressed) -3f else 0f
        val btnTop = if (continuePressed) Color(0.16f, 0.58f, 0.24f, 1f) else Color(0.24f, 0.76f, 0.34f, 1f)
        val btnBot = if (continuePressed) Color(0.10f, 0.44f, 0.18f, 1f) else Color(0.14f, 0.56f, 0.22f, 1f)
        Ui.shadow(game.shapes, continueRect.x, continueRect.y + btnYOff,
            continueRect.width, continueRect.height, 14f,
            if (continuePressed) 0.15f else 0.35f)
        roundedGradient(game.shapes, continueRect.x, continueRect.y + btnYOff,
            continueRect.width, continueRect.height, 14f, btnTop, btnBot, 12)

        game.shapes.end()

        // =============== ART + TEXT ===============
        game.batch.projectionMatrix = proj
        game.batch.begin()

        // Header
        val contextLabel = when (game.matchContext) {
            MatchContext.LEAGUE -> "LEAGUE MATCH"
            MatchContext.MASTER_LEAGUE -> "MASTER LEAGUE"
            MatchContext.TOURNAMENT -> "TOURNAMENT"
            else -> "QUICK MATCH"
        }
        drawCentered("FULL TIME", w / 2f, h - headerH / 2f, 1.7f, Color.WHITE)
        drawLeft(contextLabel, 24f, h - headerH / 2f, 0.9f, Palette.TEXT_MUTED)

        // Team crests (PNG badge if available, else short code)
        if (!ScreenArt.drawTeamBadge(game.batch, result.homeTeam.name, leftCrestX, leftCrestY, crestR, result.homeTeam.short)) {
            drawCentered(result.homeTeam.short, leftCrestX, leftCrestY, 1.4f, contrastText(homeCol))
        }
        if (!ScreenArt.drawTeamBadge(game.batch, result.awayTeam.name, rightCrestX, rightCrestY, crestR, result.awayTeam.short)) {
            drawCentered(result.awayTeam.short, rightCrestX, rightCrestY, 1.4f, contrastText(awayCol))
        }

        // Team full names
        drawCentered(Ui.fit(game.font, result.homeTeam.name, teamBlockW - 30f),
            leftTeamX + teamBlockW / 2f, scoreBottom + 42f, 1.05f, Color.WHITE)
        drawCentered(Ui.fit(game.font, result.awayTeam.name, teamBlockW - 30f),
            rightTeamX + teamBlockW / 2f, scoreBottom + 42f, 1.05f, Color.WHITE)

        // Score
        drawCentered("${result.homeScore} - ${result.awayScore}", scoreCx, scoreCy, 4.2f, Color.WHITE)

        // ---- GOALS column ----
        drawLeft("GOALS", goalsCardX + 24f, contentTop - 28f, 1.2f, Palette.ACCENT_GOLD)

        val homeGoals = result.goals.filter { it.team == 0 }.sortedBy { it.minute }
        val awayGoals = result.goals.filter { it.team == 1 }.sortedBy { it.minute }

        if (homeGoals.isEmpty() && awayGoals.isEmpty()) {
            drawCentered("NO GOALS", goalsCardX + goalsCardW / 2f,
                contentBottom + contentH / 2f - 20f, 0.9f, Palette.TEXT_MUTED)
        } else {
            val subColW = (goalsCardW - 48f) / 2f
            val homeColX = goalsCardX + 16f
            val awayColX = goalsCardX + 16f + subColW + 16f

            drawCentered(result.homeTeam.short, homeColX + subColW / 2f, contentTop - 78f, 0.85f,
                Color(0.85f, 0.92f, 1f, 0.95f))
            drawCentered(result.awayTeam.short, awayColX + subColW / 2f, contentTop - 78f, 0.85f,
                Color(0.85f, 0.92f, 1f, 0.95f))

            val maxRows = 5
            val rowH = 34f
            val startY = contentTop - 105f

            homeGoals.take(maxRows).forEachIndexed { i, g ->
                val rowY = startY - i * rowH
                drawCentered("${g.minute}'", homeColX + 34f, rowY, 0.85f, Palette.TEXT_MUTED)
                drawLeft(Ui.fit(game.font, g.scorer, subColW - 80f),
                    homeColX + 68f, rowY, 0.85f, Color.WHITE)
            }
            if (homeGoals.size > maxRows) {
                drawLeft("+${homeGoals.size - maxRows} more",
                    homeColX + 68f, startY - maxRows * rowH, 0.75f, Palette.TEXT_MUTED)
            }

            awayGoals.take(maxRows).forEachIndexed { i, g ->
                val rowY = startY - i * rowH
                drawCentered("${g.minute}'", awayColX + subColW - 34f, rowY, 0.85f, Palette.TEXT_MUTED)
                drawRight(Ui.fit(game.font, g.scorer, subColW - 80f),
                    awayColX + subColW - 68f, rowY, 0.85f, Color.WHITE)
            }
            if (awayGoals.size > maxRows) {
                drawRight("+${awayGoals.size - maxRows} more",
                    awayColX + subColW - 68f, startY - maxRows * rowH, 0.75f, Palette.TEXT_MUTED)
            }
        }

        // ---- STATS column ----
        drawLeft("STATISTICS", statsCardX + 24f, contentTop - 28f, 1.2f, Palette.ACCENT_GOLD)

        val homePossPct = (homePossFrac * 100).toInt()
        val awayPossPct = 100 - homePossPct

        drawCentered("POSSESSION", statsCardX + statsCardW / 2f, contentTop - 65f, 0.85f, Palette.TEXT_MUTED)
        drawLeft("$homePossPct%", statBarX, possBarY + statBarH + 22f, 1.3f, Color.WHITE)
        drawRight("$awayPossPct%", statBarX + statBarW, possBarY + statBarH + 22f, 1.3f, Color.WHITE)

        drawCentered("SHOTS", statsCardX + statsCardW / 2f, contentTop - 195f, 0.85f, Palette.TEXT_MUTED)
        drawLeft("${result.homeShots}", statBarX, shotsBarY + statBarH + 22f, 1.3f, Color.WHITE)
        drawRight("${result.awayShots}", statBarX + statBarW, shotsBarY + statBarH + 22f, 1.3f, Color.WHITE)

        // Continue button label
        drawCentered("CONTINUE", continueRect.x + continueRect.width / 2f,
            continueRect.y + btnYOff + continueRect.height / 2f, 1.4f, Color.WHITE)

        game.font.data.setScale(1f)
        game.font.color.set(Color.WHITE)

        game.batch.end()
        Gdx.gl.glDisable(GL20.GL_BLEND)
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
                if (distBottom < r) {
                    val d = r - distBottom
                    inset = max(inset, r - sqrt(max(0f, r * r - d * d)))
                }
                if (distTop < r) {
                    val d = r - distTop
                    inset = max(inset, r - sqrt(max(0f, r * r - d * d)))
                }
            }
            shapes.setColor(cr, cg, cb, ca)
            shapes.rect(x + inset, ys - 0.5f, w - inset * 2f, sh + 1f)
        }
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

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
