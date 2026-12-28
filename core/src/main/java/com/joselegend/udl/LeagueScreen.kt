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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class LeagueScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val backRect = Rectangle()
    private val playRect = Rectangle()

    private var scrollY = 0f
    private var maxScrollY = 0f
    private var downX = 0f
    private var downY = 0f
    private var downScrollY = 0f
    private var touchMoved = false
    private var downAction: (() -> Unit)? = null

    private val headerH = 70f
    private val margin = 20f
    private val tableBottom = 175f

    override fun show() {
        val league = game.leagueState ?: run {
            game.setScreen(MenuScreen(game))
            return
        }

        scrollY = 0f
        maxScrollY = 0f
        touchMoved = false
        downAction = null

        // Apply pending result first
        game.lastResult?.let { result ->
            applyResult(league, result)
            game.lastResult = null
        }

        // Check completion
        if (league.isComplete()) {
            val sorted = league.standings.sortedWith(
                compareByDescending<StandingsRow> { it.points }
                    .thenByDescending { it.gd }
                    .thenByDescending { it.gf }
            )
            if (sorted.firstOrNull()?.teamIdx == league.playerTeamIdx) {
                game.career.leagueTitles++
            }
            val champion = sorted.firstOrNull()?.team?.name ?: "Unknown"
            game.setScreen(
                SeasonEndScreen(game, sorted.map { it.team.name }, champion, league.name)
            )
            return
        }

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x
                downY = tmp.y
                downScrollY = scrollY
                touchMoved = false
                downAction = null

                if (backRect.contains(tmp.x, tmp.y)) {
                    downAction = { game.setScreen(MenuScreen(game)) }
                    return true
                }
                if (playRect.contains(tmp.x, tmp.y)) {
                    downAction = { startNextMatch() }
                    return true
                }
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                val dx = abs(tmp.x - downX)
                val dy = abs(tmp.y - downY)
                if (dx > 8f || dy > 8f) touchMoved = true
                if (dy > dx && maxScrollY > 0f) {
                    scrollY = (downScrollY + (tmp.y - downY)).coerceIn(0f, maxScrollY)
                }
                return true
            }

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (!touchMoved) downAction?.invoke()
                downAction = null
                return true
            }
        }
    }

    private fun startNextMatch() {
        val league = game.leagueState ?: return
        val fixture = league.playerFixture() ?: return
        val playerIdx = league.playerTeamIdx
        val oppIdx = if (fixture.first == playerIdx) fixture.second else fixture.first
        game.playerTeam = league.teams[playerIdx]
        game.opponentTeam = league.teams[oppIdx]
        game.playerFormation = game.playerFormation ?: Db.formations.first()
        game.matchContext = MatchContext.LEAGUE
        game.setScreen(MatchScreen(game))
    }

    private fun applyResult(league: LeagueState, result: MatchResult) {
        if (league.currentRound >= league.fixtures.size) return
        val fixture = league.playerFixture() ?: return
        val homeIdx = fixture.first
        val awayIdx = fixture.second
        val playerIdx = league.playerTeamIdx

        val playerScore = result.homeScore
        val oppScore = result.awayScore

        if (playerIdx == homeIdx) {
            applyToStanding(league.standings[homeIdx], playerScore, oppScore)
            applyToStanding(league.standings[awayIdx], oppScore, playerScore)
        } else {
            applyToStanding(league.standings[awayIdx], playerScore, oppScore)
            applyToStanding(league.standings[homeIdx], oppScore, playerScore)
        }

        val roundFixtures = league.fixtures[league.currentRound]
        for ((a, b) in roundFixtures) {
            if ((a == homeIdx && b == awayIdx) || (a == awayIdx && b == homeIdx)) continue
            val (sa, sb) = simulateMatch(league.teams[a], league.teams[b])
            applyToStanding(league.standings[a], sa, sb)
            applyToStanding(league.standings[b], sb, sa)
        }
        league.currentRound++
    }

    private fun applyToStanding(row: StandingsRow, gf: Int, ga: Int) {
        row.played++
        row.gf += gf
        row.ga += ga
        when {
            gf > ga -> row.won++
            gf < ga -> row.lost++
            else -> row.drawn++
        }
    }

    private fun simulateMatch(a: Team, b: Team): Pair<Int, Int> {
        val aStr = a.overall + Random.nextInt(-5, 6)
        val bStr = b.overall + Random.nextInt(-5, 6)
        val ag = Random.nextInt(0, 4)
        val bg = Random.nextInt(0, 4)
        return if (ag == bg) {
            if (aStr >= bStr) (ag + 1) to bg else ag to (bg + 1)
        } else ag to bg
    }

    private fun zoneColor(rank: Int, total: Int): Color = when {
        rank <= 4 -> Color(0.28f, 0.62f, 1f, 1f)          // Champions League
        rank == 5 -> Color(1f, 0.55f, 0.15f, 1f)          // Europa League
        rank == 6 -> Color(0.35f, 0.85f, 0.45f, 1f)       // Conference
        rank > total - 3 -> Color(0.9f, 0.25f, 0.25f, 1f) // Relegation
        else -> Color(0.35f, 0.42f, 0.55f, 1f)
    }

    override fun render(delta: Float) {
        Gdx.gl.glClearColor(0.04f, 0.06f, 0.10f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val league = game.leagueState ?: return

        val tableTop = h - headerH - 110f
        val rowH = 40f
        val sorted = league.standings.sortedWith(
            compareByDescending<StandingsRow> { it.points }
                .thenByDescending { it.gd }
                .thenByDescending { it.gf }
        )
        val totalH = sorted.size * rowH
        val visibleH = (tableTop - tableBottom).coerceAtLeast(1f)
        maxScrollY = (totalH - visibleH).coerceAtLeast(0f)
        scrollY = scrollY.coerceIn(0f, maxScrollY)

        playRect.set(0f, 0f, 0f, 0f)

        // ============ SHAPES ============
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        roundedGradient(
            game.shapes, 0f, 0f, w, h, 0f,
            Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18
        )

        // Content
        val sorted2 = sorted
        sorted2.forEachIndexed { i, row ->
            val rowBottom = tableTop - (i + 1) * rowH + scrollY
            val rowTop = rowBottom + rowH
            if (rowTop <= tableBottom || rowBottom >= tableTop) return@forEachIndexed

            val rank = i + 1
            val isPlayer = row.teamIdx == league.playerTeamIdx
            val clipBottom = maxOf(rowBottom, tableBottom)
            val clipTop = minOf(rowTop, tableTop)
            if (clipTop - clipBottom < 10f) return@forEachIndexed

            val rowY = clipBottom + 2f
            val rowHh = (clipTop - clipBottom) - 4f
            if (rowHh < 8f) return@forEachIndexed

            if (isPlayer) {
                roundedRect(game.shapes, margin, rowY, w - margin * 2f, rowHh, 8f, Color(0.18f, 0.30f, 0.48f, 0.85f))
            } else {
                roundedRect(game.shapes, margin, rowY, w - margin * 2f, rowHh, 8f, Color(0.09f, 0.13f, 0.20f, 1f))
            }
            roundedRect(game.shapes, margin, rowY, 6f, rowHh, 3f, zoneColor(rank, sorted.size))
            roundedRect(game.shapes, margin + 18f, rowY + rowHh / 2f - 8f, 16f, 16f, 4f, row.team.primary)
        }

        // Scrollbar
        if (maxScrollY > 0f) {
            val trackX = w - 12f
            val trackW = 5f
            val trackH = (tableTop - tableBottom).coerceAtLeast(1f)
            val ratio = (visibleH / totalH).coerceIn(0.05f, 1f)
            val thumbH = (trackH * ratio).coerceAtLeast(28f)
            val travel = (trackH - thumbH).coerceAtLeast(1f)
            val scrollRatio = (scrollY / maxScrollY).coerceIn(0f, 1f)
            val thumbY = tableTop - thumbH - travel * scrollRatio
            game.shapes.setColor(1f, 1f, 1f, 0.10f)
            game.shapes.rect(trackX, tableBottom, trackW, trackH)
            game.shapes.setColor(0.4f, 0.7f, 0.95f, 0.85f)
            game.shapes.rect(trackX, thumbY, trackW, thumbH)
        }

        // Play button
        val fixture = league.playerFixture()
        if (fixture != null) {
            playRect.set(w / 2f - 200f, 40f, 400f, 70f)
            roundedRect(game.shapes, playRect.x, playRect.y, playRect.width, playRect.height, 14f,
                Color(0.2f, 0.7f, 0.3f, 1f))
        }

        // Header (drawn last so content can't overlap it)
        game.shapes.setColor(0.03f, 0.05f, 0.09f, 0.96f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        backRect.set(16f, h - headerH + 8f, 56f, 54f)
        roundedRect(game.shapes, backRect.x, backRect.y, backRect.width, backRect.height, 10f,
            Color(0.16f, 0.22f, 0.32f, 1f))

        game.shapes.end()

        // ============ TEXT ============
        game.batch.projectionMatrix = proj
        game.batch.begin()

        // Column headers
        val colX = floatArrayOf(46f, 130f, 780f, 850f, 910f, 970f, 1040f, 1110f, 1180f, 1230f)
        val colLbls = listOf("#", "TEAM", "P", "W", "D", "L", "GF", "GA", "GD", "PTS")
        game.font.data.setScale(0.85f)
        game.font.color = Color(0.55f, 0.65f, 0.8f, 1f)
        colLbls.forEachIndexed { i, lbl ->
            layout.setText(game.font, lbl)
            val x = if (i < 2) colX[i] else colX[i] - layout.width / 2f
            game.font.draw(game.batch, layout, x, tableTop + 12f)
        }

        // Rows
        sorted.forEachIndexed { i, row ->
            val rowBottom = tableTop - (i + 1) * rowH + scrollY
            val rowTop = rowBottom + rowH
            if (rowTop <= tableBottom || rowBottom >= tableTop) return@forEachIndexed
            val clipBottom = maxOf(rowBottom, tableBottom)
            val clipTop = minOf(rowTop, tableTop)
            if (clipTop - clipBottom < 12f) return@forEachIndexed

            val rank = i + 1
            val isPlayer = row.teamIdx == league.playerTeamIdx
            val textY = (clipBottom + clipTop) / 2f

            drawCentered("$rank", colX[0], textY, 1f, zoneColor(rank, sorted.size))

            game.font.data.setScale(1f)
            game.font.color = if (isPlayer) Color.WHITE else Color(0.92f, 0.96f, 1f, 1f)
            layout.setText(game.font, fitText(row.team.name, 620f, 1f))
            game.font.draw(game.batch, layout, colX[1], textY + layout.height / 2f)

            val vals = listOf(
                "${row.played}", "${row.won}", "${row.drawn}", "${row.lost}",
                "${row.gf}", "${row.ga}", "${row.gd}", "${row.points}"
            )
            vals.forEachIndexed { j, v ->
                game.font.color = if (j == 7) Color(1f, 0.86f, 0.35f, 1f) else Color(0.92f, 0.96f, 1f, 1f)
                game.font.data.setScale(if (j == 7) 1.05f else 0.95f)
                layout.setText(game.font, v)
                game.font.draw(game.batch, layout, colX[j + 2] - layout.width / 2f, textY + layout.height / 2f)
            }
        }

        // Next fixture + play match
        if (fixture != null) {
            val playerIdx = league.playerTeamIdx
            val oppIdx = if (fixture.first == playerIdx) fixture.second else fixture.first
            val oppTeam = league.teams[oppIdx]
            val playerTeam = league.teams[playerIdx]
            drawCentered(
                fitText("NEXT: ${playerTeam.name} vs ${oppTeam.name}", w - 80f, 1.15f),
                w / 2f, 130f, 1.15f, Color.WHITE
            )
            drawCentered("PLAY MATCH", playRect.x + playRect.width / 2f,
                playRect.y + playRect.height / 2f, 1.35f, Color.WHITE)
        }

        // Header text (drawn last)
        drawCentered(league.name, w / 2f, h - headerH / 2f, 1.7f, Color.WHITE)
        drawCentered("<", backRect.x + backRect.width / 2f,
            backRect.y + backRect.height / 2f, 1.4f, Color.WHITE)
        drawRight("ROUND ${league.currentRound + 1} / ${league.fixtures.size}",
            w - 40f, h - headerH / 2f, 1.05f, Color(0.85f, 0.7f, 0.15f, 1f))

        game.batch.end()
    }

    // -------- helpers --------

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

    private fun drawRight(str: String, rightX: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color = color
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, rightX - layout.width, centerY + layout.height / 2f)
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}

class SeasonEndScreen(
    private val game: UdlGame,
    private val finalOrder: List<String>,
    private val champion: String,
    private val compName: String
) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val continueRect = Rectangle()

    override fun show() {
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                if (continueRect.contains(tmp.x, tmp.y)) {
                    game.leagueState = null
                    game.masterLeague = null
                    game.setScreen(MenuScreen(game))
                }
                return true
            }
        }
    }

    override fun render(delta: Float) {
        Gdx.gl.glClearColor(0.04f, 0.06f, 0.10f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val margin = 30f

        // Podium heights
        val podiumBaseY = h - 300f
        val podiumH1 = 190f
        val podiumH2 = 140f
        val podiumH3 = 110f
        val pW = (w - margin * 2f - 40f) / 3f
        val p1X = margin + pW * 0.66f + 20f
        val p2X = margin
        val p3X = margin + pW + 20f

        // ============ SHAPES ============
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        roundedGradient(
            game.shapes, 0f, 0f, w, h, 0f,
            Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18
        )

        // Champion banner
        val bannerY = h - 130f
        val bannerH = 74f
        roundedGradient(
            game.shapes, margin, bannerY, w - margin * 2f, bannerH, 16f,
            Color(1f, 0.85f, 0.35f, 1f), Color(0.75f, 0.5f, 0.1f, 1f), 14
        )

        // Podium boxes
        roundedGradient(
            game.shapes, p1X, podiumBaseY, pW, podiumH1, 14f,
            Color(1f, 0.85f, 0.35f, 1f), Color(0.75f, 0.5f, 0.1f, 1f), 14
        )
        roundedGradient(
            game.shapes, p2X, podiumBaseY, pW, podiumH2, 14f,
            Color(0.85f, 0.9f, 0.95f, 1f), Color(0.55f, 0.62f, 0.72f, 1f), 14
        )
        roundedGradient(
            game.shapes, p3X, podiumBaseY, pW, podiumH3, 14f,
            Color(0.85f, 0.58f, 0.32f, 1f), Color(0.55f, 0.35f, 0.15f, 1f), 14
        )

        // Full standings panel
        val panelY = 110f
        val panelH = podiumBaseY - panelY - 10f
        roundedRect(game.shapes, margin, panelY, w - margin * 2f, panelH, 14f,
            Color(0.09f, 0.13f, 0.20f, 1f))

        // Column separator
        game.shapes.setColor(1f, 1f, 1f, 0.08f)
        game.shapes.rect(w / 2f - 1f, panelY + 20f, 2f, panelH - 40f)

        // CONTINUE button
        continueRect.set(w / 2f - 200f, 30f, 400f, 70f)
        roundedRect(game.shapes, continueRect.x, continueRect.y, continueRect.width, continueRect.height,
            14f, Color(0.2f, 0.7f, 0.3f, 1f))

        game.shapes.end()

        // ============ TEXT ============
        game.batch.projectionMatrix = proj
        game.batch.begin()

        // Competition title
        drawCentered("$compName — FINAL", w / 2f, h - 40f, 1.5f, Color.WHITE)

        // Champion banner text
        drawCentered("CHAMPIONS", w / 2f, bannerY + bannerH - 20f, 0.9f, Color(0.15f, 0.1f, 0.02f, 1f))
        drawCentered(
            fitText(champion.uppercase(), w - margin * 2f - 60f, 1.6f),
            w / 2f, bannerY + 26f, 1.6f, Color(0.15f, 0.1f, 0.02f, 1f)
        )

        // Podium labels
        val first = finalOrder.getOrNull(0) ?: ""
        val second = finalOrder.getOrNull(1) ?: ""
        val third = finalOrder.getOrNull(2) ?: ""
        drawPodium(p1X, podiumBaseY, pW, podiumH1, "1ST", first, Color(0.15f, 0.1f, 0.02f, 1f))
        drawPodium(p2X, podiumBaseY, pW, podiumH2, "2ND", second, Color(0.10f, 0.13f, 0.20f, 1f))
        drawPodium(p3X, podiumBaseY, pW, podiumH3, "3RD", third, Color(0.15f, 0.08f, 0.02f, 1f))

        // Full standings
        drawCentered("FULL STANDINGS", w / 2f, panelY + panelH - 22f, 1.05f, Color(0.85f, 0.7f, 0.15f, 1f))

        val half = (finalOrder.size + 1) / 2
        val rowH = 28f
        val topY = panelY + panelH - 52f
        val leftX = margin + 24f
        val rightX = w / 2f + 24f
        val maxW = w / 2f - margin - 60f

        finalOrder.forEachIndexed { i, name ->
            val col = if (i >= half) 1 else 0
            val rowInCol = if (col == 0) i else i - half
            val x = if (col == 0) leftX else rightX
            val y = topY - rowInCol * rowH
            if (y < panelY + 20f) return@forEachIndexed

            // Highlight champion row in column
            if (i == 0) {
                game.batch.end()
                game.shapes.begin(ShapeRenderer.ShapeType.Filled)
                roundedRect(game.shapes, x - 12f, y - 22f, maxW + 24f, rowH - 4f, 6f,
                    Color(1f, 0.85f, 0.35f, 0.25f))
                game.shapes.end()
                game.batch.begin()
            }

            val rankColor = when (i) {
                0 -> Color(1f, 0.86f, 0.35f, 1f)
                1 -> Color(0.85f, 0.9f, 0.95f, 1f)
                2 -> Color(0.85f, 0.58f, 0.32f, 1f)
                else -> Color(0.65f, 0.75f, 0.88f, 1f)
            }
            drawLeft("${i + 1}", x, y, 1f, rankColor)
            drawLeft(fitText(name, maxW - 30f, 0.95f), x + 30f, y, 0.95f, Color.WHITE)
        }

        // CONTINUE
        drawCentered("CONTINUE", continueRect.x + continueRect.width / 2f,
            continueRect.y + continueRect.height / 2f, 1.35f, Color.WHITE)

        game.batch.end()
    }

    private fun drawPodium(
        x: Float, baseY: Float, w: Float, h: Float,
        rank: String, name: String, textColor: Color
    ) {
        // Rank
        drawCentered(rank, x + w / 2f, baseY + h - 22f, 1.4f, textColor)
        // Name
        game.font.data.setScale(1.05f)
        game.font.color = textColor
        val fitted = fitText(name, w - 20f, 1.05f)
        layout.setText(game.font, fitted)
        game.font.draw(game.batch, layout, x + w / 2f - layout.width / 2f, baseY + h / 2f)
    }

    // -------- helpers --------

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

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
